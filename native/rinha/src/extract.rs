//! Top-level AES-128-CBC Key and IV extraction API.

use std::path::Path;
use serde::Serialize;
use crate::constants::{PREFETCH_IV, PREFETCH_KEY, PREFETCH_KEY_URI};
use crate::contentkey::ContentKey;
use crate::errors::RinhaError;
use crate::kernel::derive_aes_key;
use crate::unwrap::{derive_key1, unwrap_content_key, DeviceIdentity};

const PREFETCH_URI_SUFFIX: &str = "/p000000000/s1/e1";

pub fn is_prefetch_uri(uri: Option<&str>) -> bool {
    match uri {
        Some(u) => u.trim_end_matches('/').to_ascii_lowercase().ends_with(PREFETCH_URI_SUFFIX),
        None => false,
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
pub struct KeyResult {
    #[serde(serialize_with = "serialize_hex")]
    pub key: [u8; 16],
    #[serde(serialize_with = "serialize_hex")]
    pub iv: [u8; 16],
    pub kind: String,
    pub variant: String,
    pub verified: bool,
    #[serde(skip_serializing_if = "String::is_empty")]
    pub skd_uri: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub sel: Option<usize>,
}

fn serialize_hex<S, const N: usize>(bytes: &[u8; N], serializer: S) -> Result<S::Ok, S::Error>
where
    S: serde::Serializer,
{
    serializer.serialize_str(&hex::encode(bytes))
}

impl KeyResult {
    pub fn key_hex(&self) -> String {
        hex::encode(self.key)
    }

    pub fn iv_hex(&self) -> String {
        hex::encode(self.iv)
    }
}

pub fn prefetch_key_iv() -> KeyResult {
    KeyResult {
        key: PREFETCH_KEY,
        iv: PREFETCH_IV,
        kind: "prefetch".into(),
        skd_uri: PREFETCH_KEY_URI.into(),
        sel: None,
        variant: "extended".into(),
        verified: true,
    }
}

#[derive(Default)]
pub struct ExtractOptions<'a> {
    pub android_id: Option<&'a str>,
    pub cert_part2: Option<&'a str>,
    pub cert_path: Option<&'a Path>,
    pub identity: Option<&'a DeviceIdentity>,
    pub key1: Option<&'a str>,
    pub strict: bool,
}

impl<'a> ExtractOptions<'a> {
    pub fn new() -> Self {
        Self {
            strict: true,
            ..Default::default()
        }
    }
}

pub fn extract_with_key1(
    ck: &ContentKey,
    key1: &[u8; 16],
    strict: bool,
) -> Result<KeyResult, RinhaError> {
    let uw = match unwrap_content_key(ck, key1, strict) {
        Ok(u) => u,
        Err(e) => {
            if ck.variant() == "extended" {
                return Ok(KeyResult {
                    key: PREFETCH_KEY,
                    iv: PREFETCH_IV,
                    kind: "prefetch".into(),
                    skd_uri: PREFETCH_KEY_URI.into(),
                    sel: None,
                    variant: ck.variant().into(),
                    verified: false,
                });
            }
            return Err(e);
        }
    };

    let uri = uw.skd_uri.clone();
    let kind = if is_prefetch_uri(Some(&uri)) {
        "prefetch"
    } else {
        "content"
    };

    let (aes_key, sel) = derive_aes_key(&uw.mat16, &uw.mat16_67, &uw.b1);

    Ok(KeyResult {
        key: aes_key,
        iv: uw.iv,
        kind: kind.into(),
        skd_uri: uri,
        sel: Some(sel),
        variant: ck.variant().into(),
        verified: true,
    })
}

pub fn extract(
    ck: &ContentKey,
    opts: &ExtractOptions,
) -> Result<KeyResult, RinhaError> {
    let k1: [u8; 16] = if let Some(key1_str) = opts.key1 {
        let vec = hex::decode(key1_str.trim())
            .map_err(|e| RinhaError::IdentityError(format!("key1 must be valid hex: {}", e)))?;
        vec.try_into().map_err(|v: Vec<u8>| {
            RinhaError::IdentityError(format!("KEY1 must be 16 bytes, got {}", v.len()))
        })?
    } else {
        let ident = match opts.identity {
            Some(id) => id.clone(),
            None => DeviceIdentity::load(
                opts.android_id,
                opts.cert_part2,
                opts.cert_path,
            )?,
        };
        derive_key1(&ident, None)?
    };

    extract_with_key1(ck, &k1, opts.strict)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::constants::{IV1, IV2A, IV2B};

    #[test]
    fn test_extract_synthetic() {
        use crate::aes;
        // Construct synthetic content key
        let mut plain = vec![0u8; 448 - 32];
        plain[0x20..0x23].copy_from_slice(b"\x05\x00\x17");
        plain[0x23..0x3A].copy_from_slice(&[b'B'; 23]);
        plain[0x3A..0x3D].copy_from_slice(b"\x06\x00\x10");
        plain[0x3D..0x4D].copy_from_slice(&[b'I'; 16]);
        plain[0x4D..0x50].copy_from_slice(b"\x11\x00\x33");
        plain[0x50..0x80].copy_from_slice(&[b'M'; 48]);
        plain[0x80..0x83].copy_from_slice(&[b'm'; 3]);

        let uri = b"skd://itunes.apple.com/12345/67890";
        let uri_len = uri.len() as u16;
        plain[0x90..0x92].copy_from_slice(&uri_len.to_be_bytes());
        plain[0x92..0x92 + uri.len()].copy_from_slice(uri);

        let key1 = [b'K'; 16];
        let key2 = [b'2'; 16];
        let key3 = [b'3'; 16];

        let stage1_mid = aes::cbc_encrypt(&key3, &IV2B, &plain).unwrap();
        let stage1_head = aes::cbc_encrypt(&key2, &IV2A, &key3).unwrap();
        let mut stage1 = Vec::new();
        stage1.extend_from_slice(&stage1_head);
        stage1.extend_from_slice(&stage1_mid);
        stage1.extend_from_slice(&key2);

        let body = aes::cbc_encrypt(&key1, &IV1, &stage1).unwrap();
        let mut ck_raw = Vec::new();
        ck_raw.extend_from_slice(&[0x00, 0x05]);
        ck_raw.extend_from_slice(&(body.len() as u16).to_be_bytes());
        ck_raw.extend_from_slice(&body);

        let ck = ContentKey::new(ck_raw).unwrap();
        let key1_hex = hex::encode(key1);
        let mut opts = ExtractOptions::new();
        opts.key1 = Some(&key1_hex);

        let res = extract(&ck, &opts).unwrap();
        assert_eq!(res.kind, "content");
        assert_eq!(res.key_hex(), "609d4539275f2ce2db1cdb0f3bc1d2e4");
        assert_eq!(res.iv_hex(), "49494949494949494949494949494949");
        assert_eq!(res.skd_uri, "skd://itunes.apple.com/12345/67890");
        assert!(res.verified);
    }
}
