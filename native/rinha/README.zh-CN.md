# rinha（Rust 核心子项目）

简体中文 | [English](README.md)

**[Rinha for Android](../../README.zh-CN.md)** 的纯 Rust 核心库与命令行子项目，移植自上游 Python 原版项目 **[SyngUp/Rinha](https://github.com/SyngUp/Rinha)**。

从曲目的 `contentKey` 与签发该密钥的设备身份推导出曲目使用的 AES-128-CBC 密钥与 IV，并提供高性能的 fragmented MP4（fMP4）音频流式解密与标准 MP4 重建能力。

- **纯 Rust 实现**：零外部动态链接库依赖，无需 Python 运行时，无需 `openssl` CLI 子进程，无网络调用。
- **自包含可执行程序**：压缩查找表（`tables.zlib`）通过 `include_bytes!` 编译内嵌。
- **高速内存 / 流式 fMP4 解密**：纯 Rust 执行 SAMPLE-AES / cbcs 解密与 MP4 盒子重写（`enca` -> `alac` / `free`），重建为标准非分片 MP4 并可选修补 ALAC 结束标记。
- **核心与 JNI 解耦**：本 crate 不含任何 Android/JNI 依赖；Android 侧 JNI 绑定独立维护在 `../rinha-jni/`。
- 采用 MIT 许可。

## 安装与构建

确保本地已安装 [Rust / Cargo](https://rustup.rs/)（1.75+）。

```bash
# 在仓库根目录运行测试
cargo test --manifest-path native/Cargo.toml -p rinha

# 构建 release 二进制 (native/target/release/rinha & rinha-decrypt)
cargo build --manifest-path native/Cargo.toml -p rinha --release

# 或直接全局安装到 Cargo bin
cargo install --path native/rinha
```

## 用法 (Rust CLI)

### 1. 预取密钥 / IV 打印
```bash
rinha prefetch
rinha prefetch --json
```

### 2. contentKey 密钥派生
```bash
rinha extract <contentKey> -a <android_id>
rinha extract <contentKey> -a <android_id> --json
# 快捷模式（首个参数非子命令时自动当作 extract）
rinha <contentKey> -a <android_id>
```

`<contentKey>` 支持文件路径、base64 或十六进制字符串、JSON 文件，以及用 `-` 表示标准输入。设备身份没有内置默认值：`-a` 描述签发该密钥的设备，缺失时命令以 `IdentityError` 失败。`--cert` 接收客户端证书并取出 20 字节载荷，`--cert-oid` 直接给该载荷，`--key1` 在已知中间密钥时跳过身份派生。

`rinha extract` 的典型输出：

```text
kind    : content
key     : <32 位十六进制>
iv      : <32 位十六进制>
variant : compact
verified: true
skd_uri : skd://itunes.apple.com/<商店 id>/<曲目>
sel     : 5
```

### 3. 解密 16 字节对齐的原始 AES-128-CBC 样本
```bash
rinha decrypt in.bin out.bin -k <contentKey> -a <android_id>
rinha decrypt in.bin out.bin --prefetch
```

### 4. Apple Music 分片 MP4 (fMP4 / SAMPLE-AES / cbcs) 音频解密
```bash
# 使用已提取的 32 位十六进制密钥：
rinha decrypt-mp4 in.mp4 out.mp4 -k <hex_content_key>

# 或直接传入 contentKey blob 与设备身份，一步完成密钥派生与解密：
rinha decrypt-mp4 in.mp4 out.mp4 -k <contentKey> -a <android_id>

# 或运行独立解密二进制：
rinha-decrypt in.mp4 out.mp4 --content-key <hex_content_key> [--prefetch-key <hex>]
```

输出是**标准（非分片）MP4**（`ftyp`、`moov`、`mdat`）：样本表由各分片重建，两个 `stsd` 条目合并为一个，并支持写入 iTunes `moov/udta/meta/ilst` 标签（库中使用 `DefragOptions::with_ilst`）。

转换过程中默认修补未压缩 ALAC 包缺失的 3 位结束标记（保持包长度不变），可用 `--fix-alac-end-tag=false` 关闭。

## Rust 核心库 API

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

## 目录结构

```text
native/rinha/src/
  lib.rs              库入口与公共符号重导出
  constants.rs        固定常量、OID 及查找表
  tables.rs           内嵌 tables.zlib 解压、加载与索引助手
  prf.rs              两阶段 ARX 设备身份 PRF
  unwrap.rs           身份校验、KEY1 派生、3 轮 AES-CBC 解包与 TLV 校验
  kernel.rs           分块优化的整数核：解包材料 -> AES 密钥与选择子
  contentkey.rs       contentKey 多格式解析与长度校验
  aes.rs              纯 Rust AES-128 块加解密与 CBC 链加解密
  fmp4.rs             内存原地 fMP4 SAMPLE-AES 解析、CBC 样本解密与盒子修复
  stream.rs           流式 fMP4 -> 标准 MP4 管线（供 Android FD 零临时文件导出使用）
  bmff.rs             精简 ISO BMFF 盒树与 tfhd / trun / trex 视图
  defrag.rs           解密后的 fMP4 转标准 MP4（重建样本表、ilst 支持）
  alac.rs             ALAC 结束标记修补（保持包长度）
  extract.rs          高层提取流程编排与 KeyResult
  main.rs             统一 CLI 二进制 (rinha)
  bin/decrypt.rs      专用 CLI 二进制 (rinha-decrypt)
```

## 文档与许可

- 详细架构与数据流见 [docs/ARCHITECTURE.zh-CN.md](docs/ARCHITECTURE.zh-CN.md)
- MIT 许可，见 [../../LICENSE](../../LICENSE)
