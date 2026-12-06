//! Apple Music contentKey (persistentKey) container parser.
//!
//! Supports both standard content keys (452 B, header 00 05 01 c0) and
//! prefetch keys (468 B, header 00 05 01 d0), from raw bytes, base64, hex,
//! JSON wrappers, or file paths.

use std::path::Path;
use base64::Engine;
use base64::engine::general_purpose::STANDARD as B64_STANDARD;
use base64::engine::general_purpose::URL_SAFE as B64_URL_SAFE;
use crate::errors::RinhaError;

pub const MAGIC: [u8; 2] = [0x00, 0x05];
pub const HEADER_LEN: usize = 4;
pub const CONTENT_BODY_LEN: usize = 448;
pub const CONTENT_TOTAL_LEN: usize = HEADER_LEN + CONTENT_BODY_LEN; // 452
pub const PREFETCH_BODY_LEN: usize = 464;
pub const PREFETCH_TOTAL_LEN: usize = HEADER_LEN + PREFETCH_BODY_LEN; // 468

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ContentKey {
    raw: Vec<u8>,
}

impl ContentKey {
    pub fn new(raw: Vec<u8>) -> Result<Self, RinhaError> {
        if raw.len() != CONTENT_TOTAL_LEN && raw.len() != PREFETCH_TOTAL_LEN {
            return Err(RinhaError::ContentKeyError(format!(
                "contentKey must be {} (content) or {} (prefetch) bytes, got {}",
                CONTENT_TOTAL_LEN,
                PREFETCH_TOTAL_LEN,
                raw.len()
            )));
        }
        if &raw[..2] != MAGIC {
            return Err(RinhaError::ContentKeyError(format!(
                "unexpected contentKey magic {:02x}{:02x} (want 0005)",
                raw[0], raw[1]
            )));
        }
        let declared = u16::from_be_bytes([raw[2], raw[3]]) as usize;
        let expected = raw.len() - HEADER_LEN;
        if declared != expected {
            return Err(RinhaError::ContentKeyError(format!(
                "contentKey declares {}-byte body, actual length is {}",
                declared, expected
            )));
        }
        Ok(ContentKey { raw })
    }

    #[inline]
    pub fn raw(&self) -> &[u8] {
        &self.raw
    }

    #[inline]
    pub fn body(&self) -> &[u8] {
        &self.raw[HEADER_LEN..]
    }

    #[inline]
    pub fn variant(&self) -> &'static str {
        if self.raw.len() == PREFETCH_TOTAL_LEN {
            "extended"
        } else {
            "compact"
        }
    }

    #[inline]
    pub fn is_prefetch(&self) -> bool {
        self.raw.len() == PREFETCH_TOTAL_LEN
    }

    #[inline]
    pub fn kind(&self) -> &'static str {
        if self.is_prefetch() {
            "prefetch"
        } else {
            "content"
        }
    }

    pub fn from_bytes(data: &[u8]) -> Result<Self, RinhaError> {
        Self::new(data.to_vec())
    }

    pub fn from_text(text: &str) -> Result<Self, RinhaError> {
        let s = text.trim();
        if s.is_empty() {
            return Err(RinhaError::ContentKeyError("empty contentKey input".into()));
        }

        if s.starts_with('{') {
            let val: serde_json::Value = serde_json::from_str(s)
                .map_err(|e| RinhaError::ContentKeyError(format!("invalid JSON contentKey wrapper: {}", e)))?;
            if let Some(extracted) = extract_from_json(&val) {
                return Self::from_text(&extracted);
            }
            return Err(RinhaError::ContentKeyError(
                "JSON object does not contain a contentKey field".into(),
            ));
        }

        let compact: String = s.chars().filter(|c| !c.is_whitespace()).collect();

        if compact.len() == CONTENT_TOTAL_LEN * 2 || compact.len() == PREFETCH_TOTAL_LEN * 2 {
            if let Ok(raw) = hex::decode(&compact) {
                if raw.starts_with(&MAGIC) {
                    return Self::new(raw);
                }
            }
        }

        // Try standard base64 then url-safe base64
        if let Ok(raw) = B64_STANDARD.decode(&compact) {
            return Self::new(raw);
        }
        if let Ok(raw) = B64_URL_SAFE.decode(&compact) {
            return Self::new(raw);
        }

        Err(RinhaError::ContentKeyError(
            "contentKey is neither valid base64 nor hex".into(),
        ))
    }

    pub fn from_file(path: impl AsRef<Path>) -> Result<Self, RinhaError> {
        let data = std::fs::read(path)?;
        Self::parse_bytes_or_text(&data)
    }

    pub fn parse_bytes_or_text(data: &[u8]) -> Result<Self, RinhaError> {
        if (data.len() == CONTENT_TOTAL_LEN || data.len() == PREFETCH_TOTAL_LEN) && data.starts_with(&MAGIC) {
            return Self::new(data.to_vec());
        }
        if let Ok(text) = std::str::from_utf8(data) {
            return Self::from_text(text);
        }
        Err(RinhaError::ContentKeyError(format!(
            "unrecognized binary contentKey ({} bytes, head={})",
            data.len(),
            hex::encode(&data[..data.len().min(4)])
        )))
    }

    pub fn parse(source: &str) -> Result<Self, RinhaError> {
        if source == "-" {
            use std::io::Read;
            let mut buf = Vec::new();
            std::io::stdin().read_to_end(&mut buf)?;
            return Self::parse_bytes_or_text(&buf);
        }
        let p = Path::new(source);
        if source.len() < 512 && p.is_file() {
            return Self::from_file(p);
        }
        Self::from_text(source)
    }
}

fn extract_from_json(val: &serde_json::Value) -> Option<String> {
    if let serde_json::Value::Object(map) = val {
        for key in &["contentKey", "persistentKey", "key", "ckc", "payload"] {
            if let Some(serde_json::Value::String(s)) = map.get(*key) {
                if !s.trim().is_empty() {
                    return Some(s.clone());
                }
            }
        }
        for container in &["data", "result", "response"] {
            if let Some(sub) = map.get(*container) {
                if let Some(found) = extract_from_json(sub) {
                    return Some(found);
                }
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_content_key_validation() {
        let mut raw = vec![0u8; 452];
        raw[0] = 0x00;
        raw[1] = 0x05;
        raw[2] = 0x01;
        raw[3] = 0xc0; // 448 in big-endian
        let ck = ContentKey::new(raw.clone()).unwrap();
        assert_eq!(ck.variant(), "compact");
        assert_eq!(ck.kind(), "content");
        assert_eq!(ck.body().len(), 448);

        let hex_str = hex::encode(&raw);
        let ck_hex = ContentKey::from_text(&hex_str).unwrap();
        assert_eq!(ck, ck_hex);

        let b64_str = B64_STANDARD.encode(&raw);
        let ck_b64 = ContentKey::from_text(&b64_str).unwrap();
        assert_eq!(ck, ck_b64);
    }
}
