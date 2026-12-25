#!/usr/bin/env python3
"""Single source of truth for TeleVip Next module and patched APK filenames."""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
from datetime import datetime, timezone
from pathlib import Path

DEFAULT_GRADLE_PATH = Path("app/build.gradle")
DEFAULT_CLIENT = "Telegram"


def sanitize_token(raw: str) -> str:
    s = (raw or "").strip()
    if not s:
        return ""
    s = re.sub(r"\s+", "-", s)
    s = re.sub(r"[^A-Za-z0-9._-]+", "-", s)
    s = re.sub(r"-{2,}", "-", s)
    return s.strip("-")


def normalize_v_tag(raw: str) -> str:
    s = (raw or "").strip()
    if not s:
        return ""
    s = re.sub(r"\s*\([^)]*\)\s*$", "", s).strip()
    if not s:
        return ""
    first = s.split()[0]
    first = first.lstrip("vV").strip()
    tok = sanitize_token(first)
    return f"v{tok}" if tok else ""


def read_module_version(gradle_path: Path = DEFAULT_GRADLE_PATH) -> tuple[str, str]:
    text = Path(gradle_path).read_text(encoding="utf-8")
    vc = re.search(r"\bversionCode\s+(\d+)", text)
    vn = re.search(r'\bversionName\s+["\']([^"\']+)["\']', text)
    if not vc or not vn:
        raise RuntimeError(f"Failed to parse versionCode/versionName from {gradle_path}")
    return vc.group(1), vn.group(1)


def _run_git(*args: str) -> str:
    try:
        res = subprocess.run(
            ["git", *args],
            capture_output=True,
            text=True,
            check=False,
        )
        return res.stdout.strip() if res.returncode == 0 else ""
    except Exception:
        return ""


def resolve_module_version_token(
    version_name: str,
    ref_type: str = "",
    ref_name: str = "",
    commit_sha: str = "",
    commit_date: str = "",
    is_exact_clean_tag: bool = False,
) -> str:
    base = normalize_v_tag(version_name) or "v0.0.0"
    rt = (ref_type or "").strip().lower()
    rn = (ref_name or "").strip()
    if rt == "tag" and rn.lower().startswith("v"):
        return normalize_v_tag(rn) or base
    if is_exact_clean_tag:
        return base

    date_tok = re.sub(r"[^0-9]", "", (commit_date or "").strip())[:8]
    if len(date_tok) != 8:
        date_tok = datetime.now(timezone.utc).strftime("%Y%m%d")
    sha7 = re.sub(r"[^A-Za-z0-9]", "", (commit_sha or "").strip())[:7].lower()
    if sha7:
        return f"{base}-dev-{sha7}"
    return f"{base}-dev-{date_tok}"


def resolve_module_version_from_env(gradle_path: Path = DEFAULT_GRADLE_PATH) -> str:
    _, version_name = read_module_version(gradle_path)
    ref_type = os.environ.get("GITHUB_REF_TYPE", "").strip()
    ref_name = os.environ.get("GITHUB_REF_NAME", "").strip()
    env_sha = os.environ.get("GITHUB_SHA", "").strip()
    in_actions = os.environ.get("GITHUB_ACTIONS", "").lower() == "true"

    is_exact_clean_tag = False
    if not in_actions and not ref_type:
        exact_tag = _run_git("describe", "--tags", "--exact-match", "--match", "v*", "HEAD")
        dirty = bool(_run_git("status", "--porcelain"))
        is_exact_clean_tag = (exact_tag == f"v{version_name}") and not dirty

    commit_sha = env_sha or _run_git("rev-parse", "--short=7", "HEAD")
    commit_date = _run_git("show", "-s", "--format=%cd", "--date=format:%Y%m%d", "HEAD")
    if not commit_date:
        commit_date = datetime.now(timezone.utc).strftime("%Y%m%d")

    return resolve_module_version_token(
        version_name=version_name,
        ref_type=ref_type,
        ref_name=ref_name,
        commit_sha=commit_sha,
        commit_date=commit_date,
        is_exact_clean_tag=is_exact_clean_tag,
    )


def _unescape_badging_value(raw: str) -> str:
    return raw.replace(r"\'", "'").replace(r"\\", "\\")


def parse_aapt2_badging(output: str) -> tuple[str, str]:
    text = output or ""
    ver_match = re.search(r"(?m)^package:[^\n]*\bversionName='([^']*)'", text)
    client_ver = normalize_v_tag(ver_match.group(1)) if ver_match else ""

    label_patterns = [
        r"(?m)^application-label:'((?:[^'\\]|\\.)*)'",
        r"(?m)^application-label-en:'((?:[^'\\]|\\.)*)'",
        r"(?m)^application-label-en-US:'((?:[^'\\]|\\.)*)'",
        r"(?m)^launchable-activity:[^\n]*\blabel='((?:[^'\\]|\\.)*)'",
    ]
    client_name = ""
    for pat in label_patterns:
        m = re.search(pat, text)
        if m:
            candidate = sanitize_token(_unescape_badging_value(m.group(1)))
            if candidate:
                client_name = candidate
                break

    return client_name or DEFAULT_CLIENT, client_ver


def _version_sort_key(path: Path) -> tuple[int, ...]:
    nums = [int(p) for p in re.findall(r"\d+", path.parent.name)]
    return tuple(nums) if nums else (0,)


def find_aapt2(explicit_path: str = "") -> str | None:
    if explicit_path:
        p = Path(explicit_path)
        if p.is_file():
            return str(p)

    sdk_dirs: list[Path] = []
    for env_key in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        val = os.environ.get(env_key, "").strip()
        if val:
            sdk_dirs.append(Path(val))
    local_props = Path("local.properties")
    if local_props.is_file():
        for line in local_props.read_text(encoding="utf-8", errors="ignore").splitlines():
            s = line.strip()
            if s.startswith("sdk.dir="):
                raw_dir = s.split("=", 1)[1].strip().replace(r"\:", ":").replace(r"\\", "\\")
                if raw_dir:
                    sdk_dirs.append(Path(raw_dir))
    sdk_dirs.append(Path.home() / "Android" / "Sdk")

    candidates: list[Path] = []
    for sdk in sdk_dirs:
        bt = sdk / "build-tools"
        if bt.is_dir():
            for child in bt.iterdir():
                exe = child / "aapt2"
                if exe.is_file():
                    candidates.append(exe)
    if candidates:
        candidates.sort(key=_version_sort_key, reverse=True)
        return str(candidates[0])

    return shutil.which("aapt2")


def extract_apk_metadata(apk_path: Path, aapt2_path: str = "") -> tuple[str, str]:
    aapt2 = find_aapt2(aapt2_path)
    if not aapt2 or not Path(apk_path).is_file():
        return DEFAULT_CLIENT, ""
    try:
        res = subprocess.run(
            [aapt2, "dump", "badging", str(apk_path)],
            capture_output=True,
            text=True,
            check=False,
        )
        if res.returncode != 0:
            return DEFAULT_CLIENT, ""
        return parse_aapt2_badging(res.stdout)
    except Exception:
        return DEFAULT_CLIENT, ""


def format_module_apk_name(module_ver: str, is_debug_signed: bool = False) -> str:
    ver = sanitize_token(module_ver) or "v0.0.0"
    suffix = "-debug" if is_debug_signed else ""
    return f"TeleVip-Next-{ver}{suffix}.apk"


def format_patched_apk_name(
    client_name: str,
    client_ver: str,
    module_ver: str,
    abi_tag: str,
    is_debug_signed: bool = False,
    client_override: str = "",
) -> str:
    client = sanitize_token(client_override) or sanitize_token(client_name) or DEFAULT_CLIENT
    cver = normalize_v_tag(client_ver)
    left = f"{client}-{cver}" if cver else client
    tver = sanitize_token(module_ver) or "v0.0.0"
    abi = sanitize_token(abi_tag)
    abi_part = f"-{abi}" if (abi and abi.lower() != "universal") else ""
    suffix = "-debug" if is_debug_signed else ""
    return f"{left}+TeleVip-Next-{tver}{abi_part}{suffix}.apk"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Resolve unified TeleVip Next APK filenames.")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_ver = sub.add_parser("module-ver")
    p_ver.add_argument("--gradle", default=str(DEFAULT_GRADLE_PATH))

    p_mod = sub.add_parser("module-name")
    p_mod.add_argument("--gradle", default=str(DEFAULT_GRADLE_PATH))
    p_mod.add_argument("--debug", action="store_true")

    p_pat = sub.add_parser("patched-name")
    p_pat.add_argument("--apk", required=True)
    p_pat.add_argument("--abi", required=True)
    p_pat.add_argument("--client", default="")
    p_pat.add_argument("--aapt2", default="")
    p_pat.add_argument("--gradle", default=str(DEFAULT_GRADLE_PATH))
    p_pat.add_argument("--debug", action="store_true")

    args = parser.parse_args(argv)
    if args.cmd == "module-ver":
        print(resolve_module_version_from_env(Path(args.gradle)))
    elif args.cmd == "module-name":
        ver = resolve_module_version_from_env(Path(args.gradle))
        print(format_module_apk_name(ver, is_debug_signed=args.debug))
    elif args.cmd == "patched-name":
        ver = resolve_module_version_from_env(Path(args.gradle))
        client_name, client_ver = extract_apk_metadata(Path(args.apk), args.aapt2)
        print(
            format_patched_apk_name(
                client_name=client_name,
                client_ver=client_ver,
                module_ver=ver,
                abi_tag=args.abi,
                is_debug_signed=args.debug,
                client_override=args.client,
            )
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
