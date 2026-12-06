//! Standalone CLI for fMP4 SAMPLE-AES sample decryption.
//!
//! Usage:
//!     rinha-decrypt in.mp4 out.mp4 --content-key HEX [--prefetch-key HEX] [--fix-alac-end-tag=false]
//!
//! The output is a standard (progressive) MP4.

use std::path::PathBuf;
use clap::{ArgAction, Parser};
use sha2::{Digest, Sha256};
use rinha::{
    constants::DEFAULT_PREFETCH_KEY_HEX,
    defrag::{defragment, DefragOptions},
    fmp4::{decrypt_fmp4_inplace, parse_fmp4, track_keys},
};

#[derive(Parser, Debug)]
#[command(
    name = "rinha-decrypt",
    about = "Apple Music fMP4 (SAMPLE-AES / cbcs) sample decryptor",
    version
)]
struct Args {
    /// Input fMP4 file path
    input: PathBuf,

    /// Output standard (progressive) MP4 file path
    output: PathBuf,

    /// 32-hex-character content key
    #[arg(long, required = true)]
    content_key: String,

    /// 32-hex-character prefetch key
    #[arg(long, default_value = DEFAULT_PREFETCH_KEY_HEX)]
    prefetch_key: String,

    /// Repair the missing ALAC end tag of decrypted packets while converting
    /// (use `--fix-alac-end-tag=false` to keep the packets as decrypted)
    #[arg(long, value_name = "BOOL", action = ArgAction::Set, default_value_t = true)]
    fix_alac_end_tag: bool,
}

fn main() {
    let args = Args::parse();

    let mut content_key = [0u8; 16];
    if let Err(e) = hex::decode_to_slice(args.content_key.trim(), &mut content_key) {
        eprintln!("rinha-decrypt: error decoding --content-key: {}", e);
        std::process::exit(1);
    }

    let mut prefetch_key = [0u8; 16];
    if let Err(e) = hex::decode_to_slice(args.prefetch_key.trim(), &mut prefetch_key) {
        eprintln!("rinha-decrypt: error decoding --prefetch-key: {}", e);
        std::process::exit(1);
    }

    let mut data = match std::fs::read(&args.input) {
        Ok(d) => d,
        Err(e) => {
            eprintln!("rinha-decrypt: error reading {}: {}", args.input.display(), e);
            std::process::exit(1);
        }
    };

    let (entries, samples) = match parse_fmp4(&data) {
        Ok(res) => res,
        Err(e) => {
            eprintln!("rinha-decrypt: error parsing fMP4: {}", e);
            std::process::exit(1);
        }
    };

    for e in &entries {
        let typ_str = String::from_utf8_lossy(&e.typ);
        let fmt_str = e.format.map(|f| String::from_utf8_lossy(&f).to_string()).unwrap_or_else(|| "None".into());
        let schm_str = e.scheme.map(|s| String::from_utf8_lossy(&s).to_string()).unwrap_or_else(|| "None".into());
        let iv_str = e.constant_iv.map(hex::encode).unwrap_or_else(|| "None".into());
        println!("entry {} format={} scheme={} constant_iv={}", typ_str, fmt_str, schm_str, iv_str);
    }

    let total_sample_bytes: usize = samples.iter().map(|s| s.size).sum();
    println!("samples: {}, {} bytes", samples.len(), total_sample_bytes);

    let keys = track_keys(entries.len(), &content_key, Some(&prefetch_key));

    // Diagnostic counts
    for &sdi in &[1u32, 2u32] {
        let block_bytes: usize = samples
            .iter()
            .filter(|s| s.sample_description_index == sdi && s.size >= 16)
            .map(|s| (s.size / 16) * 16)
            .sum();
        if block_bytes > 0 {
            println!(
                "ECB-decrypted key{}: {} bytes ({} blocks)",
                sdi,
                block_bytes,
                block_bytes / 16
            );
        }
    }

    let stats = match decrypt_fmp4_inplace(&mut data, &keys) {
        Ok(s) => s,
        Err(e) => {
            eprintln!("rinha-decrypt: error during decryption: {}", e);
            std::process::exit(1);
        }
    };

    println!(
        "partial trailing blocks kept as plaintext: {} samples",
        stats.partial_blocks_count
    );

    let options = DefragOptions::default().with_alac_end_tag_repair(args.fix_alac_end_tag);
    let (mp4, defrag) = match defragment(&data, &options) {
        Ok(r) => r,
        Err(e) => {
            eprintln!("rinha-decrypt: error converting to MP4: {}", e);
            std::process::exit(1);
        }
    };
    if args.fix_alac_end_tag {
        println!("ALAC end tags repaired: {} packets", defrag.alac_end_tags_repaired);
    }

    if let Err(e) = std::fs::write(&args.output, &mp4) {
        eprintln!("rinha-decrypt: error writing {}: {}", args.output.display(), e);
        std::process::exit(1);
    }

    println!(
        "wrote {} ({} bytes) sha256={}",
        args.output.display(),
        mp4.len(),
        hex::encode(&Sha256::digest(&mp4)[..8])
    );
}
