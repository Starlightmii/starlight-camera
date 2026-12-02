#!/usr/bin/env python3
"""Extract Xiaomi/Qualcomm/Oplus vendor camera tags from dumpsys media.camera.

Reads dumpsys_media_camera.txt, emits:
  - vendor_tags.json: per-legacy-device vendor key catalog + request/result/session
    vendor key lists.
  - VENDOR_TAGS_SUMMARY.md: human-readable summary.
"""
import json, re, sys, os

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "dumpsys_media_camera.txt")
OUT_JSON = os.path.join(HERE, "vendor_tags.json")
OUT_MD = os.path.join(HERE, "VENDOR_TAGS_SUMMARY.md")

VENDOR_RE = re.compile(
    r"^\s+((?:xiaomi|com\.xiaomi|org\.codeaurora\.qcamera3|com\.qti|com\.oplus|com\.mediatek)\.[\w.]+)\s*\(([0-9a-fA-F]+)\):\s*(\S+)(?:\s*\[(\d+)\])?"
)
DEV_RE = re.compile(r"== Camera HAL device device@3\.5/legacy/(\d+) \(v3\.5\) static information: ==")
CHAR_START = "  API2 camera characteristics:"
KEYS_RE = re.compile(r"android\.request\.available(Request|Result|Session)Keys .*")
KEYITEM_RE = re.compile(r"^\s+([A-Za-z][\w.]*)\s*$")

def main():
    lines = open(SRC, encoding="utf-8", errors="replace").read().splitlines()
    devices = {}
    cur_dev = None
    in_char = False
    in_keys = None  # None | 'request'|'result'|'session'
    current_keys = None
    dev_keys = None

    for line in lines:
        m = DEV_RE.match(line)
        if m:
            cur_dev = int(m.group(1))
            dev_keys = devices.setdefault(cur_dev, {"keys": []})
            in_char = False
            in_keys = None
            continue
        if line.strip() == CHAR_START.strip():
            in_char = True
            continue
        if line.strip().startswith("== Camera HAL device") and "dumpState" in line:
            in_char = False
            in_keys = None
            continue
        if not in_char or cur_dev is None:
            continue

        km = KEYS_RE.match(line)
        if km:
            in_keys = km.group(1).lower()
            current_keys = dev_keys.setdefault(in_keys + "_keys", [])
            continue
        if in_keys:
            # collect key names in the array block until next key/header
            if KEYITEM_RE.match(line):
                k = line.strip()
                if k.startswith(("xiaomi", "com.xiaomi", "org.codeaurora",
                                 "com.qti", "com.oplus", "com.mediatek")):
                    current_keys.append(k)
                continue
            if line.strip() and not line.startswith(("  ", "\t", "[")):
                in_keys = None
            continue

        vm = VENDOR_RE.match(line)
        if vm:
            dev_keys["keys"].append({
                "key": vm.group(1),
                "tag": vm.group(2),
                "type": vm.group(3),
                "len": int(vm.group(4)) if vm.group(4) else None,
            })

    # dedupe per device
    for dev, data in devices.items():
        seen = set()
        uniq = []
        for item in data["keys"]:
            if item["key"] not in seen:
                seen.add(item["key"])
                uniq.append(item)
        data["keys"] = uniq

    global_keys = {}
    for dev, data in devices.items():
        for item in data["keys"]:
            global_keys.setdefault(item["key"], item)

    payload = {
        "device_count": len(devices),
        "global_unique_vendor_keys": len(global_keys),
        "devices": {str(d): data for d, data in sorted(devices.items())},
        "global_keys": list(global_keys.values()),
    }
    with open(OUT_JSON, "w", encoding="utf-8") as f:
        json.dump(payload, f, indent=2)

    # summary md
    lines_md = []
    lines_md.append("# Vendor Camera Tags — extracted from dumpsys media.camera\n")
    lines_md.append(f"Source: `dumpsys_media_camera.txt` (9 HAL devices, 6 public API1).")
    lines_md.append(f"Unique global vendor keys: **{len(global_keys)}**\n")
    by_ns = {}
    for k in global_keys:
        ns = k.split(".")[0]
        if ns == "org":
            ns = "org.codeaurora.qcamera3"
        elif ns == "com":
            ns = "com." + k.split(".")[1]
        by_ns.setdefault(ns, []).append(k)
    lines_md.append("## Unique vendor keys by namespace\n")
    for ns in sorted(by_ns):
        lines_md.append(f"### {ns} ({len(by_ns[ns])})\n")
        for k in sorted(by_ns[ns]):
            lines_md.append(f"- `{k}`")
        lines_md.append("")
    lines_md.append("")
    lines_md.append(
        "## Request / result / session key arrays\n"
        "The `android.request.availableRequestKeys` / `availableResultKeys` / "
        "`availableSessionKeys` arrays in this dump are **numeric-coded** "
        "(tag -> int, with a short `(name)` hint), so they do not expose vendor "
        "key namespaces as strings. Vendor namespaces are instead exposed as "
        "top-level characteristic keys, catalogued above and per device below.\n"
    )
    lines_md.append("## Per-device vendor key counts\n")
    for dev in sorted(devices):
        data = devices[dev]
        lines_md.append(f"- Device {dev}: {len(data['keys'])} unique vendor keys")
    lines_md.append("")
    open(OUT_MD, "w", encoding="utf-8").write("\n".join(lines_md))
    print(f"wrote {OUT_JSON} ({len(global_keys)} unique keys)")
    print(f"wrote {OUT_MD}")

if __name__ == "__main__":
    main()
