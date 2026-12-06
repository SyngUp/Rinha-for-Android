//! Device identity, KEY1 derivation, and 3-pass AES-128-CBC contentKey unwrapping.

use std::path::Path;
use sha1::{Digest, Sha1};
use crate::aes;
use crate::constants::{
    C_MAT, DEFAULT_CERT_OID_PART2, FAIRPLAY_CERT_OID_DER, IV1, IV2A, IV2B, K1, K16, K64, KEY1_SALT,
    SEC16,
};
use crate::contentkey::ContentKey;
use crate::errors::RinhaError;
use crate::prf;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DeviceIdentity {
    pub android_id: Vec<u8>,
    pub cert_part2: [u8; 20],
}

impl DeviceIdentity {
    pub fn new(android_id: Vec<u8>, cert_part2: [u8; 20]) -> Result<Self, RinhaError> {
        if android_id.len() < 8 || android_id.len() > 80 {
            return Err(RinhaError::IdentityError(format!(
                "android_id must be 8..80 bytes, got {}",
                android_id.len()
            )));
        }
        Ok(Self {
            android_id,
            cert_part2,
        })
    }

    pub fn load(
        android_id: Option<&str>,
        cert_part2: Option<&str>,
        cert_path: Option<&Path>,
    ) -> Result<Self, RinhaError> {
        let dev_str = android_id.ok_or_else(|| {
            RinhaError::IdentityError("device identity required: pass android_id (8..80 bytes)".into())
        })?;

        let dev = dev_str.as_bytes().to_vec();
        if dev.len() < 8 || dev.len() > 80 {
            return Err(RinhaError::IdentityError(format!(
                "android_id must be 8..80 bytes, got {}",
                dev.len()
            )));
        }

        let cert_oid = if let Some(oid_str) = cert_part2 {
            let oid_vec = hex::decode(oid_str.trim())
                .map_err(|e| RinhaError::IdentityError(format!("cert_part2 must be valid hex: {}", e)))?;
            oid_vec.try_into().map_err(|v: Vec<u8>| {
                RinhaError::IdentityError(format!("cert_part2 must be 20 bytes, got {}", v.len()))
            })?
        } else if let Some(path) = cert_path {
            let data = std::fs::read(path)?;
            extract_cert_oid(&data)?
        } else {
            DEFAULT_CERT_OID_PART2
        };

        Ok(Self {
            android_id: dev,
            cert_part2: cert_oid,
        })
    }
}

pub fn extract_cert_oid(source: &[u8]) -> Result<[u8; 20], RinhaError> {
    let idx = source
        .windows(FAIRPLAY_CERT_OID_DER.len())
        .rposition(|w| w == FAIRPLAY_CERT_OID_DER)
        .ok_or_else(|| {
            RinhaError::IdentityError("FairPlay cert OID 1.2.840.113635.100.6.13.1.3 not found".into())
        })?;

    let mut p = idx + FAIRPLAY_CERT_OID_DER.len();
    if p + 2 <= source.len() && source[p] == 0x01 && source[p + 1] == 0x01 {
        p += 3; // skip X.509 Extension.critical BOOLEAN
    }
    if p + 2 > source.len() || source[p] != 0x04 {
        return Err(RinhaError::IdentityError(
            "expected OCTET STRING (0x04) after FairPlay cert OID".into(),
        ));
    }

    let ext_len = source[p + 1] as usize;
    if p + 2 + ext_len > source.len() {
        return Err(RinhaError::IdentityError(
            "FairPlay cert extension length exceeds buffer".into(),
        ));
    }
    let value = &source[p + 2..p + 2 + ext_len];
    if value.len() < 21 {
        return Err(RinhaError::IdentityError(format!(
            "FairPlay cert extension payload too short: {}",
            value.len()
        )));
    }

    let mut out = [0u8; 20];
    out.copy_from_slice(&value[1..21]);
    Ok(out)
}

pub fn derive_key1(identity: &DeviceIdentity, tail1: Option<&[u8; 18]>) -> Result<[u8; 16], RinhaError> {
    let t1 = match tail1 {
        Some(t) => *t,
        None => prf::derive_tail1(&identity.android_id)?,
    };

    let mut hasher1 = Sha1::new();
    hasher1.update(&t1);
    hasher1.update(&identity.cert_part2);
    let sha1_1 = hasher1.finalize();

    let mut hasher2 = Sha1::new();
    hasher2.update(&SEC16);
    hasher2.update(&KEY1_SALT);
    hasher2.update(&sha1_1);
    let sha1_2 = hasher2.finalize();

    let mut key1 = [0u8; 16];
    key1.copy_from_slice(&sha1_2[..16]);
    Ok(key1)
}

#[derive(Clone, Debug)]
pub struct UnwrappedContentKey {
    pub key1: [u8; 16],
    pub key2: [u8; 16],
    pub key3: [u8; 16],
    pub plain: Vec<u8>,
    pub iv: [u8; 16],
    pub skd_uri: String,
    pub mat16: [u8; 16],
    pub mat16_67: [u8; 51],
    pub b1: [u8; 23],
}

fn unmask(chunk: &[u8], mask: &[u8]) -> Vec<u8> {
    chunk
        .iter()
        .zip(mask.iter())
        .map(|(&a, &b)| (a ^ 0x01) ^ b)
        .collect()
}

fn parse_skd_uri(plain: &[u8]) -> String {
    let needle = b"skd://";
    let pos = match plain.windows(needle.len()).position(|w| w == needle) {
        Some(p) => p,
        None => return String::new(),
    };

    if pos >= 2 {
        let length = u16::from_be_bytes([plain[pos - 2], plain[pos - 1]]) as usize;
        if (6..=128).contains(&length) && pos + length <= plain.len() {
            let cand = &plain[pos..pos + length];
            if cand.iter().all(|&b| (0x20..0x7F).contains(&b)) {
                if let Ok(s) = std::str::from_utf8(cand) {
                    return s.to_string();
                }
            }
        }
    }

    let mut end = pos;
    while end < plain.len().min(pos + 128) && (0x20..0x7F).contains(&plain[end]) {
        end += 1;
    }
    String::from_utf8_lossy(&plain[pos..end]).to_string()
}

pub fn unwrap_content_key(
    ck: &ContentKey,
    key1: &[u8; 16],
    strict: bool,
) -> Result<UnwrappedContentKey, RinhaError> {
    let body = ck.body();
    let stage1 = aes::cbc_decrypt(key1, &IV1, body)?;

    let mut key2 = [0u8; 16];
    key2.copy_from_slice(&stage1[stage1.len() - 16..]);

    let key3_vec = aes::cbc_decrypt(&key2, &IV2A, &stage1[..16])?;
    let mut key3 = [0u8; 16];
    key3.copy_from_slice(&key3_vec);

    let plain = aes::cbc_decrypt(&key3, &IV2B, &stage1[16..stage1.len() - 16])?;

    if strict {
        let valid_tlv = plain.len() >= 0x83
            && &plain[0x20..0x23] == b"\x05\x00\x17"
            && &plain[0x3A..0x3D] == b"\x06\x00\x10"
            && &plain[0x4D..0x50] == b"\x11\x00\x33";
        if !valid_tlv {
            return Err(RinhaError::UnwrapError(
                "unwrapped contentKey failed TLV structure check — check that android_id and cert match this contentKey".into(),
            ));
        }
    }

    let mut iv = [0u8; 16];
    if plain.len() >= 0x4D {
        iv.copy_from_slice(&plain[0x3D..0x4D]);
    }

    let skd_uri = parse_skd_uri(&plain);

    let mut mat16 = [0u8; 16];
    for i in 0..16 {
        mat16[i] = key3[i] ^ C_MAT[i];
    }

    let mut mat16_67 = [0u8; 51];
    if plain.len() >= 0x83 {
        let m48 = unmask(&plain[0x50..0x80], &K16);
        let m3 = unmask(&plain[0x80..0x83], &K64);
        mat16_67[..48].copy_from_slice(&m48);
        mat16_67[48..51].copy_from_slice(&m3);
    }

    let mut b1 = [0u8; 23];
    if plain.len() >= 0x3A {
        let b1_vec = unmask(&plain[0x23..0x3A], &K1);
        b1.copy_from_slice(&b1_vec);
    }

    Ok(UnwrappedContentKey {
        key1: *key1,
        key2,
        key3,
        plain,
        iv,
        skd_uri,
        mat16,
        mat16_67,
        b1,
    })
}
