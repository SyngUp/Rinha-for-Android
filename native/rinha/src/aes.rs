//! AES-128 block and CBC encryption/decryption.

use aes::Aes128;
use cipher::{BlockDecrypt, BlockEncrypt, KeyInit};
use cipher::generic_array::GenericArray;
use crate::errors::RinhaError;

pub fn encrypt_block(key: &[u8], block: &[u8]) -> Result<[u8; 16], RinhaError> {
    if key.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "AES key must be 16 bytes, got {}",
            key.len()
        )));
    }
    if block.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "AES block must be 16 bytes, got {}",
            block.len()
        )));
    }
    let cipher = Aes128::new(GenericArray::from_slice(key));
    let mut out = [0u8; 16];
    out.copy_from_slice(block);
    let mut block_arr = GenericArray::from_mut_slice(&mut out);
    cipher.encrypt_block(&mut block_arr);
    Ok(out)
}

pub fn decrypt_block(key: &[u8], block: &[u8]) -> Result<[u8; 16], RinhaError> {
    if key.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "AES key must be 16 bytes, got {}",
            key.len()
        )));
    }
    if block.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "AES block must be 16 bytes, got {}",
            block.len()
        )));
    }
    let cipher = Aes128::new(GenericArray::from_slice(key));
    let mut out = [0u8; 16];
    out.copy_from_slice(block);
    let mut block_arr = GenericArray::from_mut_slice(&mut out);
    cipher.decrypt_block(&mut block_arr);
    Ok(out)
}

pub fn cbc_encrypt(key: &[u8], iv: &[u8], data: &[u8]) -> Result<Vec<u8>, RinhaError> {
    if iv.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "CBC IV must be 16 bytes, got {}",
            iv.len()
        )));
    }
    if data.len() % 16 != 0 {
        return Err(RinhaError::CryptoError(format!(
            "CBC input length must be a multiple of 16, got {}",
            data.len()
        )));
    }
    if key.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "AES key must be 16 bytes, got {}",
            key.len()
        )));
    }

    let cipher = Aes128::new(GenericArray::from_slice(key));
    let mut out = vec![0u8; data.len()];
    let mut prev = [0u8; 16];
    prev.copy_from_slice(iv);

    for off in (0..data.len()).step_by(16) {
        let mut blk = [0u8; 16];
        for j in 0..16 {
            blk[j] = data[off + j] ^ prev[j];
        }
        let mut arr = GenericArray::from_mut_slice(&mut blk);
        cipher.encrypt_block(&mut arr);
        out[off..off + 16].copy_from_slice(&blk);
        prev.copy_from_slice(&blk);
    }

    Ok(out)
}

pub fn cbc_decrypt(key: &[u8], iv: &[u8], data: &[u8]) -> Result<Vec<u8>, RinhaError> {
    if iv.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "CBC IV must be 16 bytes, got {}",
            iv.len()
        )));
    }
    if data.len() % 16 != 0 {
        return Err(RinhaError::CryptoError(format!(
            "CBC input length must be a multiple of 16, got {}",
            data.len()
        )));
    }
    if key.len() != 16 {
        return Err(RinhaError::CryptoError(format!(
            "AES key must be 16 bytes, got {}",
            key.len()
        )));
    }

    let cipher = Aes128::new(GenericArray::from_slice(key));
    let mut out = vec![0u8; data.len()];
    let mut prev = [0u8; 16];
    prev.copy_from_slice(iv);

    for off in (0..data.len()).step_by(16) {
        let ct = &data[off..off + 16];
        let mut blk = [0u8; 16];
        blk.copy_from_slice(ct);
        let mut arr = GenericArray::from_mut_slice(&mut blk);
        cipher.decrypt_block(&mut arr);
        for j in 0..16 {
            out[off + j] = blk[j] ^ prev[j];
        }
        prev.copy_from_slice(ct);
    }

    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_aes_cbc_roundtrip() {
        let key = b"0123456789abcdef";
        let iv = b"fedcba9876543210";
        let plaintext = b"Hello, World!!!!1234567890123456";
        let ct = cbc_encrypt(key, iv, plaintext).unwrap();
        let pt = cbc_decrypt(key, iv, &ct).unwrap();
        assert_eq!(&pt[..], &plaintext[..]);
    }
}
