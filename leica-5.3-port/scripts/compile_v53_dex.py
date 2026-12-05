#!/usr/bin/env python3
"""
Starlight Leica Camera v5.3 AOSP Java -> DEX Compiler.

Merges the shared Starlight engine sources from `leica-6.4-port/files/src/` with v5.3-specific
overrides and additions in `leica-5.3-port/files/src/` (e.g. 3-tier asset-backed FeatureParser,
StarlightAlgoLoader, StarlightV53Bridge) without duplicating the shared engine or modifying
`leica-6.4-port/`. Compiles with `javac --release 11` against `android.jar` and runs `d8`
with `--min-api 29 --release` to emit `classes.dex`.

Credits: Starlight.
"""

import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
DEFAULT_SHARED_SRC = REPO_ROOT / "leica-6.4-port" / "files" / "src"
DEFAULT_V53_SRC = REPO_ROOT / "leica-5.3-port" / "files" / "src"


def find_sdk_root() -> Path:
    for cand in (
        os.environ.get("ANDROID_SDK_ROOT"),
        os.environ.get("ANDROID_HOME"),
        "/opt/android-sdk",
        "/usr/local/lib/android/sdk",
        str(Path.home() / "Android" / "Sdk"),
    ):
        if cand and Path(cand).is_dir():
            return Path(cand)
    raise FileNotFoundError("Could not locate Android SDK (ANDROID_SDK_ROOT/ANDROID_HOME)")


def find_android_jar(explicit: str = "") -> Path:
    if explicit:
        p = Path(explicit)
        if not p.is_file():
            raise FileNotFoundError(f"android.jar not found: {p}")
        return p
    sdk = find_sdk_root()
    platforms = sdk / "platforms"
    jars = sorted(platforms.glob("android-*/android.jar"), reverse=True)
    if not jars:
        raise FileNotFoundError(f"No android.jar found under {platforms}")
    return jars[0]


def find_d8(explicit: str = "") -> Path:
    if explicit:
        p = Path(explicit)
        if not p.is_file():
            raise FileNotFoundError(f"d8 not found: {p}")
        return p
    found = shutil.which("d8")
    if found:
        return Path(found)
    sdk = find_sdk_root()
    bt = sdk / "build-tools"
    if bt.is_dir():
        for v in sorted(bt.iterdir(), reverse=True):
            cand = v / "d8"
            if cand.is_file() and os.access(cand, os.X_OK):
                return cand
    raise FileNotFoundError("Could not locate Android build-tools d8")


def collect_merged_sources(shared_src: Path, v53_src: Path):
    """Return sorted list of resolved .java files with v53_src overriding shared_src by relative path."""
    merged = {}
    if shared_src.is_dir():
        for p in sorted(shared_src.rglob("*.java")):
            rel = p.relative_to(shared_src).as_posix()
            merged[rel] = p
    if v53_src.is_dir():
        for p in sorted(v53_src.rglob("*.java")):
            rel = p.relative_to(v53_src).as_posix()
            merged[rel] = p
    return [merged[k] for k in sorted(merged.keys())]


def main():
    ap = argparse.ArgumentParser(description="Compile Starlight Leica v5.3 Java engine + shims to DEX")
    ap.add_argument("--shared-src", default=str(DEFAULT_SHARED_SRC), help="Shared engine Java src root")
    ap.add_argument("--v53-src", default=str(DEFAULT_V53_SRC), help="v5.3 override/addition Java src root")
    ap.add_argument("--android-jar", default="", help="Optional explicit android.jar path")
    ap.add_argument("--d8", default="", help="Optional explicit d8 binary path")
    ap.add_argument("--out-dir", required=True, help="Output directory where classes.dex will be written")
    ap.add_argument("--min-api", type=int, default=29, help="d8 --min-api level (default 29)")
    args = ap.parse_args()

    shared_src = Path(args.shared_src)
    v53_src = Path(args.v53_src)
    android_jar = find_android_jar(args.android_jar)
    d8_bin = find_d8(args.d8)
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    sources = collect_merged_sources(shared_src, v53_src)
    if not sources:
        print("ERROR: No Java sources found to compile!", file=sys.stderr)
        sys.exit(1)

    print(f"[compile_v53_dex] Resolved {len(sources)} merged Java source files (shared={shared_src}, v53={v53_src})")
    print(f"[compile_v53_dex] android.jar={android_jar} | d8={d8_bin}")

    with tempfile.TemporaryDirectory(prefix="starlight_v53_cls_") as tmp:
        cls_dir = Path(tmp) / "classes"
        cls_dir.mkdir(parents=True, exist_ok=True)

        subprocess.run(
            [
                "javac",
                "--release", "11",
                "-encoding", "UTF-8",
                "-cp", str(android_jar),
                "-d", str(cls_dir),
                *[str(p) for p in sources],
            ],
            check=True,
        )

        class_files = sorted(str(p) for p in cls_dir.rglob("*.class"))
        if not class_files:
            print("ERROR: javac emitted zero .class files!", file=sys.stderr)
            sys.exit(1)

        subprocess.run(
            [
                str(d8_bin),
                "--min-api", str(args.min_api),
                "--release",
                "--lib", str(android_jar),
                "--output", str(out_dir),
                *class_files,
            ],
            check=True,
        )

    out_dex = out_dir / "classes.dex"
    if not out_dex.is_file():
        print(f"ERROR: d8 did not emit {out_dex}", file=sys.stderr)
        sys.exit(1)

    size_kb = out_dex.stat().st_size / 1024.0
    print(f"[compile_v53_dex] SUCCESS: {out_dex} ({size_kb:.1f} KB, {len(sources)} Java sources)")


if __name__ == "__main__":
    main()
