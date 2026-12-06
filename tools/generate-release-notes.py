#!/usr/bin/env python3
"""Generate rich GitHub Release notes for Rinha for Android.

Combines:
  1. The matching release section from CHANGELOG.md (with automatic grouped
     git-log fallback if the tag has not yet been recorded in CHANGELOG.md).
  2. Verified build, compatibility, signing certificate, and inline SHA-256
     verification tables derived from build metadata / APK artifact.
  3. Install/upgrade guidance and a GitHub Full Changelog comparison link.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import subprocess
import sys
from pathlib import Path
from typing import Dict, List, Optional, Tuple


DEFAULT_REPO = "SyngUp/Rinha-for-Android"
DEFAULT_RELEASE_CERT_HINT = "b9cf56a3"


def parse_properties(path: Path) -> Dict[str, str]:
    props: Dict[str, str] = {}
    if not path.is_file():
        return props
    for raw_line in path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            continue
        key, value = line.split("=", 1)
        props[key.strip()] = value.strip()
    return props


def normalize_version(tag: str) -> str:
    return tag[1:] if tag.startswith("v") else tag


def promote_headings(markdown: str) -> str:
    """Shift ATX headings (### -> ##, #### -> ###) outside fenced code blocks."""
    out: List[str] = []
    in_fence = False
    heading_re = re.compile(r"^(#{3,6})(\s+.*)$")
    for line in markdown.splitlines():
        if line.strip().startswith("```"):
            in_fence = not in_fence
            out.append(line)
            continue
        if not in_fence:
            match = heading_re.match(line)
            if match:
                out.append(f"{match.group(1)[1:]}{match.group(2)}")
                continue
        out.append(line)
    return "\n".join(out)


def extract_changelog_section(changelog_path: Path, tag: str) -> Optional[str]:
    if not changelog_path.is_file():
        return None
    ver = normalize_version(tag)
    candidates = {tag.lower(), ver.lower(), f"v{ver}".lower()}
    lines = changelog_path.read_text(encoding="utf-8").splitlines()

    heading_re = re.compile(r"^##\s+\[?([^\]\s]+)\]?(?:\s*-\s*.*)?\s*$")
    start_idx: Optional[int] = None
    end_idx = len(lines)

    for idx, line in enumerate(lines):
        match = heading_re.match(line.strip())
        if not match:
            continue
        heading_ver = match.group(1).strip().lower()
        if start_idx is None:
            if heading_ver in candidates:
                start_idx = idx + 1
        else:
            end_idx = idx
            break

    if start_idx is None:
        return None

    body = "\n".join(lines[start_idx:end_idx]).strip()
    return promote_headings(body) if body else None


def run_git(args: List[str], cwd: Path) -> Optional[str]:
    try:
        proc = subprocess.run(
            ["git", *args],
            cwd=str(cwd),
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            check=False,
        )
    except OSError:
        return None
    if proc.returncode != 0:
        return None
    return proc.stdout.strip()


def find_previous_tag(repo_root: Path, current_tag: str) -> Optional[str]:
    # Prefer tags reachable from current tag's parent commit if the tag exists.
    ref_exists = run_git(["rev-parse", "--verify", "--quiet", f"refs/tags/{current_tag}"], repo_root)
    if ref_exists:
        desc = run_git(["describe", "--tags", "--abbrev=0", f"{current_tag}^"], repo_root)
        if desc and desc != current_tag:
            return desc

    all_tags_raw = run_git(["tag", "--list", "v*", "--sort=-v:refname"], repo_root)
    if not all_tags_raw:
        return None
    tags = [t.strip() for t in all_tags_raw.splitlines() if t.strip()]
    if current_tag in tags:
        idx = tags.index(current_tag)
        if idx + 1 < len(tags):
            return tags[idx + 1]
        return None
    return tags[0] if tags else None


def build_git_log_fallback(repo_root: Path, current_tag: str, prev_tag: Optional[str]) -> str:
    ref_exists = run_git(["rev-parse", "--verify", "--quiet", f"refs/tags/{current_tag}"], repo_root)
    target_ref = current_tag if ref_exists else "HEAD"
    rev_range = f"{prev_tag}..{target_ref}" if prev_tag else target_ref
    raw_log = run_git(["log", "--no-merges", "--pretty=format:%h%x09%s", rev_range], repo_root)
    if not raw_log:
        return "### Changes\n- Maintenance release."

    groups: Dict[str, List[str]] = {
        "Added": [],
        "Changed": [],
        "Fixed": [],
        "Maintenance": [],
        "Other Changes": [],
    }
    cc_re = re.compile(r"^([a-zA-Z]+)(?:\(([^)]+)\))?(!)?:\s*(.+)$")

    for line in raw_log.splitlines():
        if "\t" not in line:
            continue
        short_sha, subject = line.split("\t", 1)
        subject = subject.strip()
        if not subject:
            continue
        match = cc_re.match(subject)
        if match:
            kind = match.group(1).lower()
            scope = match.group(2)
            desc = match.group(4).strip()
            formatted = f"**{scope}**: {desc} (`{short_sha}`)" if scope else f"{desc} (`{short_sha}`)"
            if kind == "feat":
                groups["Added"].append(formatted)
            elif kind == "fix":
                groups["Fixed"].append(formatted)
            elif kind in {"perf", "refactor", "style", "ui"}:
                groups["Changed"].append(formatted)
            elif kind in {"docs", "ci", "build", "chore", "test"}:
                groups["Maintenance"].append(formatted)
            else:
                groups["Other Changes"].append(formatted)
        else:
            groups["Other Changes"].append(f"{subject} (`{short_sha}`)")

    sections: List[str] = []
    for title in ("Added", "Changed", "Fixed", "Maintenance", "Other Changes"):
        items = groups[title]
        if not items:
            continue
        sections.append(f"### {title}\n" + "\n".join(f"- {item}" for item in items))
    if not sections:
        return "## What's Changed\n\n- Maintenance release."
    return "## What's Changed\n\n" + "\n\n".join(sections)


def compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def format_size(size_bytes: int) -> str:
    mb = size_bytes / (1024 * 1024)
    return f"{mb:.2f} MiB ({size_bytes:,} bytes)"


def min_sdk_to_android_version(min_sdk: str) -> str:
    mapping = {
        "26": "Android 8.0+",
        "27": "Android 8.1+",
        "28": "Android 9.0+",
        "29": "Android 10+",
        "30": "Android 11+",
        "31": "Android 12+",
        "33": "Android 13+",
        "34": "Android 14+",
        "35": "Android 15+",
    }
    label = mapping.get(min_sdk, f"Android API {min_sdk}+")
    return f"{label} (API {min_sdk}+)"


def generate_release_notes(args: argparse.Namespace) -> Tuple[str, bool]:
    repo_root = Path(__file__).resolve().parent.parent
    changelog_path = Path(args.changelog)
    if not changelog_path.is_absolute():
        changelog_path = repo_root / changelog_path

    module_props_path = Path(args.module_props)
    if not module_props_path.is_absolute():
        module_props_path = repo_root / module_props_path

    module_props = parse_properties(module_props_path)
    meta_props = parse_properties(Path(args.metadata)) if args.metadata else {}

    tag = args.tag.strip()
    tag_version = normalize_version(tag)

    module_id = meta_props.get("moduleId") or module_props.get("moduleId") or "dev.rinha.android"
    version_name = args.version_name or meta_props.get("versionName") or module_props.get("versionName") or tag_version
    version_code = args.version_code or meta_props.get("versionCode") or module_props.get("versionCode") or ""
    min_sdk = meta_props.get("minSdk") or module_props.get("minSdk") or "26"
    abi = meta_props.get("abi") or "arm64-v8a"

    if args.strict_version and tag_version != version_name:
        raise ValueError(
            f"Tag version mismatch: git tag '{tag}' expects versionName='{tag_version}', "
            f"but module metadata reports versionName='{version_name}'."
        )

    apk_path = Path(args.apk) if args.apk else None
    if apk_path and not apk_path.is_file():
        raise FileNotFoundError(f"APK file not found: {apk_path}")

    apk_name = args.apk_name
    if not apk_name:
        if apk_path:
            apk_name = apk_path.name
        else:
            apk_name = meta_props.get("apkFileName") or f"rinha-for-android-{tag}.apk"

    apk_size: Optional[int] = args.apk_size
    if apk_size is None:
        if apk_path:
            apk_size = apk_path.stat().st_size
        elif meta_props.get("apkSizeBytes", "").isdigit():
            apk_size = int(meta_props["apkSizeBytes"])

    apk_sha256 = (args.apk_sha256 or "").strip().lower()
    if not apk_sha256:
        if apk_path:
            apk_sha256 = compute_sha256(apk_path)
        else:
            apk_sha256 = meta_props.get("apkSha256", "").strip().lower()

    cert_sha256 = (args.cert_sha256 or meta_props.get("certSha256", "")).strip().lower()
    cert_dn = (meta_props.get("certDn", "")).strip()

    prev_tag = args.prev_tag if args.prev_tag is not None else find_previous_tag(repo_root, tag)
    if prev_tag == "":
        prev_tag = None

    changelog_body = extract_changelog_section(changelog_path, tag)
    used_changelog = changelog_body is not None
    if not changelog_body:
        changelog_body = build_git_log_fallback(repo_root, tag, prev_tag)

    version_display = f"`{version_name}` (`versionCode: {version_code}`)" if version_code else f"`{version_name}`"
    rows: List[Tuple[str, str]] = [
        ("Version / 版本", version_display),
        ("Package ID / 包名", f"`{module_id}`"),
        ("Architecture / 架构", f"`{abi}` (16KB page-aligned)"),
        ("Requirements / 环境要求", f"{min_sdk_to_android_version(min_sdk)} · LSPosed / Vector (API 82 & 102) · Apple Music"),
    ]
    if apk_size is not None:
        rows.append(("APK Asset / 安装包", f"`{apk_name}` — {format_size(apk_size)}"))
    else:
        rows.append(("APK Asset / 安装包", f"`{apk_name}`"))

    if cert_sha256:
        cert_suffix = " *(ephemeral dev key)*" if "CN=Rinha Dev" in cert_dn else ""
        rows.append(("Signing Cert (SHA-256) / 签名指纹", f"`{cert_sha256}`{cert_suffix}"))

    parts: List[str] = [changelog_body.strip(), "", "---", "", "## Build & Verification / 构建与校验", ""]
    parts.append("| Item | Value |")
    parts.append("| --- | --- |")
    for key, val in rows:
        parts.append(f"| {key} | {val} |")

    if apk_sha256:
        parts.extend([
            "",
            "### SHA-256 Checksum",
            "```text",
            f"{apk_sha256}  {apk_name}",
            "```",
        ])

    cert_prefix = cert_sha256[:8] if cert_sha256 else DEFAULT_RELEASE_CERT_HINT
    parts.extend([
        "",
        "### Installation & Upgrade / 安装与升级",
        f"- Download `{apk_name}` and verify integrity if desired (`sha256sum -c {apk_name}.sha256`).",
        f"- Official releases share the same signing certificate (`{cert_prefix}…`) and can be installed directly over previous official builds without uninstalling.",
        "- Enable **Rinha for Android** for **Apple Music** (`com.apple.android.music`) in **Vector** or **LSPosed**, then force-stop and relaunch Apple Music.",
        "- 官方正式版均使用同一发布证书签名，可直接覆盖安装升级；安装或更新后强行停止并重新打开 Apple Music 即可生效。",
    ])

    repo = args.repo or os.environ.get("GITHUB_REPOSITORY") or DEFAULT_REPO
    if prev_tag:
        compare_url = f"https://github.com/{repo}/compare/{prev_tag}...{tag}"
    else:
        compare_url = f"https://github.com/{repo}/commits/{tag}"

    parts.extend([
        "",
        f"**Full Changelog**: {compare_url}",
    ])

    return "\n".join(parts).strip() + "\n", used_changelog


def build_arg_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Generate GitHub Release notes for Rinha for Android.")
    parser.add_argument("--tag", required=True, help="Release Git tag (e.g. v2.1.0)")
    parser.add_argument("--repo", default="", help="GitHub repository owner/name (default: SyngUp/Rinha-for-Android)")
    parser.add_argument("--changelog", default="CHANGELOG.md", help="Path to CHANGELOG.md")
    parser.add_argument("--module-props", default="module/module.properties", help="Path to module.properties")
    parser.add_argument("--metadata", default="", help="Optional path to build-metadata.properties")
    parser.add_argument("--apk", default="", help="Optional path to built APK file")
    parser.add_argument("--apk-name", default="", help="Override APK asset filename displayed in notes")
    parser.add_argument("--apk-size", type=int, default=None, help="Override APK size in bytes")
    parser.add_argument("--apk-sha256", default="", help="Override APK SHA-256 hex digest")
    parser.add_argument("--cert-sha256", default="", help="Override signing certificate SHA-256 hex digest")
    parser.add_argument("--version-name", default="", help="Override versionName (useful for backfilling older tags)")
    parser.add_argument("--version-code", default="", help="Override versionCode (useful for backfilling older tags)")
    parser.add_argument("--prev-tag", default=None, help="Override previous tag (pass empty string for initial tag)")
    parser.add_argument(
        "--strict-version",
        action="store_true",
        help="Fail if the git tag version does not match module versionName",
    )
    parser.add_argument("--output", default="", help="Write generated Markdown to this file instead of stdout")
    return parser


def main() -> int:
    parser = build_arg_parser()
    args = parser.parse_args()
    try:
        notes, used_changelog = generate_release_notes(args)
    except Exception as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 1

    if not used_changelog:
        print(
            f"Warning: No matching entry for '{args.tag}' in {args.changelog}; generated notes from git log.",
            file=sys.stderr,
        )

    if args.output:
        out_path = Path(args.output)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(notes, encoding="utf-8", newline="\n")
        print(f"Wrote release notes to {out_path} ({len(notes.encode('utf-8'))} bytes)")
    else:
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stdout.write(notes)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
