//! Fused single-pass streaming fMP4 decryptor + progressive MP4 defragmenter.
//!
//! Instead of loading the entire fMP4 into memory, parsing it three times, allocating a
//! second full-file buffer, and hashing both copies, this pipeline:
//!
//! 1. **Metadata-only scan**: reads only `moov` and `moof` headers while seeking straight
//!    past `mdat` payloads (zero `mdat` I/O in pass 1, zero `Atom` tree allocation for `moof`).
//! 2. **Header construction**: sanitizes `moov` (`enca` -> `frma`, strips `sinf`/`pssh`/`mvex`),
//!    rebuilds progressive sample tables (`stts`, `ctts`, `stsc`, `stsz`, `stss`, `stco`/`co64`),
//!    injects iTunes `ilst` metadata/cover/lyrics, and precomputes exact chunk offsets.
//! 3. **Streaming media pass**: streams sample batches through a single cache-hot ~512 KiB
//!    buffer (read -> batched AES-CBC/CTR decrypt -> ALAC end-tag repair -> sequential write),
//!    writing directly to any `std::io::Write` (file path or Android MediaStore FD) with
//!    optional single-pass SHA-256.
//!
//! Output is byte-for-byte identical to `decrypt_fmp4_inplace` + `defragment`.

use std::collections::HashMap;
use std::fs::File;
use std::io::{BufWriter, Read, Seek, SeekFrom, Write};
use std::path::Path;

use aes::{Aes128Dec, Aes128Enc};
use cipher::generic_array::GenericArray;
use cipher::KeyInit;
use sha2::{Digest, Sha256};

use crate::bmff::{
    self, bail, err, sgpd_grouping_type_bytes, Atom, Body, Context, FourCC, Sbgp, Tfhd, Trex,
    Trun, TRUN_DATA_OFFSET,
};
use crate::defrag::{
    alac_configs, build_progressive_moov, collect_sample_groups, ensure_tag_metadata,
    install_chunk_offsets, plan_mdats, tkhd_track_id, trak_timescale, trun_offset,
    validate_mdat_range, validate_source_ranges, write_order, Chunk, DefragOptions, Mdat, Track,
    MDAT_HEADER,
};
use crate::errors::RinhaError;
use crate::fmp4::{
    cbcs, ctr, is_piff_senc, parse_senc, seig_iv_size, track_keys, DecryptMp4Stats,
    Fmp4DecryptStats, Senc, Tenc,
};

/// Target working batch size for streaming sample I/O + decryption.
/// 512 KiB fits comfortably inside modern ARM64 L2 caches while keeping read/write syscalls
/// large enough to minimize Android FUSE / MediaStore context switches.
const STREAM_BATCH_BYTES: usize = 512 * 1024;
const OUTPUT_BUF_BYTES: usize = 256 * 1024;
/// Upper bound on a single `moov` or `moof` box read into memory (64 MiB safety cap).
const MAX_META_BOX_BYTES: u64 = 64 * 1024 * 1024;

#[derive(Clone, Debug)]
struct StreamEntryEnc {
    is_encrypted: bool,
    scheme: Option<FourCC>,
    tenc: Option<Tenc>,
}

struct TrafEnc {
    track_id: u32,
    sdi: u32,
    total_samples: usize,
    senc: Option<Vec<u8>>,
    seig_iv_hint: Option<u8>,
}

#[derive(Clone, Copy)]
struct ChunkEnc {
    traf_idx: usize,
    traf_sample_start: usize,
}

struct HashWriter<W: Write> {
    inner: W,
    hasher: Option<Sha256>,
    written: u64,
}

impl<W: Write> HashWriter<W> {
    fn new(inner: W, compute_sha256: bool) -> Self {
        Self {
            inner,
            hasher: compute_sha256.then(Sha256::new),
            written: 0,
        }
    }

    #[inline]
    fn write_all_tracked(&mut self, buf: &[u8]) -> Result<(), RinhaError> {
        self.inner.write_all(buf)?;
        if let Some(ref mut h) = self.hasher {
            h.update(buf);
        }
        self.written += buf.len() as u64;
        Ok(())
    }

    fn flush(&mut self) -> Result<(), RinhaError> {
        self.inner.flush()?;
        Ok(())
    }

    fn finish_sha256_prefix(self) -> (u64, String) {
        let prefix = match self.hasher {
            Some(h) => hex::encode(&h.finalize()[..8]),
            None => String::new(),
        };
        (self.written, prefix)
    }
}

/// Reads the next top-level box header at `pos` without loading its payload.
fn read_box_header<R: Read>(
    reader: &mut R,
    pos: u64,
    file_len: u64,
) -> Result<(FourCC, u64, u64), RinhaError> {
    if file_len - pos < 8 {
        bail!("truncated box header");
    }
    let mut hdr = [0u8; 8];
    reader.read_exact(&mut hdr)?;
    let raw_size = u32::from_be_bytes(hdr[0..4].try_into().unwrap()) as u64;
    let kind: FourCC = hdr[4..8].try_into().unwrap();
    let (size, header_len) = if raw_size == 1 {
        if file_len - pos < 16 {
            bail!("truncated large box header");
        }
        let mut ext = [0u8; 8];
        reader.read_exact(&mut ext)?;
        (u64::from_be_bytes(ext), 16u64)
    } else if raw_size == 0 {
        (file_len - pos, 8u64)
    } else {
        (raw_size, 8u64)
    };
    if size < header_len || size > file_len - pos {
        bail!("invalid {} box size {size}", bmff::fourcc(&kind));
    }
    Ok((kind, header_len, size))
}

/// Extracts encryption metadata (`frma`, `schm`, `tenc`) from `moov` sample entries and
/// converts encrypted `enca` sample entries in-place into sanitized `Body::Data` entries
/// (`alac`, `ec-3`, `mp4a`, ...) with `sinf`/`free`/`skip` stripped.
fn extract_and_sanitize_moov_entries(
    moov: &mut Atom,
) -> Result<(usize, HashMap<u32, Vec<StreamEntryEnc>>), RinhaError> {
    let mut first_entries_len = 0usize;
    let mut tracks_enc: HashMap<u32, Vec<StreamEntryEnc>> = HashMap::new();

    for trak in moov.children_mut().iter_mut().filter(|c| &c.kind == b"trak") {
        let track_id = tkhd_track_id(trak).map_err(|_| err("trak has no tkhd"))?;
        let Some(stsd) = trak.path_mut(&[b"mdia", b"minf", b"stbl", b"stsd"]) else {
            continue;
        };
        let mut entries_enc = Vec::with_capacity(stsd.children().len());

        for entry in stsd.children_mut().iter_mut() {
            if &entry.kind == b"enca" {
                let mut orig_format: Option<FourCC> = None;
                let mut scheme: Option<FourCC> = None;
                let mut tenc: Option<Tenc> = None;

                let Body::Tree { head, children } = &entry.body else {
                    return Err(RinhaError::Fmp4Error("truncated enca box".into()));
                };

                if let Some(sinf) = children.iter().find(|c| &c.kind == b"sinf") {
                    for sc in sinf.children() {
                        match &sc.kind {
                            b"frma" if sc.bytes().len() >= 4 => {
                                orig_format = Some(sc.bytes()[..4].try_into().unwrap());
                            }
                            b"schm" if sc.bytes().len() >= 8 => {
                                scheme = Some(sc.bytes()[4..8].try_into().unwrap());
                            }
                            b"schi" => {
                                if let Some(t) = sc.child(b"tenc") {
                                    tenc = Some(Tenc::parse(t.bytes())?);
                                }
                            }
                            _ => {}
                        }
                    }
                }

                let target_fmt = orig_format.ok_or_else(|| {
                    RinhaError::Fmp4Error("encrypted sample entry has no sinf/frma box".into())
                })?;

                // Rebuild as flat AudioSampleEntry payload without `sinf`/`free`/`skip`,
                // matching `decrypt_fmp4_inplace` + `strip_entry_padding` byte-for-byte.
                let mut payload = Vec::with_capacity(head.len() + 64);
                payload.extend_from_slice(head);
                for child in children {
                    if !matches!(&child.kind, b"sinf" | b"free" | b"skip") {
                        child.encode(&mut payload);
                    }
                }
                *entry = Atom::data(&target_fmt, payload);

                entries_enc.push(StreamEntryEnc {
                    is_encrypted: true,
                    scheme,
                    tenc,
                });
            } else {
                entries_enc.push(StreamEntryEnc {
                    is_encrypted: false,
                    scheme: None,
                    tenc: None,
                });
            }
        }

        if first_entries_len == 0 {
            first_entries_len = entries_enc.len();
        }
        tracks_enc.insert(track_id, entries_enc);
    }

    if first_entries_len == 0 {
        return Err(RinhaError::Fmp4Error(
            "Missing 'stsd' box in moov/trak/mdia/minf/stbl".into(),
        ));
    }

    Ok((first_entries_len, tracks_enc))
}

struct PendingMoof {
    start: u64,
    bytes: Vec<u8>,
}

/// Parses one `moof` directly from raw slice bytes without building an `Atom` tree.
#[allow(clippy::too_many_arguments)]
fn collect_moof_slice(
    moof_bytes: &[u8],
    moof_start: u64,
    mdat: &Mdat,
    mdat_index: usize,
    trexs: &HashMap<u32, Trex>,
    tracks: &mut HashMap<u32, Track>,
    track_chunk_enc: &mut HashMap<u32, Vec<ChunkEnc>>,
    trafs_enc: &mut Vec<TrafEnc>,
) -> Result<(), RinhaError> {
    let moof_children = bmff::spans(moof_bytes, 0, moof_bytes.len())?;
    for child in &moof_children {
        if &child.kind != b"traf" {
            continue;
        }
        let traf_children = bmff::spans(moof_bytes, child.start + child.header, child.end)?;
        let tfhd_span = traf_children
            .iter()
            .find(|c| &c.kind == b"tfhd")
            .ok_or_else(|| err("traf has no tfhd"))?;
        let tfhd = Tfhd::parse_bytes(&moof_bytes[tfhd_span.payload()])?;
        let id = tfhd.track_id;
        let td = tracks
            .get_mut(&id)
            .ok_or_else(|| err(format!("traf references unknown track {id}")))?;
        let chunk_enc_vec = track_chunk_enc.get_mut(&id).unwrap();
        let trex = trexs.get(&id);
        let description = tfhd.description.or(trex.map(|t| t.description)).unwrap_or(0);
        if description == 0 {
            bail!("track {id} has sample description index 0");
        }

        let mut senc: Option<Vec<u8>> = None;
        for tc in &traf_children {
            let tp = &moof_bytes[tc.payload()];
            if &tc.kind == b"senc" {
                senc = Some(tp.to_vec());
            } else if is_piff_senc(&tc.kind, tp) {
                senc = Some(tp[16..].to_vec());
            }
        }
        let seig_iv_hint = seig_iv_size(moof_bytes, &traf_children)?;

        let traf_idx = trafs_enc.len();
        let fragment_start = td.samples.len();
        let mut traf_sample_count = 0usize;
        let mut next_offset: Option<u64> = None;

        for (trun_index, trun_span) in traf_children
            .iter()
            .filter(|c| &c.kind == b"trun")
            .enumerate()
        {
            let mut trun = Trun::parse_bytes(&moof_bytes[trun_span.payload()])?;
            trun.fill_defaults(&tfhd, trex);
            if trun.samples.is_empty() {
                continue;
            }
            let offset = if !trun.has(TRUN_DATA_OFFSET) {
                match next_offset {
                    Some(n) => n,
                    None => trun_offset(moof_start, &tfhd, &trun)
                        .context(&format!("track {id} trun {trun_index}"))?,
                }
            } else {
                trun_offset(moof_start, &tfhd, &trun)
                    .context(&format!("track {id} trun {trun_index}"))?
            };
            let mut size = 0u64;
            for (i, s) in trun.samples.iter().enumerate() {
                if s.size == 0 {
                    bail!("track {id} trun {trun_index} sample {} has zero size", i + 1);
                }
                size += s.size as u64;
            }
            validate_mdat_range(mdat, offset, size)
                .context(&format!("track {id} trun {trun_index}"))?;
            next_offset = Some(offset + size);

            td.chunks.push(Chunk {
                mdat: mdat_index,
                offset,
                size,
                samples: trun.samples.len() as u32,
                first: td.samples.len(),
                description,
            });
            chunk_enc_vec.push(ChunkEnc {
                traf_idx,
                traf_sample_start: traf_sample_count,
            });
            traf_sample_count += trun.samples.len();
            td.samples.reserve(trun.samples.len());
            for s in &trun.samples {
                td.samples.push(*s);
                td.duration += s.duration as u64;
            }
        }

        trafs_enc.push(TrafEnc {
            track_id: id,
            sdi: description,
            total_samples: traf_sample_count,
            senc,
            seig_iv_hint,
        });

        for sbgp_span in traf_children.iter().filter(|c| &c.kind == b"sbgp") {
            let parsed = Sbgp::parse_bytes(&moof_bytes[sbgp_span.payload()])?;
            let has_sgpd = traf_children.iter().any(|g| {
                &g.kind == b"sgpd"
                    && sgpd_grouping_type_bytes(&moof_bytes[g.payload()]) == Some(parsed.grouping_type)
            });
            collect_sample_groups(td, &parsed, has_sgpd, fragment_start)
                .context(&format!("track {id}"))?;
        }
    }
    Ok(())
}

/// Fused streaming decrypt + progressive MP4 conversion from any `Read + Seek` into any `Write`.
///
/// The output writer is written strictly sequentially (no seeking required), so it works
/// directly with Android MediaStore FUSE file descriptors as well as normal files.
pub fn decrypt_fmp4_to_mp4_stream<R: Read + Seek, W: Write>(
    reader: &mut R,
    writer: W,
    content_key: &[u8; 16],
    prefetch_key: Option<&[u8; 16]>,
    options: &DefragOptions,
    compute_sha256: bool,
) -> Result<DecryptMp4Stats, RinhaError> {
    let file_len = reader.seek(SeekFrom::End(0))?;
    reader.seek(SeekFrom::Start(0))?;

    // ---- Pass 1: Scan top-level boxes; read only `moov` and `moof`, seek over `mdat`. ----
    let mut has_ftyp = false;
    let mut moov_opt: Option<Atom> = None;
    let mut first_entries_len = 0usize;
    let mut tracks_enc: HashMap<u32, Vec<StreamEntryEnc>> = HashMap::new();
    let mut tracks_by_id: HashMap<u32, Track> = HashMap::new();
    let mut track_order: Vec<u32> = Vec::new();
    let mut trexs: HashMap<u32, Trex> = HashMap::new();
    let mut track_chunk_enc: HashMap<u32, Vec<ChunkEnc>> = HashMap::new();
    let mut trafs_enc: Vec<TrafEnc> = Vec::new();
    let mut mdats: Vec<Mdat> = Vec::new();
    let mut fragment_count = 0usize;

    let mut pending_moof: Option<PendingMoof> = None;
    let mut deferred_moofs: Vec<(PendingMoof, usize)> = Vec::new();
    let mut moof_scratch = Vec::new();
    let mut pos = 0u64;

    while pos < file_len {
        let (kind, header_len, size) = read_box_header(reader, pos, file_len)?;
        let payload_len = size - header_len;
        let next_pos = pos + size;

        match &kind {
            b"ftyp" => {
                has_ftyp = true;
                reader.seek(SeekFrom::Start(next_pos))?;
            }
            b"moov" => {
                if size > MAX_META_BOX_BYTES {
                    bail!("moov box too large ({size} bytes)");
                }
                let mut moov_buf = vec![0u8; payload_len as usize];
                reader.read_exact(&mut moov_buf)?;
                // Build a synthetic span over `moov_buf` (header=0) by using Atom::from_span
                // on a full box view: easier and zero-copy to construct a tiny header prefix.
                let mut full_moov = Vec::with_capacity(8 + moov_buf.len());
                full_moov.extend_from_slice(&((moov_buf.len() + 8) as u32).to_be_bytes());
                full_moov.extend_from_slice(b"moov");
                full_moov.extend_from_slice(&moov_buf);
                drop(moov_buf);
                let span = bmff::header(&full_moov, 0, full_moov.len())?;
                let mut moov = Atom::from_span(&full_moov, &span)?;

                if moov.child(b"mvhd").is_none() {
                    bail!("moov has no mvhd");
                }
                if moov.child(b"trak").is_none() {
                    bail!("moov has no tracks");
                }
                if moov.child(b"mvex").is_none() {
                    bail!("fragmented MP4 has no mvex");
                }

                let (entry_count, enc_map) = extract_and_sanitize_moov_entries(&mut moov)?;
                first_entries_len = entry_count;
                tracks_enc = enc_map;

                for trak in moov.all(b"trak") {
                    let id = tkhd_track_id(trak).map_err(|_| err("trak has no tkhd"))?;
                    let stsd = trak
                        .path(&[b"mdia", b"minf", b"stbl", b"stsd"])
                        .filter(|_| trak.path(&[b"mdia", b"mdhd"]).is_some())
                        .ok_or_else(|| err(format!("track {id} has incomplete media/sample table")))?;
                    if stsd.children().is_empty() {
                        bail!("track {id} has empty stsd");
                    }
                    if stsd.children().iter().any(|e| &e.kind == b"encv" || &e.kind == b"enca") {
                        bail!("track {id} is still encrypted; decrypt it before converting to a progressive MP4");
                    }
                    if trak_timescale(trak)? == 0 {
                        bail!("track {id} has zero media timescale");
                    }
                    tracks_by_id.insert(
                        id,
                        Track {
                            id,
                            samples: Vec::with_capacity(4096),
                            chunks: Vec::new(),
                            groups: Vec::new(),
                            duration: 0,
                        },
                    );
                    track_chunk_enc.insert(id, Vec::new());
                    track_order.push(id);
                }

                for trex in moov.req(&[b"mvex"])?.all(b"trex") {
                    let trex = Trex::parse(trex)?;
                    if !tracks_by_id.contains_key(&trex.track_id) {
                        bail!("trex references unknown track {}", trex.track_id);
                    }
                    trexs.insert(trex.track_id, trex);
                }
                for id in &track_order {
                    if !trexs.contains_key(id) {
                        bail!("track {id} has no trex");
                    }
                }

                moov_opt = Some(moov);

                // Drain any moof+mdat pairs that somehow appeared before moov.
                for (pm, mdat_idx) in deferred_moofs.drain(..) {
                    collect_moof_slice(
                        &pm.bytes,
                        pm.start,
                        &mdats[mdat_idx],
                        mdat_idx,
                        &trexs,
                        &mut tracks_by_id,
                        &mut track_chunk_enc,
                        &mut trafs_enc,
                    )
                    .context(&format!("segment 0 fragment {fragment_count}"))?;
                    fragment_count += 1;
                }
            }
            b"moof" => {
                if pending_moof.is_some() {
                    bail!("fragment has no mdat");
                }
                if size > MAX_META_BOX_BYTES {
                    bail!("moof box too large ({size} bytes)");
                }
                moof_scratch.clear();
                moof_scratch.resize(payload_len as usize, 0);
                reader.read_exact(&mut moof_scratch)?;
                pending_moof = Some(PendingMoof {
                    start: pos,
                    bytes: std::mem::take(&mut moof_scratch),
                });
            }
            b"mdat" => {
                let mdat_idx = mdats.len();
                mdats.push(Mdat {
                    start: pos,
                    header: header_len,
                    size,
                });
                // Seek directly past mdat payload — zero media bytes read in Pass 1!
                reader.seek(SeekFrom::Start(next_pos))?;

                if let Some(pm) = pending_moof.take() {
                    if moov_opt.is_some() {
                        collect_moof_slice(
                            &pm.bytes,
                            pm.start,
                            &mdats[mdat_idx],
                            mdat_idx,
                            &trexs,
                            &mut tracks_by_id,
                            &mut track_chunk_enc,
                            &mut trafs_enc,
                        )
                        .context(&format!("segment 0 fragment {fragment_count}"))?;
                        fragment_count += 1;
                        // Return allocation to scratch for reuse by the next `moof`.
                        moof_scratch = pm.bytes;
                    } else {
                        deferred_moofs.push((pm, mdat_idx));
                    }
                }
            }
            _ => {
                reader.seek(SeekFrom::Start(next_pos))?;
            }
        }
        pos = next_pos;
    }

    if pending_moof.is_some() {
        bail!("fragment has no mdat");
    }
    if fragment_count == 0 {
        bail!("input is not a fragmented MP4");
    }
    if !has_ftyp {
        bail!("input has no ftyp");
    }
    let mut moov = moov_opt.ok_or_else(|| err("fragmented MP4 has no initialization moov"))?;

    let mut tracks = Vec::with_capacity(track_order.len());
    let mut chunk_enc_by_track: Vec<Vec<ChunkEnc>> = Vec::with_capacity(track_order.len());
    for id in track_order {
        let t = tracks_by_id.remove(&id).unwrap();
        if t.samples.is_empty() {
            bail!("track {id} contains no samples");
        }
        tracks.push(t);
        chunk_enc_by_track.push(track_chunk_enc.remove(&id).unwrap());
    }

    validate_source_ranges(&tracks).context("validate source ranges")?;

    // ---- Validate encryption keys & schemes up front before emitting any output bytes ----
    let keys = track_keys(first_entries_len, content_key, prefetch_key);
    let lookup_entry = |track_id: u32, sdi: u32| -> Option<&StreamEntryEnc> {
        let entries = tracks_enc.get(&track_id)?;
        sdi.checked_sub(1).and_then(|i| entries.get(i as usize))
    };

    let mut need_dec_cipher = false;
    let mut need_enc_cipher = false;
    for traf in &trafs_enc {
        if traf.total_samples == 0 {
            continue;
        }
        if let Some(entry) = lookup_entry(traf.track_id, traf.sdi) {
            if entry.is_encrypted {
                match entry.scheme.as_ref() {
                    Some(b"cbcs") => need_dec_cipher = true,
                    Some(b"cenc") => need_enc_cipher = true,
                    Some(other) => {
                        return Err(RinhaError::Fmp4Error(format!(
                            "unsupported encryption scheme {}",
                            bmff::fourcc(other)
                        )));
                    }
                    None => {
                        return Err(RinhaError::Fmp4Error(
                            "encrypted sample entry has no schm box".into(),
                        ));
                    }
                }
                if !keys.contains_key(&traf.sdi) {
                    return Err(RinhaError::Fmp4Error(format!(
                        "unknown sample_description_index: {}",
                        traf.sdi
                    )));
                }
            }
        }
    }

    let mut dec_ciphers = HashMap::new();
    let mut enc_ciphers = HashMap::new();
    for (&sdi, key) in &keys {
        if need_dec_cipher {
            dec_ciphers.insert(sdi, Aes128Dec::new(GenericArray::from_slice(key)));
        }
        if need_enc_cipher {
            enc_ciphers.insert(sdi, Aes128Enc::new(GenericArray::from_slice(key)));
        }
    }

    // ---- Build progressive `ftyp` + `moov` header (with ALAC configs captured before merge) ----
    let alac = if options.repair_alac_end_tag {
        alac_configs(&moov)
    } else {
        HashMap::new()
    };
    build_progressive_moov(&mut moov, &tracks).context("build progressive moov")?;
    moov.children_mut()
        .retain(|c| !matches!(&c.kind, b"mvex" | b"pssh" | b"free" | b"skip"));
    let ftyp = options.ftyp();
    ensure_tag_metadata(&mut moov, &options.ilst).context("write tags")?;

    let order = write_order(&tracks);
    let mdat_sizes = plan_mdats(&tracks, &order).context("plan output mdat boxes")?;
    install_chunk_offsets(ftyp.size(), &mut moov, &tracks, &order)
        .context("calculate output chunk offsets")?;

    // ---- Pass 2: Sequential write of `ftyp`, `moov`, then streamed decrypt+repair `mdat`s ----
    let mut out = HashWriter::new(BufWriter::with_capacity(OUTPUT_BUF_BYTES, writer), compute_sha256);

    let mut header_buf = Vec::with_capacity((ftyp.size() + moov.size()) as usize);
    ftyp.encode(&mut header_buf);
    moov.encode(&mut header_buf);
    out.write_all_tracked(&header_buf)?;
    drop(header_buf);

    let mut buf: Vec<u8> = Vec::with_capacity(STREAM_BATCH_BYTES);
    let mut reader_pos = file_len; // forces initial seek to first chunk offset
    let mut next_mdat = 0usize;
    let mut remaining_in_mdat = 0u64;

    let mut total_samples = 0usize;
    let mut total_sample_bytes = 0usize;
    let mut partial_blocks_count = 0usize;
    let mut alac_repaired = 0usize;

    // Cache the parsed `senc` for the current `traf` so multi-trun trafs parse it only once.
    let mut cached_senc_traf: Option<usize> = None;
    let mut cached_senc = Senc::default();

    for rf in &order {
        let t = &tracks[rf.track];
        let c = &t.chunks[rf.chunk];
        let cenc = chunk_enc_by_track[rf.track][rf.chunk];

        if remaining_in_mdat == 0 {
            let &size = mdat_sizes
                .get(next_mdat)
                .ok_or_else(|| err("media data exceeds planned mdat boxes"))?;
            next_mdat += 1;
            remaining_in_mdat = size;
            let total = size + MDAT_HEADER;
            if total >= 1 << 32 {
                bail!("normal mdat size {total} exceeds 32-bit size field");
            }
            let mut mdat_hdr = [0u8; 8];
            mdat_hdr[0..4].copy_from_slice(&(total as u32).to_be_bytes());
            mdat_hdr[4..8].copy_from_slice(b"mdat");
            out.write_all_tracked(&mdat_hdr)?;
        }
        if c.size > remaining_in_mdat {
            bail!(
                "track {} chunk {} does not fit its planned mdat box",
                t.id,
                rf.chunk
            );
        }
        remaining_in_mdat -= c.size;

        let m = &mdats[c.mdat];
        if c.offset < m.payload_start() || c.offset + c.size > m.start + m.size {
            bail!("copy track {} chunk {}: range outside mdat", t.id, rf.chunk);
        }

        if reader_pos != c.offset {
            reader.seek(SeekFrom::Start(c.offset))?;
            reader_pos = c.offset;
        }

        let traf = &trafs_enc[cenc.traf_idx];
        let entry_opt = lookup_entry(traf.track_id, traf.sdi).filter(|e| e.is_encrypted);
        let scheme = entry_opt.and_then(|e| e.scheme);
        let is_cenc = scheme.as_ref() == Some(b"cenc");
        let should_decrypt = entry_opt.is_some() && !(is_cenc && traf.senc.is_none());

        let tenc = entry_opt
            .and_then(|e| e.tenc.as_ref())
            .cloned()
            .unwrap_or_default();

        if should_decrypt && cached_senc_traf != Some(cenc.traf_idx) {
            cached_senc = match &traf.senc {
                Some(payload) => {
                    let hint = traf.seig_iv_hint.unwrap_or(tenc.iv_size);
                    parse_senc(payload, hint)?
                }
                None => Senc::default(),
            };
            cached_senc_traf = Some(cenc.traf_idx);
        }

        let mut base_iv = [0u8; 16];
        let n_iv = tenc.constant_iv.len().min(16);
        base_iv[..n_iv].copy_from_slice(&tenc.constant_iv[..n_iv]);
        let per_sample_iv =
            should_decrypt && !cached_senc.ivs.is_empty() && cached_senc.ivs.len() == traf.total_samples;

        let dec_cipher = if should_decrypt && !is_cenc {
            Some(dec_ciphers.get(&traf.sdi).unwrap())
        } else {
            None
        };
        let enc_cipher = if should_decrypt && is_cenc {
            Some(enc_ciphers.get(&traf.sdi).unwrap())
        } else {
            None
        };

        let alac_cfg = alac
            .get(&t.id)
            .and_then(|v| {
                v.get(c.description as usize - 1)
                    .or_else(|| (v.len() == 1).then(|| &v[0]))
            })
            .copied()
            .flatten();

        let chunk_samples = &t.samples[c.first..c.first + c.samples as usize];
        total_samples += chunk_samples.len();

        let mut idx = 0usize;
        while idx < chunk_samples.len() {
            let batch_start = idx;
            let mut batch_bytes = 0usize;
            while idx < chunk_samples.len() {
                let sz = chunk_samples[idx].size as usize;
                if batch_bytes > 0 && batch_bytes + sz > STREAM_BATCH_BYTES {
                    break;
                }
                batch_bytes += sz;
                idx += 1;
            }

            buf.resize(batch_bytes, 0);
            reader.read_exact(&mut buf)?;
            reader_pos += batch_bytes as u64;
            total_sample_bytes += batch_bytes;

            let mut off = 0usize;
            for (local_i, s) in chunk_samples[batch_start..idx].iter().enumerate() {
                let sz = s.size as usize;
                let sample = &mut buf[off..off + sz];
                off += sz;

                if should_decrypt {
                    let senc_idx = cenc.traf_sample_start + batch_start + local_i;
                    let subs = cached_senc
                        .subsamples
                        .get(senc_idx)
                        .map(|v| v.as_slice())
                        .unwrap_or(&[]);
                    let mut iv = base_iv;
                    if per_sample_iv {
                        let v = &cached_senc.ivs[senc_idx];
                        if v.len() < 16 {
                            iv = [0u8; 16];
                        }
                        let n = v.len().min(16);
                        iv[..n].copy_from_slice(&v[..n]);
                    }
                    if let Some(cipher) = enc_cipher {
                        ctr(cipher, sample, &iv, subs);
                    } else if let Some(cipher) = dec_cipher {
                        if cbcs(cipher, sample, &iv, subs, &tenc)? {
                            partial_blocks_count += 1;
                        }
                    }
                }

                if let Some(config) = alac_cfg {
                    if config.repair_in_place(sample) {
                        alac_repaired += 1;
                    }
                }
            }

            out.write_all_tracked(&buf)?;
        }
    }

    if remaining_in_mdat != 0 || next_mdat != mdat_sizes.len() {
        bail!("written media data does not match the planned mdat boxes");
    }

    out.flush()?;
    let (output_size, output_sha256_prefix) = out.finish_sha256_prefix();

    Ok(DecryptMp4Stats {
        decrypt: Fmp4DecryptStats {
            entries_count: first_entries_len,
            samples_count: total_samples,
            total_sample_bytes,
            partial_blocks_count,
            sha256_prefix: String::new(),
        },
        alac_end_tags_repaired: alac_repaired,
        output_size,
        output_sha256_prefix,
    })
}

/// Convenience helper for streaming from a file path to a file path.
pub fn decrypt_fmp4_to_mp4_file_streaming(
    src_path: &Path,
    dst_path: &Path,
    content_key: &[u8; 16],
    prefetch_key: Option<&[u8; 16]>,
    options: &DefragOptions,
    compute_sha256: bool,
) -> Result<DecryptMp4Stats, RinhaError> {
    let mut reader = File::open(src_path)?;
    let writer = File::create(dst_path)?;
    decrypt_fmp4_to_mp4_stream(
        &mut reader,
        writer,
        content_key,
        prefetch_key,
        options,
        compute_sha256,
    )
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    use crate::aes::cbc_encrypt;
    use crate::fmp4::decrypt_fmp4_to_mp4;

    fn make_box(typ: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let size = (payload.len() + 8) as u32;
        let mut b = Vec::with_capacity(size as usize);
        b.extend_from_slice(&size.to_be_bytes());
        b.extend_from_slice(typ);
        b.extend_from_slice(payload);
        b
    }

    fn full_box(typ: &[u8; 4], version: u8, flags: u32, payload: &[u8]) -> Vec<u8> {
        let mut body = bmff::version_flags(version, flags).to_vec();
        body.extend_from_slice(payload);
        make_box(typ, &body)
    }

    #[test]
    fn streaming_matches_in_memory_byte_for_byte_on_cenc_multi_trun() {
        let key = [0x22u8; 16];
        let mut enca_body = vec![0u8; 28];
        enca_body.extend_from_slice(&make_box(b"esds", &[0, 0, 0, 0, 3, 4, 5, 6]));
        let tenc = full_box(b"tenc", 0, 0, &[&[0u8, 0, 1, 8][..], &[0x55u8; 16]].concat());
        let sinf = make_box(
            b"sinf",
            &[
                make_box(b"frma", b"mp4a"),
                full_box(b"schm", 0, 0, &[&b"cenc"[..], &0x0001_0000u32.to_be_bytes()].concat()),
                make_box(b"schi", &tenc),
            ]
            .concat(),
        );
        enca_body.extend_from_slice(&sinf);

        let mut mvhd = vec![0u8; 100];
        mvhd[12..16].copy_from_slice(&44100u32.to_be_bytes());
        let mut tkhd = vec![0u8; 84];
        tkhd[3] = 3;
        tkhd[12..16].copy_from_slice(&1u32.to_be_bytes());
        let mut mdhd = vec![0u8; 24];
        mdhd[12..16].copy_from_slice(&44100u32.to_be_bytes());
        let hdlr = full_box(b"hdlr", 0, 0, &[&[0u8; 4][..], b"soun", &[0; 13]].concat());
        let stsd = full_box(
            b"stsd",
            0,
            0,
            &[&1u32.to_be_bytes()[..], &make_box(b"enca", &enca_body)].concat(),
        );
        let stbl = make_box(b"stbl", &[stsd, full_box(b"stts", 0, 0, &[0; 4])].concat());
        let mdia = make_box(b"mdia", &[make_box(b"mdhd", &mdhd), hdlr, make_box(b"minf", &stbl)].concat());
        let trak = make_box(b"trak", &[make_box(b"tkhd", &tkhd), mdia].concat());
        let trex = full_box(b"trex", 0, 0, &[1u32, 1, 1024, 0, 0].map(u32::to_be_bytes).concat());
        let init = [
            make_box(b"ftyp", b"iso5\0\0\0\x01iso5"),
            make_box(b"moov", &[make_box(b"mvhd", &mvhd), trak, make_box(b"mvex", &trex)].concat()),
        ]
        .concat();

        let clear = [
            b"AA_first_aac_sample_payload_1234567890_extra_blocks_for_ctr".to_vec(),
            b"BB_second_aac_sample_payload_0987654321_more_bytes".to_vec(),
        ];
        let cipher = Aes128Enc::new(GenericArray::from_slice(&key));
        let ivs = [[1u8; 8], [2u8; 8]];
        let mut encrypted = Vec::new();
        for (i, c) in clear.iter().enumerate() {
            let mut s = c.clone();
            let protected = (s.len() - 2) as u32;
            let mut iv = [0u8; 16];
            iv[..8].copy_from_slice(&ivs[i]);
            ctr(
                &cipher,
                &mut s,
                &iv,
                &[crate::fmp4::Subsample { clear: 2, protected }],
            );
            encrypted.push(s);
        }

        let mut senc_body = 2u32.to_be_bytes().to_vec();
        for (i, s) in encrypted.iter().enumerate() {
            senc_body.extend_from_slice(&ivs[i]);
            senc_body.extend_from_slice(&1u16.to_be_bytes());
            senc_body.extend_from_slice(&2u16.to_be_bytes());
            senc_body.extend_from_slice(&((s.len() - 2) as u32).to_be_bytes());
        }
        let senc = full_box(b"senc", 0, 2, &senc_body);
        let tfhd = full_box(b"tfhd", 0, 0, &1u32.to_be_bytes());
        let make_trun1 = |off: i32| {
            full_box(
                b"trun",
                0,
                0x201,
                &[1u32.to_be_bytes(), (off as u32).to_be_bytes(), (encrypted[0].len() as u32).to_be_bytes()].concat(),
            )
        };
        let trun2 = full_box(
            b"trun",
            0,
            0x200,
            &[1u32.to_be_bytes(), (encrypted[1].len() as u32).to_be_bytes()].concat(),
        );
        let moof_len = 8 + 8 + tfhd.len() + senc.len() + make_trun1(0).len() + trun2.len();
        let trun1 = make_trun1((moof_len + 8) as i32);
        let traf = make_box(b"traf", &[tfhd, senc, trun1, trun2].concat());
        let moof = make_box(b"moof", &traf);
        let mdat = make_box(b"mdat", &[encrypted[0].clone(), encrypted[1].clone()].concat());

        let fmp4 = [init, moof, mdat].concat();
        let mut keys = HashMap::new();
        keys.insert(1, key);
        let mut fmp4_mem = fmp4.clone();
        let (expected_mp4, expected_stats) =
            decrypt_fmp4_to_mp4(&mut fmp4_mem, &keys, &DefragOptions::default()).unwrap();

        let mut cursor = Cursor::new(&fmp4);
        let mut streamed_mp4 = Vec::new();
        let streamed_stats = decrypt_fmp4_to_mp4_stream(
            &mut cursor,
            &mut streamed_mp4,
            &key,
            None,
            &DefragOptions::default(),
            true,
        )
        .unwrap();

        assert_eq!(streamed_mp4, expected_mp4);
        assert_eq!(streamed_stats.output_size, expected_stats.output_size);
        assert_eq!(streamed_stats.output_sha256_prefix, expected_stats.output_sha256_prefix);
        assert_eq!(streamed_stats.decrypt.samples_count, expected_stats.decrypt.samples_count);
    }

    #[test]
    fn streaming_matches_in_memory_on_large_cbcs_multi_block_sample() {
        let key = [0x99u8; 16];
        let iv = [0x44u8; 16];
        let mut tenc_body = vec![0, 0, 1, 0];
        tenc_body.extend_from_slice(&[0u8; 16]);
        tenc_body.push(16);
        tenc_body.extend_from_slice(&iv);
        let tenc = full_box(b"tenc", 1, 0, &tenc_body);
        let sinf = make_box(
            b"sinf",
            &[
                make_box(b"frma", b"ec-3"),
                full_box(b"schm", 0, 0, &[&b"cbcs"[..], &0x0001_0000u32.to_be_bytes()].concat()),
                make_box(b"schi", &tenc),
            ]
            .concat(),
        );
        let mut enca_body = vec![0u8; 28];
        enca_body.extend_from_slice(&sinf);

        let mut mvhd = vec![0u8; 100];
        mvhd[12..16].copy_from_slice(&48000u32.to_be_bytes());
        let mut tkhd = vec![0u8; 84];
        tkhd[3] = 3;
        tkhd[12..16].copy_from_slice(&1u32.to_be_bytes());
        let mut mdhd = vec![0u8; 24];
        mdhd[12..16].copy_from_slice(&48000u32.to_be_bytes());
        let hdlr = full_box(b"hdlr", 0, 0, &[&[0u8; 4][..], b"soun", &[0; 13]].concat());
        let stsd = full_box(
            b"stsd",
            0,
            0,
            &[&1u32.to_be_bytes()[..], &make_box(b"enca", &enca_body)].concat(),
        );
        let stbl = make_box(b"stbl", &[stsd, full_box(b"stts", 0, 0, &[0; 4])].concat());
        let mdia = make_box(b"mdia", &[make_box(b"mdhd", &mdhd), hdlr, make_box(b"minf", &stbl)].concat());
        let trak = make_box(b"trak", &[make_box(b"tkhd", &tkhd), mdia].concat());
        let trex = full_box(b"trex", 0, 0, &[1u32, 1, 1536, 0, 0].map(u32::to_be_bytes).concat());
        let init = [
            make_box(b"ftyp", b"iso5\0\0\0\x01iso5"),
            make_box(b"moov", &[make_box(b"mvhd", &mvhd), trak, make_box(b"mvex", &trex)].concat()),
        ]
        .concat();

        // 75 blocks + 7 trailing plaintext bytes = 1207 bytes (exercises 32-block + remainder + partial tail).
        let clear: Vec<u8> = (0..1207).map(|i| (i * 37 + 13) as u8).collect();
        let aligned = clear.len() & !0xf;
        let mut ct = cbc_encrypt(&key, &iv, &clear[..aligned]).unwrap();
        ct.extend_from_slice(&clear[aligned..]);

        let tfhd = full_box(b"tfhd", 0, 0x02, &[1u32.to_be_bytes(), 1u32.to_be_bytes()].concat());
        let make_trun = |off: i32| {
            full_box(
                b"trun",
                0,
                0x201,
                &[1u32.to_be_bytes(), (off as u32).to_be_bytes(), (ct.len() as u32).to_be_bytes()].concat(),
            )
        };
        let moof_len = 8 + 8 + tfhd.len() + make_trun(0).len();
        let traf = make_box(b"traf", &[tfhd, make_trun((moof_len + 8) as i32)].concat());
        let moof = make_box(b"moof", &traf);
        let mdat = make_box(b"mdat", &ct);

        let fmp4 = [init, moof, mdat].concat();
        let mut keys = HashMap::new();
        keys.insert(1, key);
        let mut fmp4_mem = fmp4.clone();
        let (expected_mp4, expected_stats) =
            decrypt_fmp4_to_mp4(&mut fmp4_mem, &keys, &DefragOptions::default()).unwrap();

        let mut cursor = Cursor::new(&fmp4);
        let mut streamed_mp4 = Vec::new();
        let streamed_stats = decrypt_fmp4_to_mp4_stream(
            &mut cursor,
            &mut streamed_mp4,
            &key,
            None,
            &DefragOptions::default(),
            false,
        )
        .unwrap();

        assert_eq!(streamed_mp4, expected_mp4);
        assert_eq!(streamed_stats.output_size, expected_stats.output_size);
        assert_eq!(streamed_stats.output_sha256_prefix, "");
        assert_eq!(streamed_stats.decrypt.partial_blocks_count, 1);
    }
}
