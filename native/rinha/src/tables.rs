//! Decompressed lookup tables for the AES key derivation kernel.

use std::sync::OnceLock;
use crate::errors::RinhaError;

pub const EXTRA_PAGES: [u64; 12] = [
    0x7FFFBDA93000,
    0x7FFFBDAC1000,
    0x7FFFBDAC9000,
    0x7FFFBDAEE000,
    0x7FFFBDAFC000,
    0x7FFFBDB01000,
    0x7FFFBDB0C000,
    0x7FFFBDB0D000,
    0x7FFFBDB0E000,
    0x7FFFBDB29000,
    0x7FFFBDB3D000,
    0x7FFFBDB4D000,
];

pub struct Tables {
    pub ro: Box<[u8; 65536]>,
    pub ro2: Box<[u8; 131072]>,
    pub ta_init: Box<[u8; 4488]>,
    pub ta_l08: Box<[[u8; 4488]; 8]>,
    pub ta_mid: Box<[[u8; 4488]; 8]>,
    pub tb_mid: Box<[[u8; 53948]; 8]>,
    pub ta_fin: Box<[[u8; 4488]; 8]>,
    pub tb_fin: Box<[[u8; 53948]; 8]>,
    pub ep: Box<[[u8; 4096]; 12]>,
}

static TABLES: OnceLock<Tables> = OnceLock::new();

const EMBEDDED_TABLES_ZLIB: &[u8] = include_bytes!("tables.zlib");

impl Tables {
    pub fn get() -> &'static Tables {
        TABLES.get_or_init(|| {
            Self::load_from_slice(EMBEDDED_TABLES_ZLIB).expect("embedded tables.zlib must be valid")
        })
    }

    pub fn load_from_slice(zlib_data: &[u8]) -> Result<Self, RinhaError> {
        let raw = miniz_oxide::inflate::decompress_to_vec_zlib(zlib_data)
            .map_err(|e| RinhaError::ContentKeyError(format!("zlib decompression failed: {:?}", e)))?;

        if raw.len() < 44 || &raw[..8] != b"RNHTBL01" {
            return Err(RinhaError::ContentKeyError("invalid Rinha tables header".into()));
        }

        let mut lens = [0usize; 9];
        for i in 0..9 {
            let off = 8 + i * 4;
            lens[i] = u32::from_le_bytes(raw[off..off + 4].try_into().unwrap()) as usize;
        }

        let mut pos = 8 + 36;
        let mut parts = Vec::with_capacity(9);
        for &ln in &lens {
            if pos + ln > raw.len() {
                return Err(RinhaError::ContentKeyError("truncated tables data".into()));
            }
            parts.push(&raw[pos..pos + ln]);
            pos += ln;
        }

        let ro: Box<[u8; 65536]> = parts[0].to_vec().into_boxed_slice().try_into().map_err(|_| {
            RinhaError::ContentKeyError("invalid ro length".into())
        })?;

        let ro2: Box<[u8; 131072]> = parts[1].to_vec().into_boxed_slice().try_into().map_err(|_| {
            RinhaError::ContentKeyError("invalid ro2 length".into())
        })?;

        let ta_init: Box<[u8; 4488]> = parts[2].to_vec().into_boxed_slice().try_into().map_err(|_| {
            RinhaError::ContentKeyError("invalid ta_init length".into())
        })?;

        let mut ta_l08 = Box::new([[0u8; 4488]; 8]);
        for i in 0..8 {
            ta_l08[i].copy_from_slice(&parts[3][i * 4488..(i + 1) * 4488]);
        }

        let mut ta_mid = Box::new([[0u8; 4488]; 8]);
        for i in 0..8 {
            ta_mid[i].copy_from_slice(&parts[4][i * 4488..(i + 1) * 4488]);
        }

        let mut tb_mid = Box::new([[0u8; 53948]; 8]);
        for i in 0..8 {
            tb_mid[i].copy_from_slice(&parts[5][i * 53948..(i + 1) * 53948]);
        }

        let mut ta_fin = Box::new([[0u8; 4488]; 8]);
        for i in 0..8 {
            ta_fin[i].copy_from_slice(&parts[6][i * 4488..(i + 1) * 4488]);
        }

        let mut tb_fin = Box::new([[0u8; 53948]; 8]);
        for i in 0..8 {
            tb_fin[i].copy_from_slice(&parts[7][i * 53948..(i + 1) * 53948]);
        }

        let mut ep = Box::new([[0u8; 4096]; 12]);
        for i in 0..12 {
            ep[i].copy_from_slice(&parts[8][i * 4096..(i + 1) * 4096]);
        }

        Ok(Tables {
            ro,
            ro2,
            ta_init,
            ta_l08,
            ta_mid,
            tb_mid,
            ta_fin,
            tb_fin,
            ep,
        })
    }
}

#[inline(always)]
pub fn get_ep_page<'a>(pg: u64, ep: &'a [[u8; 4096]; 12]) -> &'a [u8; 4096] {
    match pg {
        0x7FFFBDA93000 => &ep[0],
        0x7FFFBDAC1000 => &ep[1],
        0x7FFFBDAC9000 => &ep[2],
        0x7FFFBDAEE000 => &ep[3],
        0x7FFFBDAFC000 => &ep[4],
        0x7FFFBDB01000 => &ep[5],
        0x7FFFBDB0C000 => &ep[6],
        0x7FFFBDB0D000 => &ep[7],
        0x7FFFBDB0E000 => &ep[8],
        0x7FFFBDB29000 => &ep[9],
        0x7FFFBDB3D000 => &ep[10],
        0x7FFFBDB4D000 => &ep[11],
        _ => panic!("unknown ep page: 0x{:x}", pg),
    }
}

#[inline(always)]
pub fn rd1(ta: &[u8], ro: &[u8], ro2: &[u8], ep: &[[u8; 4096]; 12], ea: u64, sz: u64) -> u64 {
    let sz_usize = sz as usize;
    let slice = if (0x7FFFBF55F000..0x7FFFBF560188).contains(&ea) {
        let o = (ea - 0x7FFFBF55F000) as usize;
        &ta[o..o + sz_usize]
    } else if (0x7FFFBDFF0000..0x7FFFBE000000).contains(&ea) {
        let o = (ea - 0x7FFFBDFF0000) as usize;
        &ro[o..o + sz_usize]
    } else if (0x7FFFBE110000..0x7FFFBE130000).contains(&ea) {
        let o = (ea - 0x7FFFBE110000) as usize;
        &ro2[o..o + sz_usize]
    } else {
        let pg = ea & !0xFFF;
        let o = (ea - pg) as usize;
        let page = get_ep_page(pg, ep);
        &page[o..o + sz_usize]
    };
    match sz {
        1 => slice[0] as u64,
        4 => u32::from_le_bytes(slice.try_into().unwrap()) as u64,
        8 => u64::from_le_bytes(slice.try_into().unwrap()),
        _ => unreachable!(),
    }
}

#[inline(always)]
pub fn rd(ta: &[u8], tb: &[u8], ro: &[u8], ro2: &[u8], ep: &[[u8; 4096]; 12], ea: u64, sz: u64) -> u64 {
    let sz_usize = sz as usize;
    let slice = if (0x7FFFBF55F000..0x7FFFBF560188).contains(&ea) {
        let o = (ea - 0x7FFFBF55F000) as usize;
        &ta[o..o + sz_usize]
    } else if (0x7FFFBF5A5000..0x7FFFBF5B22BC).contains(&ea) {
        let o = (ea - 0x7FFFBF5A5000) as usize;
        &tb[o..o + sz_usize]
    } else if (0x7FFFBDFF0000..0x7FFFBE000000).contains(&ea) {
        let o = (ea - 0x7FFFBDFF0000) as usize;
        &ro[o..o + sz_usize]
    } else if (0x7FFFBE110000..0x7FFFBE130000).contains(&ea) {
        let o = (ea - 0x7FFFBE110000) as usize;
        &ro2[o..o + sz_usize]
    } else {
        let pg = ea & !0xFFF;
        let o = (ea - pg) as usize;
        let page = get_ep_page(pg, ep);
        &page[o..o + sz_usize]
    };
    match sz {
        1 => slice[0] as u64,
        4 => u32::from_le_bytes(slice.try_into().unwrap()) as u64,
        8 => u64::from_le_bytes(slice.try_into().unwrap()),
        _ => unreachable!(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_tables_load() {
        let tables = Tables::get();
        assert_eq!(tables.ro.len(), 65536);
        assert_eq!(tables.ro2.len(), 131072);
        assert_eq!(tables.ta_init.len(), 4488);
    }
}
