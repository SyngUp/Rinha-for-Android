//! Apple Music fMP4 (`cbcs` / `cenc`) sample decryptor.
//!
//! Provides high-performance in-memory decryption for fragmented MP4 audio containers
//! (ALAC, Dolby Atmos `ec-3`/`ac-3`, AAC / HE-AAC `mp4a`).
//!
//! Length-preserving box sanitization aligns with `crates/am-mp4` and `crates/am-media/src/cenc.rs`
//! of `am-hook`:
//! - `enca` sample entries are restored to their original `frma` FourCC (`alac`, `ec-3`, `mp4a`, ...);
//! - `sinf` is renamed to `free` and its body is zeroed;
//! - `moov`/`moof` `pssh` boxes and `traf` encryption boxes (`senc`, PIFF UUID `senc`, `saiz`,
//!   `saio`, and `seig`/`seam` `sbgp`/`sgpd`) are renamed to `free`.

use std::collections::HashMap;
use std::path::Path;

use aes::{Aes128Dec, Aes128Enc};
use cipher::consts::U16;
use cipher::generic_array::GenericArray;
use cipher::{BlockDecrypt, BlockEncrypt, KeyInit};
use sha2::{Digest, Sha256};

use crate::bmff::{
    self, audio_sample_entry_head, FourCC, Reader, Sbgp, Span, Tfhd, Trex, Trun, TRUN_DATA_OFFSET,
};
use crate::constants::PREFETCH_KEY;
use crate::defrag::{defragment, DefragOptions};
use crate::errors::RinhaError;

/// PIFF sample encryption box UUID (`a2394f52-5a9b-4f14-a244-6c427c648df4`).
const PIFF_SENC: [u8; 16] = [
    0xa2, 0x39, 0x4f, 0x52, 0x5a, 0x9b, 0x4f, 0x14, 0xa2, 0x44, 0x6c, 0x42, 0x7c, 0x64, 0x8d, 0xf4,
];

/// Header metadata for an ISO BMFF box.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct BoxHeader {
    pub offset: usize,
    pub size: usize,
    pub typ: [u8; 4],
}

/// Metadata for a sample entry in the `stsd` box.
#[derive(Debug, Clone)]
pub struct SampleEntry {
    pub typ: [u8; 4],
    pub offset: usize,
    pub size: usize,
    pub format: Option<[u8; 4]>,
    pub scheme: Option<[u8; 4]>,
    pub constant_iv: Option<[u8; 16]>,
}

/// A parsed audio sample fragment.
#[derive(Debug, Clone, Copy)]
pub struct Sample {
    pub offset: usize,
    pub size: usize,
    pub sample_description_index: u32,
}

/// Statistics for an fMP4 decryption operation.
#[derive(Debug, Clone, serde::Serialize)]
pub struct Fmp4DecryptStats {
    pub entries_count: usize,
    pub samples_count: usize,
    pub total_sample_bytes: usize,
    pub partial_blocks_count: usize,
    pub sha256_prefix: String,
}

/// Statistics for the decrypt-and-convert pipeline ([`decrypt_fmp4_to_mp4`]).
#[derive(Debug, Clone, serde::Serialize)]
pub struct DecryptMp4Stats {
    /// Decryption stats; `sha256_prefix` is that of the decrypted fMP4, before conversion.
    #[serde(flatten)]
    pub decrypt: Fmp4DecryptStats,
    /// ALAC packets that received a missing end tag during conversion.
    pub alac_end_tags_repaired: usize,
    /// Size of the progressive MP4.
    pub output_size: u64,
    /// SHA-256 prefix (8 bytes, hex) of the progressive MP4.
    pub output_sha256_prefix: String,
}

#[derive(Clone, Debug, Default)]
pub(crate) struct Tenc {
    pub(crate) crypt_blocks: u8,
    pub(crate) skip_blocks: u8,
    pub(crate) iv_size: u8,
    pub(crate) constant_iv: Vec<u8>,
}

impl Tenc {
    pub(crate) fn parse(payload: &[u8]) -> Result<Tenc, RinhaError> {
        let mut r = Reader::new(payload);
        let version = r.u8()?;
        r.take(4)?; // flags (3), reserved (1)
        let pattern = r.u8()?;
        let mut t = Tenc::default();
        if version > 0 {
            t.crypt_blocks = pattern >> 4;
            t.skip_blocks = pattern & 0x0f;
        }
        let protected = r.u8()?;
        t.iv_size = r.u8()?;
        r.take(16)?; // KID
        if protected == 1 && t.iv_size == 0 {
            let n = r.u8()? as usize;
            t.constant_iv = r.take(n)?.to_vec();
        }
        Ok(t)
    }
}

#[derive(Clone, Debug)]
struct EntryInfo {
    public: SampleEntry,
    sinf: Option<Span>,
    tenc: Option<Tenc>,
}

#[derive(Clone, Copy, Debug, Default)]
pub(crate) struct Subsample {
    pub(crate) clear: u32,
    pub(crate) protected: u32,
}

#[derive(Default)]
pub(crate) struct Senc {
    pub(crate) ivs: Vec<Vec<u8>>,
    pub(crate) subsamples: Vec<Vec<Subsample>>,
}

struct TrafPlan {
    track_id: u32,
    sdi: u32,
    samples: Vec<Sample>,
    senc: Option<Vec<u8>>,
    seig_iv_hint: Option<u8>,
    free_boxes: Vec<usize>,
}

struct ParsedFmp4 {
    entries: Vec<EntryInfo>,
    tracks: HashMap<u32, Vec<EntryInfo>>,
    trafs: Vec<TrafPlan>,
    moov_free_boxes: Vec<usize>,
    moof_free_boxes: Vec<usize>,
}

fn u32_be(d: &[u8], offset: usize) -> Result<u32, RinhaError> {
    if offset + 4 > d.len() {
        return Err(RinhaError::Fmp4Error(format!(
            "Unexpected EOF reading u32 at offset {}",
            offset
        )));
    }
    Ok(u32::from_be_bytes(d[offset..offset + 4].try_into().unwrap()))
}

/// Parse top-level boxes in an ISO BMFF buffer.
pub fn top_boxes(d: &[u8]) -> Result<Vec<BoxHeader>, RinhaError> {
    let mut pos = 0;
    let mut out = Vec::new();
    while pos + 8 <= d.len() {
        let size_raw = u32_be(d, pos)? as usize;
        let mut typ = [0u8; 4];
        typ.copy_from_slice(&d[pos + 4..pos + 8]);
        let actual_size = if size_raw == 0 {
            d.len() - pos
        } else if size_raw == 1 {
            if pos + 16 > d.len() {
                return Err(RinhaError::Fmp4Error(
                    "Box 64-bit largesize truncated".into(),
                ));
            }
            u64::from_be_bytes(d[pos + 8..pos + 16].try_into().unwrap()) as usize
        } else {
            size_raw
        };
        if actual_size < 8 || pos + actual_size > d.len() {
            return Err(RinhaError::Fmp4Error(format!(
                "Invalid box size {} at offset {}",
                actual_size, pos
            )));
        }
        out.push(BoxHeader {
            offset: pos,
            size: actual_size,
            typ,
        });
        pos += actual_size;
    }
    Ok(out)
}

/// Find a nested box within a range given a sequence of box types.
pub fn find_box(buf: &[u8], start: usize, end: usize, path: &[[u8; 4]]) -> Option<BoxHeader> {
    if path.is_empty() || end > buf.len() {
        return None;
    }
    let target = path[0];
    let mut q = start;
    while q + 8 <= end {
        let size_raw = u32::from_be_bytes(buf[q..q + 4].try_into().ok()?) as usize;
        let actual_size = if size_raw == 0 {
            end - q
        } else if size_raw == 1 {
            if q + 16 > end {
                return None;
            }
            u64::from_be_bytes(buf[q + 8..q + 16].try_into().ok()?) as usize
        } else {
            size_raw
        };
        if actual_size < 8 || q + actual_size > end {
            return None;
        }
        let typ: [u8; 4] = buf[q + 4..q + 8].try_into().ok()?;
        if typ == target {
            if path.len() == 1 {
                return Some(BoxHeader {
                    offset: q,
                    size: actual_size,
                    typ,
                });
            } else {
                let header_len = if size_raw == 1 { 16 } else { 8 };
                return find_box(buf, q + header_len, q + actual_size, &path[1..]);
            }
        }
        q += actual_size;
    }
    None
}

pub(crate) fn is_piff_senc(kind: &FourCC, payload: &[u8]) -> bool {
    kind == b"uuid" && payload.get(..16) == Some(&PIFF_SENC[..])
}

/// `saiz`, `saio`, `senc` (plain or PIFF) and `seig`/`seam` sample groups.
fn is_encryption_box(kind: &FourCC, payload: &[u8]) -> bool {
    matches!(kind, b"saiz" | b"saio" | b"senc")
        || is_piff_senc(kind, payload)
        || (matches!(kind, b"sbgp" | b"sgpd")
            && matches!(payload.get(4..8), Some(b"seig") | Some(b"seam")))
}

/// Per-sample IV size from a fragment-local `seig` sample group, matching `am-media::cenc`.
pub(crate) fn seig_iv_size(d: &[u8], children: &[Span]) -> Result<Option<u8>, RinhaError> {
    let sbgp_span = children.iter().rev().find(|s| &s.kind == b"sbgp");
    let sgpd_span = children.iter().rev().find(|s| &s.kind == b"sgpd");
    let (Some(sbgp_span), Some(sgpd_span)) = (sbgp_span, sgpd_span) else {
        return Ok(None);
    };
    let sbgp = Sbgp::parse_bytes(&d[sbgp_span.payload()])?;
    let sgpd_bytes = &d[sgpd_span.payload()];
    if &sbgp.grouping_type != b"seig" || sgpd_bytes.get(4..8) != Some(b"seig") {
        return Ok(None);
    }
    if sbgp.indices.len() != 1 {
        return Err(RinhaError::Fmp4Error(format!(
            "seig sbgp entries = {}, only 1 supported",
            sbgp.indices.len()
        )));
    }
    if sbgp.indices[0] != 65536 + 1 {
        return Err(RinhaError::Fmp4Error(
            "seig sgpd entry number must be first inside (65536 + 1)".into(),
        ));
    }
    let mut r = Reader::new(sgpd_bytes);
    let version = r.u8()?;
    r.take(7)?; // flags (3), grouping_type (4)
    let default_length = if version == 1 { r.u32()? } else { 0 };
    if version >= 2 {
        r.u32()?;
    }
    if r.u32()? == 0 {
        return Err(RinhaError::Fmp4Error("empty seig sgpd".into()));
    }
    if version == 1 && default_length == 0 {
        r.u32()?;
    }
    r.take(3)?; // reserved, pattern, isProtected
    Ok(Some(r.u8()?))
}

pub(crate) fn parse_senc(payload: &[u8], iv_hint: u8) -> Result<Senc, RinhaError> {
    let mut r = Reader::new(payload);
    let flags = r.u32()? & 0x00ff_ffff;
    let count = r.u32()? as usize;
    let body = &payload[8..];
    if flags & 0x2 == 0 {
        let size = if iv_hint != 0 {
            iv_hint as usize
        } else {
            body.len().checked_div(count).unwrap_or(0)
        };
        let mut s = Senc::default();
        match size {
            0 => {}
            8 | 16 => {
                for i in 0..count {
                    let iv = body
                        .get(i * size..(i + 1) * size)
                        .ok_or_else(|| RinhaError::Fmp4Error("truncated senc".into()))?;
                    s.ivs.push(iv.to_vec());
                }
            }
            n => {
                return Err(RinhaError::Fmp4Error(format!(
                    "unexpected derived PerSampleIVSize: {n}"
                )));
            }
        }
        return Ok(s);
    }
    let fill = |size: usize| -> Option<Senc> {
        let mut r = Reader::new(body);
        let mut s = Senc::default();
        for _ in 0..count {
            if size > 0 {
                s.ivs.push(r.take(size).ok()?.to_vec());
            }
            let n = r.u16().ok()? as usize;
            let mut subs = Vec::with_capacity(n);
            for _ in 0..n {
                subs.push(Subsample {
                    clear: r.u16().ok()? as u32,
                    protected: r.u32().ok()?,
                });
            }
            s.subsamples.push(subs);
        }
        (r.left() == 0).then_some(s)
    };
    if iv_hint != 0 {
        return fill(iv_hint as usize).ok_or_else(|| {
            RinhaError::Fmp4Error(format!(
                "error decoding senc with perSampleIVSize = {iv_hint}"
            ))
        });
    }
    [0, 8, 16]
        .into_iter()
        .find_map(fill)
        .ok_or_else(|| RinhaError::Fmp4Error("could not decode senc".into()))
}

fn parse_stsd_entries(d: &[u8], stsd: &Span) -> Result<Vec<EntryInfo>, RinhaError> {
    let payload = stsd.payload();
    if payload.len() < 8 {
        return Err(RinhaError::Fmp4Error("truncated stsd box".into()));
    }
    let count = bmff::be32(d, payload.start + 4) as usize;
    let entry_spans = bmff::spans(d, payload.start + 8, payload.end)?;
    if entry_spans.len() < count {
        return Err(RinhaError::Fmp4Error("truncated stsd entries".into()));
    }
    let mut entries = Vec::with_capacity(count);
    for span in entry_spans.into_iter().take(count) {
        let entry_payload = &d[span.payload()];
        let head = if &span.kind == b"encv" {
            78
        } else {
            audio_sample_entry_head(entry_payload)
        };
        let mut format = None;
        let mut scheme = None;
        let mut tenc = None;
        let mut constant_iv = None;
        let mut sinf_span = None;

        if entry_payload.len() >= head {
            let child_start = span.start + span.header + head;
            if let Ok(children) = bmff::spans(d, child_start, span.end) {
                if let Some(sinf) = children.into_iter().find(|c| &c.kind == b"sinf") {
                    sinf_span = Some(sinf);
                    if let Ok(sinf_children) = bmff::spans(d, sinf.start + sinf.header, sinf.end) {
                        for sc in sinf_children {
                            let sp = &d[sc.payload()];
                            match &sc.kind {
                                b"frma" if sp.len() >= 4 => {
                                    format = Some(sp[..4].try_into().unwrap());
                                }
                                b"schm" if sp.len() >= 8 => {
                                    scheme = Some(sp[4..8].try_into().unwrap());
                                }
                                b"schi" => {
                                    if let Ok(schi_children) =
                                        bmff::spans(d, sc.start + sc.header, sc.end)
                                    {
                                        if let Some(t) =
                                            schi_children.into_iter().find(|c| &c.kind == b"tenc")
                                        {
                                            let parsed = Tenc::parse(&d[t.payload()])?;
                                            if parsed.constant_iv.len() == 16 {
                                                constant_iv = Some(
                                                    parsed.constant_iv[..16].try_into().unwrap(),
                                                );
                                            }
                                            tenc = Some(parsed);
                                        }
                                    }
                                }
                                _ => {}
                            }
                        }
                    }
                }
            }
        }

        entries.push(EntryInfo {
            public: SampleEntry {
                typ: span.kind,
                offset: span.start,
                size: span.end - span.start,
                format,
                scheme,
                constant_iv,
            },
            sinf: sinf_span,
            tenc,
        });
    }
    Ok(entries)
}

fn parse_fmp4_internal(d: &[u8]) -> Result<ParsedFmp4, RinhaError> {
    let top = bmff::spans(d, 0, d.len())?;
    let moov = top
        .iter()
        .find(|b| &b.kind == b"moov")
        .ok_or_else(|| RinhaError::Fmp4Error("Missing 'moov' box in fMP4".into()))?;

    let moov_children = bmff::spans(d, moov.start + moov.header, moov.end)?;
    let mut moov_free_boxes = Vec::new();
    let mut trexs: HashMap<u32, Trex> = HashMap::new();
    let mut tracks: HashMap<u32, Vec<EntryInfo>> = HashMap::new();
    let mut all_entries = Vec::new();

    for child in &moov_children {
        match &child.kind {
            b"pssh" => moov_free_boxes.push(child.start),
            b"mvex" => {
                for mc in bmff::spans(d, child.start + child.header, child.end)? {
                    if &mc.kind == b"trex" {
                        let trex = Trex::parse_bytes(&d[mc.payload()])?;
                        trexs.insert(trex.track_id, trex);
                    }
                }
            }
            b"trak" => {
                let trak_children = bmff::spans(d, child.start + child.header, child.end)?;
                let track_id = if let Some(tkhd) = trak_children.iter().find(|c| &c.kind == b"tkhd")
                {
                    let b = &d[tkhd.payload()];
                    let at = if b.first() == Some(&1) { 20 } else { 12 };
                    if b.len() < at + 4 {
                        return Err(RinhaError::Fmp4Error("truncated tkhd".into()));
                    }
                    bmff::be32(b, at)
                } else {
                    1
                };
                if let Some(stsd_hdr) = find_box(
                    d,
                    child.start + child.header,
                    child.end,
                    &[*b"mdia", *b"minf", *b"stbl", *b"stsd"],
                ) {
                    let stsd_span = bmff::header(d, stsd_hdr.offset, stsd_hdr.offset + stsd_hdr.size)?;
                    let entries = parse_stsd_entries(d, &stsd_span)?;
                    if all_entries.is_empty() {
                        all_entries = entries.clone();
                    }
                    tracks.insert(track_id, entries);
                }
            }
            _ => {}
        }
    }

    if all_entries.is_empty() {
        return Err(RinhaError::Fmp4Error(
            "Missing 'stsd' box in moov/trak/mdia/minf/stbl".into(),
        ));
    }

    let mut trafs = Vec::new();
    let mut moof_free_boxes = Vec::new();

    for moof in top.iter().filter(|b| &b.kind == b"moof") {
        let moof_children = bmff::spans(d, moof.start + moof.header, moof.end)?;
        for child in &moof_children {
            match &child.kind {
                b"pssh" => moof_free_boxes.push(child.start),
                b"traf" => {
                    let traf_children = bmff::spans(d, child.start + child.header, child.end)?;
                    let tfhd_span = traf_children
                        .iter()
                        .find(|c| &c.kind == b"tfhd")
                        .ok_or_else(|| {
                            RinhaError::Fmp4Error(format!(
                                "Missing 'tfhd' box in traf at moof@{}",
                                moof.start
                            ))
                        })?;
                    let tfhd = Tfhd::parse_bytes(&d[tfhd_span.payload()])?;
                    let trex = trexs.get(&tfhd.track_id);
                    let sdi = tfhd.description.or(trex.map(|t| t.description)).unwrap_or(1);

                    let mut senc = None;
                    let mut free_boxes = Vec::new();
                    for tc in &traf_children {
                        let tp = &d[tc.payload()];
                        if &tc.kind == b"senc" {
                            senc = Some(tp.to_vec());
                        } else if is_piff_senc(&tc.kind, tp) {
                            senc = Some(tp[16..].to_vec());
                        }
                        if is_encryption_box(&tc.kind, tp) {
                            free_boxes.push(tc.start);
                        }
                    }
                    let seig_iv_hint = seig_iv_size(d, &traf_children)?;

                    let base = tfhd.base_data_offset.unwrap_or(moof.start as u64);
                    let mut next_data = base as i64;
                    let mut samples = Vec::new();
                    let mut has_trun = false;

                    for tc in traf_children.iter().filter(|c| &c.kind == b"trun") {
                        has_trun = true;
                        let mut trun = Trun::parse_bytes(&d[tc.payload()])?;
                        trun.fill_defaults(&tfhd, trex);
                        let start = if trun.has(TRUN_DATA_OFFSET) {
                            (base as i64).checked_add(trun.data_offset as i64).ok_or_else(|| {
                                RinhaError::Fmp4Error("trun data_offset overflows i64".into())
                            })?
                        } else {
                            next_data
                        };
                        if start < 0 {
                            return Err(RinhaError::Fmp4Error(format!(
                                "trun data_offset points before start of file ({start})"
                            )));
                        }
                        let mut cur = start as usize;
                        for s in &trun.samples {
                            let sz = s.size as usize;
                            let end = cur.checked_add(sz).ok_or_else(|| {
                                RinhaError::Fmp4Error("sample offset overflows usize".into())
                            })?;
                            if end > d.len() {
                                return Err(RinhaError::Fmp4Error(
                                    "sample table runs past the end of the file".into(),
                                ));
                            }
                            samples.push(Sample {
                                offset: cur,
                                size: sz,
                                sample_description_index: sdi,
                            });
                            cur = end;
                        }
                        next_data = cur as i64;
                    }
                    if !has_trun {
                        return Err(RinhaError::Fmp4Error(format!(
                            "Missing 'trun' box in traf at moof@{}",
                            moof.start
                        )));
                    }

                    trafs.push(TrafPlan {
                        track_id: tfhd.track_id,
                        sdi,
                        samples,
                        senc,
                        seig_iv_hint,
                        free_boxes,
                    });
                }
                _ => {}
            }
        }
    }

    Ok(ParsedFmp4 {
        entries: all_entries,
        tracks,
        trafs,
        moov_free_boxes,
        moof_free_boxes,
    })
}

/// Parse sample entries from `stsd` and all samples across `moof` fragments.
pub fn parse_fmp4(d: &[u8]) -> Result<(Vec<SampleEntry>, Vec<Sample>), RinhaError> {
    let parsed = parse_fmp4_internal(d)?;
    let entries = parsed.entries.into_iter().map(|e| e.public).collect();
    let samples = parsed.trafs.into_iter().flat_map(|t| t.samples).collect();
    Ok((entries, samples))
}

#[inline(always)]
fn xor16_slice(dst: &mut [u8], rhs: &[u8; 16]) {
    let a = u128::from_ne_bytes(dst.try_into().unwrap());
    let b = u128::from_ne_bytes(*rhs);
    dst.copy_from_slice(&(a ^ b).to_ne_bytes());
}

pub(crate) fn ctr(cipher: &Aes128Enc, sample: &mut [u8], iv: &[u8; 16], subs: &[Subsample]) {
    const CTR_BATCH: usize = 16;

    let mut counter = u128::from_be_bytes(*iv);
    let mut stream = [0u8; 16];
    let mut used = 16usize;
    let mut xor = |mut data: &mut [u8]| {
        if used < 16 {
            let take = (16 - used).min(data.len());
            for i in 0..take {
                data[i] ^= stream[used + i];
            }
            used += take;
            data = &mut data[take..];
        }
        while data.len() >= 16 {
            let full_blocks = (data.len() / 16).min(CTR_BATCH);
            let mut ks: [GenericArray<u8, U16>; CTR_BATCH] = Default::default();
            for blk in &mut ks[..full_blocks] {
                blk.copy_from_slice(&counter.to_be_bytes());
                counter = counter.wrapping_add(1);
            }
            cipher.encrypt_blocks(&mut ks[..full_blocks]);
            for (i, blk) in ks[..full_blocks].iter().enumerate() {
                let rhs: [u8; 16] = (*blk).into();
                xor16_slice(&mut data[i * 16..(i + 1) * 16], &rhs);
            }
            data = &mut data[full_blocks * 16..];
        }
        if !data.is_empty() {
            stream = counter.to_be_bytes();
            cipher.encrypt_block(GenericArray::from_mut_slice(&mut stream));
            counter = counter.wrapping_add(1);
            for (i, b) in data.iter_mut().enumerate() {
                *b ^= stream[i];
            }
            used = data.len();
        }
    };
    if subs.is_empty() {
        xor(sample);
        return;
    }
    let mut pos = 0usize;
    for s in subs {
        pos += s.clear as usize;
        let end = (pos + s.protected as usize).min(sample.len());
        if pos < end {
            xor(&mut sample[pos..end]);
        }
        pos += s.protected as usize;
    }
}

/// Batched parallel AES-128-CBC decryption for `data` (length must be a multiple of 16).
///
/// Decryption in CBC mode has no cross-block dependency until the final XOR with the previous
/// ciphertext block, so batching up to 32 blocks per `decrypt_blocks` call unlocks 8-wide
/// hardware ARMv8 AES / AES-NI pipelines as well as full fixsliced software batches, while
/// amortizing runtime CPU feature dispatch to once per 512 bytes.
pub(crate) fn cbc_decrypt_blocks(cipher: &Aes128Dec, data: &mut [u8], prev: &mut [u8; 16]) {
    const BATCH: usize = 32;
    const BATCH_BYTES: usize = BATCH * 16;

    if data.is_empty() {
        return;
    }
    if data.len() == 16 {
        let ct: [u8; 16] = data.try_into().unwrap();
        let mut blk = GenericArray::from(ct);
        cipher.decrypt_block(&mut blk);
        let pt: [u8; 16] = blk.into();
        data.copy_from_slice(&pt);
        xor16_slice(data, prev);
        *prev = ct;
        return;
    }

    let mut ct = [[0u8; 16]; BATCH];
    let mut blocks: [GenericArray<u8, U16>; BATCH] = Default::default();

    let mut chunks = data.chunks_exact_mut(BATCH_BYTES);
    for chunk in &mut chunks {
        for i in 0..BATCH {
            let src = &chunk[i * 16..(i + 1) * 16];
            ct[i].copy_from_slice(src);
            blocks[i].copy_from_slice(src);
        }
        cipher.decrypt_blocks(&mut blocks);
        let mut chain = *prev;
        for i in 0..BATCH {
            let dst = &mut chunk[i * 16..(i + 1) * 16];
            let pt: [u8; 16] = blocks[i].into();
            dst.copy_from_slice(&pt);
            xor16_slice(dst, &chain);
            chain = ct[i];
        }
        *prev = chain;
    }

    let rem = chunks.into_remainder();
    let rem_blocks = rem.len() / 16;
    if rem_blocks > 0 {
        for i in 0..rem_blocks {
            let src = &rem[i * 16..(i + 1) * 16];
            ct[i].copy_from_slice(src);
            blocks[i].copy_from_slice(src);
        }
        cipher.decrypt_blocks(&mut blocks[..rem_blocks]);
        let mut chain = *prev;
        for i in 0..rem_blocks {
            let dst = &mut rem[i * 16..(i + 1) * 16];
            let pt: [u8; 16] = blocks[i].into();
            dst.copy_from_slice(&pt);
            xor16_slice(dst, &chain);
            chain = ct[i];
        }
        *prev = chain;
    }
}

/// One `cbcs` protected range: crypt/skip pattern, restarting from `iv`.
/// Returns `true` if a trailing partial block (< 16 bytes) was left in plaintext.
fn cbcs_range(
    cipher: &Aes128Dec,
    data: &mut [u8],
    iv: &[u8; 16],
    crypt: usize,
    skip: usize,
) -> Result<bool, RinhaError> {
    let size = data.len();
    let mut prev = *iv;
    if skip == 0 {
        let aligned = size & !0xf;
        cbc_decrypt_blocks(cipher, &mut data[..aligned], &mut prev);
        return Ok(size > aligned);
    }
    if crypt == 0 {
        return Err(RinhaError::Fmp4Error(
            "cbcs pattern skips without encrypting".into(),
        ));
    }
    let mut pos = 0;
    while size - pos >= crypt {
        cbc_decrypt_blocks(cipher, &mut data[pos..pos + crypt], &mut prev);
        pos += crypt;
        if size - pos < skip {
            break;
        }
        pos += skip;
    }
    Ok(size > pos && (size - pos) & 0xf != 0)
}

pub(crate) fn cbcs(
    cipher: &Aes128Dec,
    sample: &mut [u8],
    iv: &[u8; 16],
    subs: &[Subsample],
    tenc: &Tenc,
) -> Result<bool, RinhaError> {
    let crypt = tenc.crypt_blocks as usize * 16;
    let skip = tenc.skip_blocks as usize * 16;
    if subs.is_empty() {
        return cbcs_range(cipher, sample, iv, crypt, skip);
    }
    let mut pos = 0usize;
    let mut has_partial = false;
    for s in subs {
        pos += s.clear as usize;
        if s.protected > 0 {
            let end = pos + s.protected as usize;
            if end > sample.len() {
                return Err(RinhaError::Fmp4Error("subsample outside sample".into()));
            }
            if cbcs_range(cipher, &mut sample[pos..end], iv, crypt, skip)? {
                has_partial = true;
            }
        }
        pos += s.protected as usize;
    }
    Ok(has_partial)
}

/// Decrypt all encrypted samples in an fMP4 container in-place and sanitize DRM boxes.
pub fn decrypt_fmp4_inplace(
    data: &mut [u8],
    keys: &HashMap<u32, [u8; 16]>,
) -> Result<Fmp4DecryptStats, RinhaError> {
    let parsed = parse_fmp4_internal(data)?;
    let samples_count: usize = parsed.trafs.iter().map(|t| t.samples.len()).sum();
    if samples_count == 0 {
        return Err(RinhaError::Fmp4Error("No samples found in fMP4 file".into()));
    }

    // Validate all required keys and schemes up front before mutating `data`.
    let lookup_entry = |track_id: u32, sdi: u32| -> Option<&EntryInfo> {
        let entries = parsed.tracks.get(&track_id).unwrap_or(&parsed.entries);
        sdi.checked_sub(1).and_then(|i| entries.get(i as usize))
    };

    for traf in &parsed.trafs {
        if traf.samples.is_empty() {
            continue;
        }
        if let Some(entry) = lookup_entry(traf.track_id, traf.sdi) {
            if &entry.public.typ != b"enca" {
                continue;
            }
            match entry.public.scheme.as_ref() {
                Some(b"cbcs") | Some(b"cenc") => {}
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
            if entry.public.format.is_none() {
                return Err(RinhaError::Fmp4Error(
                    "encrypted sample entry has no sinf/frma box".into(),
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

    let mut dec_ciphers = HashMap::new();
    let mut enc_ciphers = HashMap::new();
    for (&sdi, key) in keys {
        dec_ciphers.insert(sdi, Aes128Dec::new(GenericArray::from_slice(key)));
        enc_ciphers.insert(sdi, Aes128Enc::new(GenericArray::from_slice(key)));
    }

    let mut partial_blocks_count = 0usize;
    let mut total_sample_bytes = 0usize;
    let mut freed_boxes: Vec<usize> = Vec::new();
    freed_boxes.extend_from_slice(&parsed.moov_free_boxes);
    freed_boxes.extend_from_slice(&parsed.moof_free_boxes);

    for traf in &parsed.trafs {
        for s in &traf.samples {
            total_sample_bytes += s.size;
        }
        let Some(entry) = lookup_entry(traf.track_id, traf.sdi) else {
            continue;
        };
        if &entry.public.typ != b"enca" {
            continue;
        }
        let scheme = entry.public.scheme.unwrap();
        let tenc = entry.tenc.clone().unwrap_or_default();

        // A `cenc` fragment without `senc` is clear and left untouched (matches am-media::cenc).
        if &scheme == b"cenc" && traf.senc.is_none() {
            continue;
        }

        let senc = match &traf.senc {
            Some(payload) => {
                let hint = traf.seig_iv_hint.unwrap_or(tenc.iv_size);
                parse_senc(payload, hint)?
            }
            None => Senc::default(),
        };

        let is_cenc = &scheme == b"cenc";
        let dec_cipher = dec_ciphers.get(&traf.sdi).unwrap();
        let enc_cipher = enc_ciphers.get(&traf.sdi).unwrap();
        let mut iv = [0u8; 16];
        let n = tenc.constant_iv.len().min(16);
        iv[..n].copy_from_slice(&tenc.constant_iv[..n]);
        let per_sample = !senc.ivs.is_empty() && senc.ivs.len() == traf.samples.len();

        for (i, s) in traf.samples.iter().enumerate() {
            let subs = senc.subsamples.get(i).map(|v| v.as_slice()).unwrap_or(&[]);
            if per_sample {
                let v = &senc.ivs[i];
                if v.len() < 16 {
                    iv = [0u8; 16];
                }
                let n = v.len().min(16);
                iv[..n].copy_from_slice(&v[..n]);
            }
            let sample = &mut data[s.offset..s.offset + s.size];
            if is_cenc {
                ctr(enc_cipher, sample, &iv, subs);
            } else if cbcs(dec_cipher, sample, &iv, subs, &tenc)? {
                partial_blocks_count += 1;
            }
        }
        freed_boxes.extend_from_slice(&traf.free_boxes);
    }

    // Rewrite DRM metadata in place (length-preserving, matching am-hook):
    // - enca -> original codec from frma (alac / ec-3 / ac-3 / mp4a ...)
    // - sinf -> free with body zeroed
    // - moov/moof pssh and traf senc/saiz/saio/seig/seam -> free
    for entries in parsed.tracks.values() {
        for e in entries {
            if &e.public.typ == b"enca" {
                let target_fmt = e.public.format.ok_or_else(|| {
                    RinhaError::Fmp4Error("encrypted sample entry has no sinf/frma box".into())
                })?;
                data[e.public.offset + 4..e.public.offset + 8].copy_from_slice(&target_fmt);
                if let Some(sinf) = e.sinf {
                    data[sinf.start + 4..sinf.start + 8].copy_from_slice(b"free");
                    data[sinf.payload()].fill(0);
                }
            }
        }
    }
    for at in freed_boxes {
        data[at + 4..at + 8].copy_from_slice(b"free");
    }

    let mut hasher = Sha256::new();
    hasher.update(&data);
    let hash = hasher.finalize();
    let sha256_prefix = hex::encode(&hash[..8]);

    Ok(Fmp4DecryptStats {
        entries_count: parsed.entries.len(),
        samples_count,
        total_sample_bytes,
        partial_blocks_count,
        sha256_prefix,
    })
}

/// Decrypt an fMP4 file on disk using specified keys mapping.
pub fn decrypt_fmp4_file_with_keys(
    src_path: impl AsRef<Path>,
    dst_path: impl AsRef<Path>,
    keys: &HashMap<u32, [u8; 16]>,
) -> Result<Fmp4DecryptStats, RinhaError> {
    let mut data = std::fs::read(src_path.as_ref())?;

    let stats = decrypt_fmp4_inplace(&mut data, keys)?;

    std::fs::write(dst_path.as_ref(), &data)?;

    Ok(stats)
}

/// Key table for an Apple Music track: a single sample entry uses the content key; with two
/// entries the first one (the prefetch segment) uses the prefetch key and the second the
/// content key.
pub fn track_keys(
    entries: usize,
    content_key: &[u8; 16],
    prefetch_key: Option<&[u8; 16]>,
) -> HashMap<u32, [u8; 16]> {
    let mut keys = HashMap::new();
    if entries <= 1 {
        keys.insert(1, *content_key);
    } else {
        keys.insert(1, prefetch_key.copied().unwrap_or(PREFETCH_KEY));
        keys.insert(2, *content_key);
    }
    keys
}

/// Decrypt an fMP4 file on disk given track content key and optional prefetch key.
/// The output is still a fragmented MP4; see [`decrypt_fmp4_to_mp4_file`] for a standard MP4.
pub fn decrypt_fmp4_file(
    src_path: impl AsRef<Path>,
    dst_path: impl AsRef<Path>,
    content_key: &[u8; 16],
    prefetch_key: Option<&[u8; 16]>,
) -> Result<Fmp4DecryptStats, RinhaError> {
    let data = std::fs::read(src_path.as_ref())?;
    let (entries, _) = parse_fmp4(&data)?;
    let keys = track_keys(entries.len(), content_key, prefetch_key);
    decrypt_fmp4_file_with_keys(src_path, dst_path, &keys)
}

/// Decrypt `data` in place, then convert the resulting fragmented MP4 into a standard
/// (progressive) MP4, repairing the ALAC end tag on the way unless `options` disables it.
///
/// Returns the progressive MP4. `data` is left as the decrypted fMP4.
pub fn decrypt_fmp4_to_mp4(
    data: &mut [u8],
    keys: &HashMap<u32, [u8; 16]>,
    options: &DefragOptions,
) -> Result<(Vec<u8>, DecryptMp4Stats), RinhaError> {
    let decrypt = decrypt_fmp4_inplace(data, keys)?;
    let (mp4, defrag) = defragment(data, options)?;
    let stats = DecryptMp4Stats {
        decrypt,
        alac_end_tags_repaired: defrag.alac_end_tags_repaired,
        output_size: mp4.len() as u64,
        output_sha256_prefix: hex::encode(&Sha256::digest(&mp4)[..8]),
    };
    Ok((mp4, stats))
}

/// Decrypt an fMP4 file on disk and write the result as a standard MP4 using the
/// fused single-pass streaming pipeline (low memory footprint, batched AES decryption).
pub fn decrypt_fmp4_to_mp4_file(
    src_path: impl AsRef<Path>,
    dst_path: impl AsRef<Path>,
    content_key: &[u8; 16],
    prefetch_key: Option<&[u8; 16]>,
    options: &DefragOptions,
) -> Result<DecryptMp4Stats, RinhaError> {
    crate::stream::decrypt_fmp4_to_mp4_file_streaming(
        src_path.as_ref(),
        dst_path.as_ref(),
        content_key,
        prefetch_key,
        options,
        true,
    )
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::aes::cbc_encrypt;

    fn make_box(typ: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let size = (payload.len() + 8) as u32;
        let mut b = Vec::new();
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

    /// ISO/IEC 23001-7 v1 `tenc` box with a 16-byte constant IV (pattern = crypt:skip).
    fn cbcs_tenc(iv: &[u8; 16], crypt_blocks: u8, skip_blocks: u8) -> Vec<u8> {
        let mut p = vec![
            0,                                              // reserved
            (crypt_blocks << 4) | (skip_blocks & 0x0f),     // pattern
            1,                                              // isProtected
            0,                                              // perSampleIVSize = 0 (constant IV)
        ];
        p.extend_from_slice(&[0u8; 16]); // KID
        p.push(16); // constant_IV_size
        p.extend_from_slice(iv);
        full_box(b"tenc", 1, 0, &p)
    }

    /// ISO/IEC 23001-7 v0 `tenc` box for `cenc` with 8-byte per-sample IVs.
    fn cenc_tenc(iv_size: u8) -> Vec<u8> {
        let mut p = vec![0, 0, 1, iv_size];
        p.extend_from_slice(&[0x55u8; 16]); // KID
        full_box(b"tenc", 0, 0, &p)
    }

    fn sinf_box(codec: &[u8; 4], scheme: &[u8; 4], tenc: &[u8]) -> Vec<u8> {
        let frma = make_box(b"frma", codec);
        let schm = full_box(b"schm", 0, 0, &[&scheme[..], &0x0001_0000u32.to_be_bytes()].concat());
        let schi = make_box(b"schi", tenc);
        make_box(b"sinf", &[frma, schm, schi].concat())
    }

    fn audio_init(entries: &[Vec<u8>], with_pssh: bool) -> Vec<u8> {
        let mut mvhd = vec![0u8; 100];
        mvhd[12..16].copy_from_slice(&48000u32.to_be_bytes());
        let mut tkhd = vec![0u8; 84];
        tkhd[3] = 3;
        tkhd[12..16].copy_from_slice(&1u32.to_be_bytes());
        let mut mdhd = vec![0u8; 24];
        mdhd[12..16].copy_from_slice(&48000u32.to_be_bytes());
        let hdlr = full_box(b"hdlr", 0, 0, &[&[0u8; 4][..], b"soun", &[0; 13]].concat());
        let mut stsd_body = (entries.len() as u32).to_be_bytes().to_vec();
        for e in entries {
            stsd_body.extend_from_slice(e);
        }
        let stsd = full_box(b"stsd", 0, 0, &stsd_body);
        let stbl = make_box(b"stbl", &[stsd, full_box(b"stts", 0, 0, &[0; 4])].concat());
        let minf = make_box(b"minf", &stbl);
        let mdia = make_box(b"mdia", &[make_box(b"mdhd", &mdhd), hdlr, minf].concat());
        let trak = make_box(b"trak", &[make_box(b"tkhd", &tkhd), mdia].concat());
        let trex = full_box(b"trex", 0, 0, &[1u32, 1, 1024, 0, 0].map(u32::to_be_bytes).concat());
        let mut moov_body = [make_box(b"mvhd", &mvhd), trak, make_box(b"mvex", &trex)].concat();
        if with_pssh {
            moov_body.extend_from_slice(&full_box(b"pssh", 0, 0, &[0xaa; 20]));
        }
        [make_box(b"ftyp", b"iso5\0\0\0\x01iso5"), make_box(b"moov", &moov_body)].concat()
    }

    #[test]
    fn test_inplace_sample_cbc_decryption() {
        let key = [0x42u8; 16];
        let iv = [0x24u8; 16];
        let plaintext = b"0123456789abcdefABCDEF0123456789TAIL!";
        let ct_blocks = cbc_encrypt(&key, &iv, &plaintext[..32]).unwrap();

        let mut data = Vec::new();
        data.extend_from_slice(&ct_blocks);
        data.extend_from_slice(&plaintext[32..]);

        let cipher = Aes128Dec::new(GenericArray::from_slice(&key));
        let mut prev = iv;
        let aligned = data.len() & !0xf;
        cbc_decrypt_blocks(&cipher, &mut data[..aligned], &mut prev);

        assert_eq!(&data[..], &plaintext[..]);
    }

    #[test]
    fn test_fmp4_parse_and_decrypt_roundtrip() {
        let key = [0x11u8; 16];
        let iv = [0x77u8; 16];

        let sinf = sinf_box(b"alac", b"cbcs", &cbcs_tenc(&iv, 0, 0));
        let mut enca_payload = vec![0u8; 28];
        enca_payload.extend_from_slice(&sinf);
        let enca = make_box(b"enca", &enca_payload);

        let mut stsd_payload = vec![0, 0, 0, 0, 0, 0, 0, 1];
        stsd_payload.extend_from_slice(&enca);
        let stsd = make_box(b"stsd", &stsd_payload);
        let stbl = make_box(b"stbl", &stsd);
        let minf = make_box(b"minf", &stbl);
        let mdia = make_box(b"mdia", &minf);
        let trak = make_box(b"trak", &mdia);
        let moov = make_box(b"moov", &trak);

        // 32 bytes (2 blocks) + 7 bytes plaintext tail = 39 bytes
        let plaintext_sample = b"AppleMusicALACData1234567890ABCDEFTRAIL";
        let ct_blocks = cbc_encrypt(&key, &iv, &plaintext_sample[..32]).unwrap();
        let mut ct_sample = Vec::new();
        ct_sample.extend_from_slice(&ct_blocks);
        ct_sample.extend_from_slice(&plaintext_sample[32..]);

        let mut tfhd_payload = Vec::new();
        tfhd_payload.extend_from_slice(&[0, 0, 0, 2]); // flags = 0x02 (sdi present)
        tfhd_payload.extend_from_slice(&1u32.to_be_bytes());
        tfhd_payload.extend_from_slice(&1u32.to_be_bytes());
        let tfhd = make_box(b"tfhd", &tfhd_payload);

        let mut trun_payload = Vec::new();
        trun_payload.extend_from_slice(&[0, 0, 2, 1]); // data_offset | sample_size
        trun_payload.extend_from_slice(&1u32.to_be_bytes());
        let traf_size_approx = 8 + tfhd.len() + 8 + (4 + 4 + 4 + 4);
        let moof_size = (8 + traf_size_approx) as i32;
        trun_payload.extend_from_slice(&(moof_size + 8).to_be_bytes()); // past moof + mdat header
        trun_payload.extend_from_slice(&(ct_sample.len() as u32).to_be_bytes());
        let trun = make_box(b"trun", &trun_payload);

        let traf = make_box(b"traf", &[tfhd, trun].concat());
        let moof = make_box(b"moof", &traf);
        let mdat = make_box(b"mdat", &ct_sample);

        let mut fmp4_bytes = Vec::new();
        fmp4_bytes.extend_from_slice(&moov);
        let sample_offset = fmp4_bytes.len() + moof.len() + 8;
        fmp4_bytes.extend_from_slice(&moof);
        fmp4_bytes.extend_from_slice(&mdat);

        let mut keys = HashMap::new();
        keys.insert(1, key);

        let stats = decrypt_fmp4_inplace(&mut fmp4_bytes, &keys).unwrap();
        assert_eq!(stats.entries_count, 1);
        assert_eq!(stats.samples_count, 1);
        assert_eq!(stats.partial_blocks_count, 1);
        assert_eq!(stats.total_sample_bytes, 39);
        assert_eq!(&fmp4_bytes[sample_offset..sample_offset + 39], &plaintext_sample[..]);

        // Metadata patched: enca -> alac, sinf -> zeroed free (no frma left behind).
        let (entries_after, _) = parse_fmp4(&fmp4_bytes).unwrap();
        assert_eq!(&entries_after[0].typ, b"alac");
        assert!(!fmp4_bytes.windows(4).any(|w| w == b"sinf"));
        assert!(!fmp4_bytes.windows(4).any(|w| w == b"frma"));
        assert!(find_box(
            &fmp4_bytes,
            entries_after[0].offset + 36,
            entries_after[0].offset + entries_after[0].size,
            &[*b"free"]
        )
        .is_some());
    }

    #[test]
    fn decrypts_atmos_ec3_with_qt_v1_entry_pssh_and_seig_seam_to_mp4() {
        let key = [0x33u8; 16];
        let iv = [0x44u8; 16];
        // QuickTime AudioSampleEntry v1 (version = 1 -> 44-byte header before child boxes).
        let mut enca_body = vec![0u8; 44];
        enca_body[8..10].copy_from_slice(&1u16.to_be_bytes());
        enca_body.extend_from_slice(&make_box(b"dec3", &[0x10, 0x20, 0x30, 0x40]));
        enca_body.extend_from_slice(&sinf_box(b"ec-3", b"cbcs", &cbcs_tenc(&iv, 0, 0)));
        let enca = make_box(b"enca", &enca_body);

        // Two identical encrypted entries (prefetch + content) + moov/pssh.
        let init = audio_init(&[enca.clone(), enca], true);

        let clear1 = vec![0x0bu8; 48];
        let clear2 = vec![0x77u8; 48];
        let ct1 = cbc_encrypt(&key, &iv, &clear1).unwrap();
        let ct2 = cbc_encrypt(&key, &iv, &clear2).unwrap();

        let tfhd = full_box(b"tfhd", 0, 0x02, &[1u32.to_be_bytes(), 1u32.to_be_bytes()].concat());
        let seig = full_box(b"sbgp", 0, 0, &[&b"seig"[..], &1u32.to_be_bytes(), &2u32.to_be_bytes(), &1u32.to_be_bytes()].concat());
        let seam = full_box(b"sbgp", 0, 0, &[&b"seam"[..], &1u32.to_be_bytes(), &2u32.to_be_bytes(), &1u32.to_be_bytes()].concat());
        let roll = full_box(b"sbgp", 0, 0, &[&b"roll"[..], &1u32.to_be_bytes(), &2u32.to_be_bytes(), &1u32.to_be_bytes()].concat());
        let saiz = full_box(b"saiz", 0, 0, &[0; 9]);
        let saio = full_box(b"saio", 0, 0, &[0, 0, 0, 1, 0, 0, 0, 0]);
        let make_trun = |off: i32| {
            full_box(
                b"trun",
                0,
                0x201,
                &[2u32.to_be_bytes(), (off as u32).to_be_bytes(), 48u32.to_be_bytes(), 48u32.to_be_bytes()].concat(),
            )
        };
        let pssh = full_box(b"pssh", 0, 0, &[0xbb; 16]);
        let traf_len = 8 + tfhd.len() + seig.len() + seam.len() + roll.len() + saiz.len() + saio.len() + make_trun(0).len();
        let moof_len = 8 + pssh.len() + traf_len;
        let trun = make_trun((moof_len + 8) as i32);
        let traf = make_box(b"traf", &[tfhd, seig, seam, roll, saiz, saio, trun].concat());
        let moof = make_box(b"moof", &[pssh, traf].concat());
        let mdat = make_box(b"mdat", &[ct1, ct2].concat());

        let mut fmp4 = [init, moof, mdat].concat();
        let mut keys = HashMap::new();
        keys.insert(1, key);
        keys.insert(2, key);

        let (mp4, stats) = decrypt_fmp4_to_mp4(&mut fmp4, &keys, &DefragOptions::default()).unwrap();
        assert_eq!(stats.alac_end_tags_repaired, 0);
        // Decrypted fMP4 must have no pssh/sinf/seig/seam/saiz/saio left, while keeping roll.
        for gone in [b"enca", b"sinf", b"frma", b"pssh", b"saiz", b"saio"] {
            assert!(!fmp4.windows(4).any(|w| w == gone), "leftover {} in fmp4", bmff::fourcc(gone));
        }
        assert!(fmp4.windows(4).any(|w| w == b"roll"));

        // Progressive MP4: ec-3 + dec3 preserved, duplicate entries merged, no pssh/free/mvex, exact samples.
        let top = top_boxes(&mp4).unwrap();
        assert_eq!(top.iter().map(|b| b.typ).collect::<Vec<_>>(), [*b"ftyp", *b"moov", *b"mdat"]);
        let moov = &mp4[top[1].offset..top[1].offset + top[1].size];
        for gone in [b"pssh", b"mvex", b"sinf", b"enca", b"free"] {
            assert!(!moov.windows(4).any(|w| w == gone), "leftover {} in moov", bmff::fourcc(gone));
        }
        assert!(moov.windows(4).any(|w| w == b"ec-3"));
        assert!(moov.windows(4).any(|w| w == b"dec3"));
        let mdat_payload = &mp4[top[2].offset + 8..top[2].offset + top[2].size];
        assert_eq!(mdat_payload, &[clear1, clear2].concat()[..]);
    }

    #[test]
    fn decrypts_aac_cenc_with_per_sample_ivs_subsamples_and_multi_trun() {
        let key = [0x22u8; 16];
        let mut enca_body = vec![0u8; 28];
        enca_body.extend_from_slice(&make_box(b"esds", &[0, 0, 0, 0, 3, 4, 5, 6]));
        enca_body.extend_from_slice(&sinf_box(b"mp4a", b"cenc", &cenc_tenc(8)));
        let init = audio_init(&[make_box(b"enca", &enca_body)], true);

        let clear = [b"AA_first_aac_sample_payload_1234".to_vec(), b"BB_second_aac_sample_payload_567".to_vec()];
        let cipher = Aes128Enc::new(GenericArray::from_slice(&key));
        let ivs = [[1u8; 8], [2u8; 8]];
        let mut encrypted = Vec::new();
        for (i, c) in clear.iter().enumerate() {
            let mut s = c.clone();
            let protected = (s.len() - 2) as u32;
            let mut iv = [0u8; 16];
            iv[..8].copy_from_slice(&ivs[i]);
            ctr(&cipher, &mut s, &iv, &[Subsample { clear: 2, protected }]);
            encrypted.push(s);
        }

        // senc: flags = 2 (subsamples), 2 samples, 8-byte IV + 1 subsample (2 clear, rest protected)
        let mut senc_body = 2u32.to_be_bytes().to_vec();
        for (i, s) in encrypted.iter().enumerate() {
            senc_body.extend_from_slice(&ivs[i]);
            senc_body.extend_from_slice(&1u16.to_be_bytes());
            senc_body.extend_from_slice(&2u16.to_be_bytes());
            senc_body.extend_from_slice(&((s.len() - 2) as u32).to_be_bytes());
        }
        let senc = full_box(b"senc", 0, 2, &senc_body);
        // tfhd omits sample_description_index (falls back to trex = 1).
        let tfhd = full_box(b"tfhd", 0, 0, &1u32.to_be_bytes());
        // Two truns: first has data_offset, second omits data_offset (follows immediately).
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

        let mut fmp4 = [init, moof, mdat].concat();
        let mut keys = HashMap::new();
        keys.insert(1, key);

        let (mp4, stats) = decrypt_fmp4_to_mp4(&mut fmp4, &keys, &DefragOptions::default()).unwrap();
        assert_eq!(stats.decrypt.samples_count, 2);
        assert_eq!(stats.alac_end_tags_repaired, 0);
        let top = top_boxes(&mp4).unwrap();
        assert_eq!(top.iter().map(|b| b.typ).collect::<Vec<_>>(), [*b"ftyp", *b"moov", *b"mdat"]);
        assert_eq!(&mp4[top[2].offset + 8..top[2].offset + top[2].size], &[clear[0].clone(), clear[1].clone()].concat()[..]);
        let moov = &mp4[top[1].offset..top[1].offset + top[1].size];
        assert!(moov.windows(4).any(|w| w == b"mp4a"));
        assert!(moov.windows(4).any(|w| w == b"esds"));
        assert!(!moov.windows(4).any(|w| w == b"pssh"));
    }
}
