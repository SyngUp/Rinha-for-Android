use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use std::path::Path;
use std::sync::{Mutex, OnceLock};
use std::time::{Instant, SystemTime};

#[cfg(unix)]
use std::os::unix::io::FromRawFd;

#[cfg(unix)]
extern "C" {
    fn dup(oldfd: std::os::raw::c_int) -> std::os::raw::c_int;
}

static KEY1_CACHE: OnceLock<Mutex<Option<(String, [u8; 16])>>> = OnceLock::new();

struct CachedCover {
    path: String,
    len: u64,
    modified: Option<SystemTime>,
    encoded_box: Vec<u8>,
}

static COVER_CACHE: OnceLock<Mutex<Option<CachedCover>>> = OnceLock::new();

fn cached_key1(android_id: &str) -> Result<[u8; 16], rinha::RinhaError> {
    let lock = KEY1_CACHE.get_or_init(|| Mutex::new(None));
    if let Ok(guard) = lock.lock() {
        if let Some((ref cached_id, key1)) = *guard {
            if cached_id == android_id {
                return Ok(key1);
            }
        }
    }
    let ident = rinha::DeviceIdentity::load(Some(android_id), None, None)?;
    let key1 = rinha::derive_key1(&ident, None)?;
    if let Ok(mut guard) = lock.lock() {
        *guard = Some((android_id.to_owned(), key1));
    }
    Ok(key1)
}

#[no_mangle]
pub extern "system" fn Java_dev_rinha_android_NativeRinha_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let version = format!("rinha-{}", env!("CARGO_PKG_VERSION"));
    env.new_string(version)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_dev_rinha_android_NativeRinha_nativeDecrypt(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
    output: JString,
    content_key: JString,
    android_id: JString,
    title: JString,
    artist: JString,
    album: JString,
    track_number: jni::sys::jint,
    cover_path: JString,
) -> jstring {
    let result = (|| -> Result<String, Box<dyn std::error::Error>> {
        let input = env.get_string(&input)?.to_str()?.to_owned();
        let output = env.get_string(&output)?.to_str()?.to_owned();
        let content_key = env.get_string(&content_key)?.to_str()?.to_owned();
        let android_id = env.get_string(&android_id)?.to_str()?.to_owned();
        let title = env.get_string(&title)?.to_str()?.to_owned();
        let artist = env.get_string(&artist)?.to_str()?.to_owned();
        let album = env.get_string(&album)?.to_str()?.to_owned();
        let cover_path = env.get_string(&cover_path)?.to_str()?.to_owned();
        decrypt_to_path(
            &input,
            &output,
            &content_key,
            &android_id,
            &TagInput {
                title: &title,
                artist: &artist,
                album: &album,
                album_artist: "",
                year: 0,
                genre: "",
                track_number: track_number.max(0) as u16,
                track_count: 0,
                disc_number: 0,
                disc_count: 0,
                cover_path: Path::new(&cover_path),
                lyrics: "",
            },
        )
    })();
    match result {
        Ok(message) => env.new_string(message).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
        Err(error) => env.new_string(format!("error: {error}")).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_rinha_android_NativeRinha_nativeDecryptFull(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
    output: JString,
    content_key: JString,
    android_id: JString,
    title: JString,
    artist: JString,
    album: JString,
    album_artist: JString,
    year: jni::sys::jint,
    genre: JString,
    track_number: jni::sys::jint,
    track_count: jni::sys::jint,
    disc_number: jni::sys::jint,
    disc_count: jni::sys::jint,
    cover_path: JString,
) -> jstring {
    let result = (|| -> Result<String, Box<dyn std::error::Error>> {
        let input = env.get_string(&input)?.to_str()?.to_owned();
        let output = env.get_string(&output)?.to_str()?.to_owned();
        let content_key = env.get_string(&content_key)?.to_str()?.to_owned();
        let android_id = env.get_string(&android_id)?.to_str()?.to_owned();
        let title = env.get_string(&title)?.to_str()?.to_owned();
        let artist = env.get_string(&artist)?.to_str()?.to_owned();
        let album = env.get_string(&album)?.to_str()?.to_owned();
        let album_artist = env.get_string(&album_artist)?.to_str()?.to_owned();
        let genre = env.get_string(&genre)?.to_str()?.to_owned();
        let cover_path = env.get_string(&cover_path)?.to_str()?.to_owned();
        decrypt_to_path(
            &input,
            &output,
            &content_key,
            &android_id,
            &TagInput {
                title: &title,
                artist: &artist,
                album: &album,
                album_artist: &album_artist,
                year: year.max(0) as u32,
                genre: &genre,
                track_number: track_number.max(0) as u16,
                track_count: track_count.max(0) as u16,
                disc_number: disc_number.max(0) as u16,
                disc_count: disc_count.max(0) as u16,
                cover_path: Path::new(&cover_path),
                lyrics: "",
            },
        )
    })();
    match result {
        Ok(message) => env.new_string(message).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
        Err(error) => env.new_string(format!("error: {error}")).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_rinha_android_NativeRinha_nativeDecryptWithLyrics(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
    output: JString,
    content_key: JString,
    android_id: JString,
    title: JString,
    artist: JString,
    album: JString,
    album_artist: JString,
    year: jni::sys::jint,
    genre: JString,
    track_number: jni::sys::jint,
    track_count: jni::sys::jint,
    disc_number: jni::sys::jint,
    disc_count: jni::sys::jint,
    cover_path: JString,
    lyrics: JString,
) -> jstring {
    let result = (|| -> Result<String, Box<dyn std::error::Error>> {
        let input = env.get_string(&input)?.to_str()?.to_owned();
        let output = env.get_string(&output)?.to_str()?.to_owned();
        let content_key = env.get_string(&content_key)?.to_str()?.to_owned();
        let android_id = env.get_string(&android_id)?.to_str()?.to_owned();
        let title = env.get_string(&title)?.to_str()?.to_owned();
        let artist = env.get_string(&artist)?.to_str()?.to_owned();
        let album = env.get_string(&album)?.to_str()?.to_owned();
        let album_artist = env.get_string(&album_artist)?.to_str()?.to_owned();
        let genre = env.get_string(&genre)?.to_str()?.to_owned();
        let cover_path = env.get_string(&cover_path)?.to_str()?.to_owned();
        let lyrics = env.get_string(&lyrics)?.to_str()?.to_owned();
        decrypt_to_path(
            &input,
            &output,
            &content_key,
            &android_id,
            &TagInput {
                title: &title,
                artist: &artist,
                album: &album,
                album_artist: &album_artist,
                year: year.max(0) as u32,
                genre: &genre,
                track_number: track_number.max(0) as u16,
                track_count: track_count.max(0) as u16,
                disc_number: disc_number.max(0) as u16,
                disc_count: disc_count.max(0) as u16,
                cover_path: Path::new(&cover_path),
                lyrics: &lyrics,
            },
        )
    })();
    match result {
        Ok(message) => env.new_string(message).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
        Err(error) => env.new_string(format!("error: {error}")).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
    }
}

/// Zero-copy streaming export directly into an already-opened OS file descriptor
/// (e.g. Android MediaStore `ParcelFileDescriptor.getFd()`), eliminating temporary
/// staging files and double disk I/O. The descriptor is `dup()`ed internally so Java
/// retains sole ownership of the original `ParcelFileDescriptor`.
#[no_mangle]
pub extern "system" fn Java_dev_rinha_android_NativeRinha_nativeDecryptToFd(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
    output_fd: jni::sys::jint,
    content_key: JString,
    android_id: JString,
    title: JString,
    artist: JString,
    album: JString,
    album_artist: JString,
    year: jni::sys::jint,
    genre: JString,
    track_number: jni::sys::jint,
    track_count: jni::sys::jint,
    disc_number: jni::sys::jint,
    disc_count: jni::sys::jint,
    cover_path: JString,
    lyrics: JString,
) -> jstring {
    let result = (|| -> Result<String, Box<dyn std::error::Error>> {
        let input = env.get_string(&input)?.to_str()?.to_owned();
        let content_key = env.get_string(&content_key)?.to_str()?.to_owned();
        let android_id = env.get_string(&android_id)?.to_str()?.to_owned();
        let title = env.get_string(&title)?.to_str()?.to_owned();
        let artist = env.get_string(&artist)?.to_str()?.to_owned();
        let album = env.get_string(&album)?.to_str()?.to_owned();
        let album_artist = env.get_string(&album_artist)?.to_str()?.to_owned();
        let genre = env.get_string(&genre)?.to_str()?.to_owned();
        let cover_path = env.get_string(&cover_path)?.to_str()?.to_owned();
        let lyrics = env.get_string(&lyrics)?.to_str()?.to_owned();
        decrypt_to_fd(
            &input,
            output_fd,
            &content_key,
            &android_id,
            &TagInput {
                title: &title,
                artist: &artist,
                album: &album,
                album_artist: &album_artist,
                year: year.max(0) as u32,
                genre: &genre,
                track_number: track_number.max(0) as u16,
                track_count: track_count.max(0) as u16,
                disc_number: disc_number.max(0) as u16,
                disc_count: disc_count.max(0) as u16,
                cover_path: Path::new(&cover_path),
                lyrics: &lyrics,
            },
        )
    })();
    match result {
        Ok(message) => env.new_string(message).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
        Err(error) => env.new_string(format!("error: {error}")).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
    }
}

struct TagInput<'a> {
    title: &'a str,
    artist: &'a str,
    album: &'a str,
    album_artist: &'a str,
    year: u32,
    genre: &'a str,
    track_number: u16,
    track_count: u16,
    disc_number: u16,
    disc_count: u16,
    cover_path: &'a Path,
    lyrics: &'a str,
}

fn prepare_key_and_options(
    content_key: &str,
    android_id: &str,
    tags_input: &TagInput<'_>,
) -> Result<([u8; 16], rinha::DefragOptions), Box<dyn std::error::Error>> {
    let ck = rinha::ContentKey::parse(content_key)?;
    let key1 = cached_key1(android_id)?;
    let key = rinha::extract::extract_with_key1(&ck, &key1, false)?.key;
    let tags = build_ilst_full(tags_input);
    let options = rinha::DefragOptions::default().with_ilst(tags);
    Ok((key, options))
}

fn decrypt_to_path(
    input: &str,
    output: &str,
    content_key: &str,
    android_id: &str,
    tags_input: &TagInput<'_>,
) -> Result<String, Box<dyn std::error::Error>> {
    let started = Instant::now();
    let (key, options) = prepare_key_and_options(content_key, android_id, tags_input)?;
    let stats = rinha::stream::decrypt_fmp4_to_mp4_file_streaming(
        Path::new(input),
        Path::new(output),
        &key,
        None,
        &options,
        false,
    )?;
    let elapsed_ms = started.elapsed().as_millis();
    Ok(format!(
        "entries={} samples={} bytes={} mode=path ms={}",
        stats.decrypt.entries_count, stats.decrypt.samples_count, stats.output_size, elapsed_ms
    ))
}

#[cfg(unix)]
fn decrypt_to_fd(
    input: &str,
    output_fd: jni::sys::jint,
    content_key: &str,
    android_id: &str,
    tags_input: &TagInput<'_>,
) -> Result<String, Box<dyn std::error::Error>> {
    if output_fd < 0 {
        return Err("invalid output file descriptor".into());
    }
    let started = Instant::now();
    let (key, options) = prepare_key_and_options(content_key, android_id, tags_input)?;
    let mut reader = std::fs::File::open(Path::new(input))?;
    let duped = unsafe { dup(output_fd) };
    if duped < 0 {
        return Err(std::io::Error::last_os_error().into());
    }
    let out_file = unsafe { std::fs::File::from_raw_fd(duped) };
    let stats = rinha::stream::decrypt_fmp4_to_mp4_stream(
        &mut reader,
        out_file,
        &key,
        None,
        &options,
        false,
    )?;
    let elapsed_ms = started.elapsed().as_millis();
    Ok(format!(
        "entries={} samples={} bytes={} mode=fd ms={}",
        stats.decrypt.entries_count, stats.decrypt.samples_count, stats.output_size, elapsed_ms
    ))
}

#[cfg(not(unix))]
fn decrypt_to_fd(
    _input: &str,
    _output_fd: jni::sys::jint,
    _content_key: &str,
    _android_id: &str,
    _tags_input: &TagInput<'_>,
) -> Result<String, Box<dyn std::error::Error>> {
    Err("nativeDecryptToFd is only supported on Unix/Android targets".into())
}

fn box_bytes(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(payload.len() + 8);
    out.extend_from_slice(&((payload.len() + 8) as u32).to_be_bytes());
    out.extend_from_slice(kind);
    out.extend_from_slice(payload);
    out
}

fn text_item(kind: &[u8; 4], value: &str) -> Vec<u8> {
    let mut data = Vec::with_capacity(8 + value.len());
    data.extend_from_slice(&[0, 0, 0, 1, 0, 0, 0, 0]);
    data.extend_from_slice(value.as_bytes());
    box_bytes(kind, &box_bytes(b"data", &data))
}

fn cover_item(path: &Path) -> Option<Vec<u8>> {
    let path_str = path.to_str()?;
    if path_str.is_empty() {
        return None;
    }
    let meta = std::fs::metadata(path).ok()?;
    let len = meta.len();
    if len == 0 {
        return None;
    }
    let modified = meta.modified().ok();

    let lock = COVER_CACHE.get_or_init(|| Mutex::new(None));
    if let Ok(guard) = lock.lock() {
        if let Some(ref cached) = *guard {
            if cached.path == path_str && cached.len == len && cached.modified == modified {
                return Some(cached.encoded_box.clone());
            }
        }
    }

    let bytes = std::fs::read(path).ok()?;
    if bytes.is_empty() {
        return None;
    }
    let kind = if bytes.len() >= 8 && bytes[..4] == [0x89, 0x50, 0x4E, 0x47] { 14 } else { 13 };
    let mut data = Vec::with_capacity(8 + bytes.len());
    data.extend_from_slice(&[0, 0, 0, kind, 0, 0, 0, 0]);
    data.extend_from_slice(&bytes);
    let encoded_box = box_bytes(b"covr", &box_bytes(b"data", &data));

    if let Ok(mut guard) = lock.lock() {
        *guard = Some(CachedCover {
            path: path_str.to_owned(),
            len,
            modified,
            encoded_box: encoded_box.clone(),
        });
    }
    Some(encoded_box)
}

fn build_ilst_full(info: &TagInput<'_>) -> Vec<u8> {
    let mut tags = Vec::new();
    if !info.title.is_empty() { tags.extend(text_item(b"\xa9nam", info.title)); }
    if !info.artist.is_empty() { tags.extend(text_item(b"\xa9ART", info.artist)); }
    if !info.album.is_empty() { tags.extend(text_item(b"\xa9alb", info.album)); }
    if !info.album_artist.is_empty() { tags.extend(text_item(b"aART", info.album_artist)); }
    if info.year > 0 { tags.extend(text_item(b"\xa9day", &info.year.to_string())); }
    if !info.genre.is_empty() { tags.extend(text_item(b"\xa9gen", info.genre)); }
    if info.track_number > 0 {
        // Standard iTunes `trkn` binary payload is 8 bytes: 2B reserved, 2B track, 2B total, 2B reserved.
        let mut data = vec![0, 0, 0, 0, 0, 0, 0, 0, 0, 0];
        data.extend_from_slice(&info.track_number.to_be_bytes());
        data.extend_from_slice(&info.track_count.to_be_bytes());
        data.extend_from_slice(&0u16.to_be_bytes());
        tags.extend(box_bytes(b"trkn", &box_bytes(b"data", &data)));
    }
    if info.disc_number > 0 {
        // Standard iTunes `disk` binary payload is 6 bytes: 2B reserved, 2B disc, 2B total.
        let mut data = vec![0, 0, 0, 0, 0, 0, 0, 0, 0, 0];
        data.extend_from_slice(&info.disc_number.to_be_bytes());
        data.extend_from_slice(&info.disc_count.to_be_bytes());
        tags.extend(box_bytes(b"disk", &box_bytes(b"data", &data)));
    }
    if let Some(cover) = cover_item(info.cover_path) { tags.extend(cover); }
    if !info.lyrics.is_empty() { tags.extend(text_item(b"\xa9lyr", info.lyrics)); }
    tags
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ilst_encodes_full_itunes_tags_cover_and_lyrics() {
        let sample_lrc = "[00:05.97]Disappointment takes us by surprise\n[00:05.97]失望总让我们措手不及";
        let ilst = build_ilst_full(&TagInput {
            title: "Song",
            artist: "Artist",
            album: "Album",
            album_artist: "Album Artist",
            year: 2025,
            genre: "Pop",
            track_number: 3,
            track_count: 12,
            disc_number: 1,
            disc_count: 2,
            cover_path: Path::new(""),
            lyrics: sample_lrc,
        });
        let spans = rinha::bmff::spans(&ilst, 0, ilst.len()).unwrap();
        let kinds: Vec<[u8; 4]> = spans.iter().map(|s| s.kind).collect();
        assert!(kinds.contains(b"\xa9nam"));
        assert!(kinds.contains(b"\xa9ART"));
        assert!(kinds.contains(b"\xa9alb"));
        assert!(kinds.contains(b"aART"));
        assert!(kinds.contains(b"\xa9day"));
        assert!(kinds.contains(b"\xa9gen"));
        assert!(kinds.contains(b"\xa9lyr"));

        let lyr = spans.iter().find(|s| &s.kind == b"\xa9lyr").unwrap();
        let ldata = rinha::bmff::spans(&ilst, lyr.start + lyr.header, lyr.end).unwrap();
        assert_eq!(ldata.len(), 1);
        let payload = &ilst[ldata[0].payload()];
        assert_eq!(&payload[..8], &[0, 0, 0, 1, 0, 0, 0, 0]);
        assert_eq!(std::str::from_utf8(&payload[8..]).unwrap(), sample_lrc);

        let trkn = spans.iter().find(|s| &s.kind == b"trkn").unwrap();
        let data = rinha::bmff::spans(&ilst, trkn.start + trkn.header, trkn.end).unwrap();
        assert_eq!(data.len(), 1);
        assert_eq!(&ilst[data[0].payload()], &[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 3, 0, 12, 0, 0]);

        let disk = spans.iter().find(|s| &s.kind == b"disk").unwrap();
        let ddata = rinha::bmff::spans(&ilst, disk.start + disk.header, disk.end).unwrap();
        assert_eq!(ddata.len(), 1);
        assert_eq!(&ilst[ddata[0].payload()], &[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 2]);

        let tmp = std::env::temp_dir().join("rinha_test_cover.png");
        std::fs::write(&tmp, &[0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2]).unwrap();
        let covr = cover_item(&tmp).unwrap();
        let covr_cached = cover_item(&tmp).unwrap();
        let _ = std::fs::remove_file(&tmp);
        assert_eq!(covr[19], 14);
        assert_eq!(covr, covr_cached);
    }
}
