# rinha (Rust Core Subproject)

[简体中文](README.zh-CN.md) | English

Pure-Rust core library and CLI subproject of **[Rinha for Android](../../README.md)**, ported from the upstream Python implementation **[SyngUp/Rinha](https://github.com/SyngUp/Rinha)**.

Derives the AES-128-CBC key and IV of a track from its `contentKey` blob and the identity of the device the key was issued to, and provides high-performance fragmented MP4 (fMP4) sample decryption and progressive MP4 defragmentation.

- **Pure Rust Implementation**: Zero external dynamic library dependencies, no Python runtime needed, no `openssl` CLI subprocesses, no network access.
- **Self-Contained Static Binaries**: Lookup tables (`tables.zlib`) are embedded at compile time via `include_bytes!`.
- **High-Speed In-Memory & Streaming fMP4 Decryption**: Pure-Rust AES-128-CBC sample decryption and ISO BMFF box rewriting (`enca` -> `alac` / `free`), converted into a standard progressive MP4 with optional ALAC end-tag repair.
- **Unified CLI & Library**: Provides `rinha` (`extract`, `prefetch`, `decrypt`, `decrypt-mp4`), standalone `rinha-decrypt`, and a reusable Rust library crate (consumed by `../rinha-jni` for Android).
- **MIT Licensed**.

## Install & Build

Ensure [Rust / Cargo](https://rustup.rs/) (1.75+) is installed.

```bash
# Run tests from repository root
cargo test --manifest-path native/Cargo.toml -p rinha

# Build optimized release binaries (native/target/release/rinha & rinha-decrypt)
cargo build --manifest-path native/Cargo.toml -p rinha --release

# Or install directly to Cargo bin directory
cargo install --path native/rinha
```

## CLI Usage

### 1. Prefetch key / IV
```bash
rinha prefetch
rinha prefetch --json
```

### 2. Derive key & IV from contentKey
```bash
rinha extract <contentKey> -a <android_id>
rinha extract <contentKey> -a <android_id> --json
# Shortcut (defaults to extract when first arg is not a subcommand):
rinha <contentKey> -a <android_id>
```

`<contentKey>` accepts a file path, a base64 or hex string, a JSON file, or `-` for stdin. Device identity is never defaulted: `-a` describes the device the content key was issued to, and the command fails with `IdentityError` when it is missing. `--cert` reads the 20-byte extension payload from a client certificate; `--cert-oid` passes that payload directly; `--key1` skips the identity step when the intermediate key is already known.

Typical `rinha extract` output:

```text
kind    : content
key     : <32 hex characters>
iv      : <32 hex characters>
variant : compact
verified: true
skd_uri : skd://itunes.apple.com/<store id>/<track>
sel     : 5
```

### 3. Decrypt raw 16-byte aligned CBC sample
```bash
rinha decrypt in.bin out.bin -k <contentKey> -a <android_id>
rinha decrypt in.bin out.bin --prefetch
```

### 4. Apple Music fMP4 (SAMPLE-AES / cbcs) Audio Decryption
```bash
# With 32-hex derived content key:
rinha decrypt-mp4 in.mp4 out.mp4 -k <hex_content_key>

# Or extract key & decrypt fMP4 in a single end-to-end command:
rinha decrypt-mp4 in.mp4 out.mp4 -k <contentKey> -a <android_id>

# Or using the standalone decrypt binary:
rinha-decrypt in.mp4 out.mp4 --content-key <hex_content_key> [--prefetch-key <hex>]
```

The output is a **standard (progressive) MP4** (`ftyp`, `moov`, `mdat`): the sample table is rebuilt from the fragments, the prefetch/content `stsd` entries are merged, and an `ilst` container is prepared for iTunes metadata (`DefragOptions::with_ilst`).

During conversion, the missing 3-bit ALAC end tag on uncompressed packets is repaired (length-preserving; compressed packets are untouched). Disable with `--fix-alac-end-tag=false`.

## Rust Library API

```rust
use rinha::{extract, ExtractOptions, ContentKey};

let ck = ContentKey::parse(ck_str)?;
let opts = ExtractOptions {
    android_id: Some("..."),
    ..Default::default()
};
let res = extract(&ck, &opts)?;
println!("key: {}, iv: {}", res.key_hex(), res.iv_hex());
```

## Architecture & Source Layout

```text
native/rinha/src/
  lib.rs              Library root & public re-exports
  constants.rs        Cryptographic constants and lookup tables
  tables.rs           Decompression and indexing of packed tables.zlib
  prf.rs              Two-stage ARX device identity PRF
  unwrap.rs           Identity verification, KEY1 derivation, 3-pass AES unwrap
  kernel.rs           Chunked integer kernel (90 B unmasked -> AES key + selector)
  contentkey.rs       Container parser & length validator
  aes.rs              Pure Rust AES-128 block & CBC operations
  fmp4.rs             In-memory fMP4 SAMPLE-AES sample decryptor & box rewriter
  stream.rs           Streaming fMP4 -> progressive MP4 pipeline (used by Android FD export)
  bmff.rs             Minimal ISO BMFF box tree, tfhd / trun / trex views
  defrag.rs           Decrypted fMP4 -> standard MP4 (sample table rebuild, ilst support)
  alac.rs             ALAC end-tag repair (length-preserving)
  extract.rs          Extraction pipeline coordinator & KeyResult
  main.rs             Unified rinha CLI binary
  bin/decrypt.rs      Standalone rinha-decrypt CLI binary
```

Android JNI bindings live separately in `native/rinha-jni/` so `native/rinha` remains completely platform-agnostic.

## Errors

| Message | Cause | Fix |
| --- | --- | --- |
| `IdentityError: device identity required` | `-a` missing | pass `-a` |
| `IdentityError: android_id must be 8..80 bytes` | wrong length | 8 to 80 characters |
| `ContentKeyError` | bad magic or length | `00 05` prefix, 452 or 468 bytes |
| `UnwrapError` | structure check failed | identity mismatch or truncated input |
| warning, `verified: False` | 468-byte prefetch form not unwrappable with this identity | expected fallback to the prefetch constants |

## Documentation & License

- [docs/ARCHITECTURE.zh-CN.md](docs/ARCHITECTURE.zh-CN.md) — module map and data flow (Chinese)
- MIT License — see [../../LICENSE](../../LICENSE).
