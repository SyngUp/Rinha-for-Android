//! Main CLI executable for Rinha.

use std::collections::HashSet;
use std::io::{Read, Write};
use std::path::PathBuf;
use clap::{ArgAction, Args, Parser, Subcommand};
use rinha::{
    aes::cbc_decrypt,
    constants::DEFAULT_PREFETCH_KEY_HEX,
    contentkey::ContentKey,
    decrypt_fmp4_to_mp4_file,
    errors::RinhaError,
    extract, prefetch_key_iv, DefragOptions, ExtractOptions,
};

#[derive(Parser, Debug)]
#[command(
    name = "rinha",
    about = "Extract standard AES-128-CBC key and IV directly from an Apple Music contentKey and device identity.",
    version
)]
struct Cli {
    #[command(subcommand)]
    command: Commands,
}

#[derive(Subcommand, Debug)]
enum Commands {
    /// Extract AES-128 key and IV from a contentKey
    Extract(ExtractArgs),

    /// Print the default AES-128 key and IV for prefetchKey segments
    Prefetch(PrefetchArgs),

    /// Decrypt a 16-byte aligned sample using standard AES-128-CBC
    Decrypt(DecryptArgs),

    /// Decrypt an Apple Music fMP4 (SAMPLE-AES / cbcs) audio file
    #[command(name = "decrypt-mp4", alias = "fmp4")]
    DecryptMp4(DecryptMp4Args),
}

#[derive(Args, Debug)]
struct IdentityArgs {
    /// Android ID string of the source device (8..80 bytes)
    #[arg(short = 'a', long)]
    android_id: Option<String>,

    /// FairPlay leaf certificate path (DER)
    #[arg(long)]
    cert: Option<PathBuf>,

    /// 20-byte hex FairPlay certificate OID payload (overrides --cert)
    #[arg(long)]
    cert_oid: Option<String>,

    /// 16-byte hex KEY1 (bypasses android-id / cert derivation)
    #[arg(long)]
    key1: Option<String>,

    /// Skip TLV structure validation on unwrapped payload
    #[arg(long)]
    no_strict: bool,
}

#[derive(Args, Debug)]
struct ExtractArgs {
    /// contentKey file path, base64/hex string, JSON file, or '-' for stdin
    content_key: String,

    #[command(flatten)]
    identity: IdentityArgs,

    /// Output result as JSON
    #[arg(long)]
    json: bool,
}

#[derive(Args, Debug)]
struct PrefetchArgs {
    /// Output result as JSON
    #[arg(long)]
    json: bool,
}

#[derive(Args, Debug)]
struct DecryptArgs {
    /// Ciphertext file path, or '-' for stdin
    input: String,

    /// Output file path, or '-' for stdout
    output: String,

    /// contentKey path/base64/hex (omit when using --prefetch)
    #[arg(short = 'k', long)]
    content_key: Option<String>,

    /// Use the default prefetchKey AES-128 key and IV
    #[arg(long)]
    prefetch: bool,

    #[command(flatten)]
    identity: IdentityArgs,
}

#[derive(Args, Debug)]
struct DecryptMp4Args {
    /// Input fMP4 file path
    input: PathBuf,

    /// Output standard (progressive) MP4 file path
    output: PathBuf,

    /// 32-hex content key, OR contentKey container to extract key from
    #[arg(short = 'k', long)]
    content_key: Option<String>,

    /// 32-hex prefetch key (default: 32b8ade1769e26b1ffb8986352793fc6)
    #[arg(long, default_value = DEFAULT_PREFETCH_KEY_HEX)]
    prefetch_key: String,

    /// Repair the missing ALAC end tag of decrypted packets while converting
    /// (use `--fix-alac-end-tag=false` to keep the packets as decrypted)
    #[arg(long, value_name = "BOOL", action = ArgAction::Set, default_value_t = true)]
    fix_alac_end_tag: bool,

    #[command(flatten)]
    identity: IdentityArgs,

    /// Output result as JSON
    #[arg(long)]
    json: bool,
}

fn make_extract_opts<'a>(id: &'a IdentityArgs) -> ExtractOptions<'a> {
    ExtractOptions {
        android_id: id.android_id.as_deref(),
        cert_part2: id.cert_oid.as_deref(),
        cert_path: id.cert.as_deref(),
        identity: None,
        key1: id.key1.as_deref(),
        strict: !id.no_strict,
    }
}

fn run_extract(args: ExtractArgs) -> Result<(), RinhaError> {
    let ck = ContentKey::parse(&args.content_key)?;
    let opts = make_extract_opts(&args.identity);
    let res = extract(&ck, &opts)?;

    if args.json {
        let json_str = serde_json::to_string_pretty(&res)?;
        println!("{}", json_str);
    } else {
        println!("kind    : {}", res.kind);
        println!("key     : {}", res.key_hex());
        println!("iv      : {}", res.iv_hex());
        println!("variant : {}", res.variant);
        println!("verified: {}", res.verified);
        if !res.skd_uri.is_empty() {
            println!("skd_uri : {}", res.skd_uri);
        }
        if let Some(sel) = res.sel {
            println!("sel     : {}", sel);
        }
        if !res.verified {
            eprintln!(
                "warning : payload could not be unwrapped with this identity; \
                 returning the prefetch placeholder constants instead"
            );
        }
    }
    Ok(())
}

fn run_prefetch(args: PrefetchArgs) -> Result<(), RinhaError> {
    let res = prefetch_key_iv();
    if args.json {
        let json_str = serde_json::to_string_pretty(&res)?;
        println!("{}", json_str);
    } else {
        println!("kind    : {}", res.kind);
        println!("key     : {}", res.key_hex());
        println!("iv      : {}", res.iv_hex());
        if !res.skd_uri.is_empty() {
            println!("skd_uri : {}", res.skd_uri);
        }
    }
    Ok(())
}

fn run_decrypt(args: DecryptArgs) -> Result<(), RinhaError> {
    let res = if args.prefetch {
        prefetch_key_iv()
    } else {
        let ck_str = args
            .content_key
            .as_ref()
            .ok_or_else(|| RinhaError::CryptoError("decrypt requires -k/--content-key or --prefetch".into()))?;
        let ck = ContentKey::parse(ck_str)?;
        let opts = make_extract_opts(&args.identity);
        extract(&ck, &opts)?
    };

    let ct = if args.input == "-" {
        let mut buf = Vec::new();
        std::io::stdin().read_to_end(&mut buf)?;
        buf
    } else {
        std::fs::read(&args.input)?
    };

    if ct.len() % 16 != 0 {
        return Err(RinhaError::CryptoError(format!(
            "ciphertext length must be a multiple of 16 bytes, got {}",
            ct.len()
        )));
    }

    let pt = cbc_decrypt(&res.key, &res.iv, &ct)?;

    if args.output == "-" {
        std::io::stdout().write_all(&pt)?;
    } else {
        std::fs::write(&args.output, &pt)?;
        eprintln!(
            "decrypted {} bytes -> {} (key={} iv={})",
            pt.len(),
            args.output,
            res.key_hex(),
            res.iv_hex()
        );
    }
    Ok(())
}

fn run_decrypt_mp4(args: DecryptMp4Args) -> Result<(), RinhaError> {
    let content_key_bytes = if let Some(ck_input) = &args.content_key {
        let s = ck_input.trim();
        if s.len() == 32 && s.chars().all(|c| c.is_ascii_hexdigit()) {
            let mut k = [0u8; 16];
            hex::decode_to_slice(s, &mut k)?;
            k
        } else {
            // Treat as contentKey and extract
            let ck = ContentKey::parse(s)?;
            let opts = make_extract_opts(&args.identity);
            let res = extract(&ck, &opts)?;
            if !res.verified {
                eprintln!("warning: contentKey unwrapping could not be verified with identity");
            }
            res.key
        }
    } else {
        return Err(RinhaError::CryptoError(
            "--content-key is required to decrypt fMP4 audio".into(),
        ));
    };

    let prefetch_key_bytes = if !args.prefetch_key.trim().is_empty() {
        let mut pk = [0u8; 16];
        hex::decode_to_slice(args.prefetch_key.trim(), &mut pk)?;
        Some(pk)
    } else {
        None
    };

    let options = DefragOptions::default().with_alac_end_tag_repair(args.fix_alac_end_tag);
    let stats = decrypt_fmp4_to_mp4_file(
        &args.input,
        &args.output,
        &content_key_bytes,
        prefetch_key_bytes.as_ref(),
        &options,
    )?;

    if args.json {
        let json_str = serde_json::to_string_pretty(&stats)?;
        println!("{}", json_str);
    } else {
        println!("entries: {}", stats.decrypt.entries_count);
        println!(
            "samples: {}, {} bytes",
            stats.decrypt.samples_count, stats.decrypt.total_sample_bytes
        );
        println!(
            "partial trailing blocks kept as plaintext: {} samples",
            stats.decrypt.partial_blocks_count
        );
        if args.fix_alac_end_tag {
            println!("ALAC end tags repaired: {} packets", stats.alac_end_tags_repaired);
        }
        println!(
            "wrote {} ({} bytes) sha256={}",
            args.output.display(),
            stats.output_size,
            stats.output_sha256_prefix
        );
    }

    Ok(())
}

fn main() {
    let subcommands: HashSet<&'static str> = [
        "extract",
        "prefetch",
        "decrypt",
        "decrypt-mp4",
        "fmp4",
        "help",
        "--help",
        "-h",
        "--version",
        "-V",
    ]
    .into_iter()
    .collect();

    let mut raw_args: Vec<String> = std::env::args().collect();
    if raw_args.len() > 1 && !raw_args[1].starts_with('-') && !subcommands.contains(raw_args[1].as_str()) {
        raw_args.insert(1, "extract".to_string());
    }

    let cli = Cli::parse_from(raw_args);

    let res = match cli.command {
        Commands::Extract(args) => run_extract(args),
        Commands::Prefetch(args) => run_prefetch(args),
        Commands::Decrypt(args) => run_decrypt(args),
        Commands::DecryptMp4(args) => run_decrypt_mp4(args),
    };

    if let Err(err) = res {
        eprintln!("rinha: error: {}", err);
        std::process::exit(1);
    }
}
