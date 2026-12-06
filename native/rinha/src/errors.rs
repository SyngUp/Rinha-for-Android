use thiserror::Error;

#[derive(Error, Debug)]
pub enum RinhaError {
    #[error("ContentKey error: {0}")]
    ContentKeyError(String),

    #[error("Identity error: {0}")]
    IdentityError(String),

    #[error("Unwrap error: {0}")]
    UnwrapError(String),

    #[error("Crypto error: {0}")]
    CryptoError(String),

    #[error("fMP4 error: {0}")]
    Fmp4Error(String),

    #[error("IO error: {0}")]
    Io(#[from] std::io::Error),

    #[error("Hex decode error: {0}")]
    Hex(#[from] hex::FromHexError),

    #[error("Base64 decode error: {0}")]
    Base64(#[from] base64::DecodeError),

    #[error("JSON error: {0}")]
    Json(#[from] serde_json::Error),
}
