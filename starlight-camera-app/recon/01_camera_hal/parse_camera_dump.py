#!/usr/bin/env python3
"""Parse `dumpsys media.camera` static metadata into JSON.

Read-only: reads a saved dump, writes JSON next to it.
"""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path

SECTION_RE = re.compile(
    r"^==\s*Camera HAL device device@3\.5/legacy/(\d+).*static information:\s*==\s*$"
)
META_RE = re.compile(
    r"^\s{6}([A-Za-z0-9_.]+) \(([0-9a-fA-F]+)\): ([A-Za-z0-9_]+)\[(\d+)\]\s*$"
)
TOKEN_RE = re.compile(r"\([^)]*\)|\S+")


def parse_tokens(line: str) -> list[str]:
    text = line.strip()
    if text.startswith("["):
        text = text[1:]
    if text.endswith("]"):
        text = text[:-1]
    return TOKEN_RE.findall(text)


def to_number(token: str):
    if re.fullmatch(r"-?\d+", token):
        return int(token)
    if re.fullmatch(r"-?\d+\.\d+", token):
        return float(token)
    return token


def ints(tokens: list) -> list[int]:
    out: list[int] = []
    for token in tokens:
        text = str(token)
        if re.fullmatch(r"-?\d+", text):
            out.append(int(text))
    return out


def floats(tokens: list) -> list[float]:
    out: list[float] = []
    for token in tokens:
        text = str(token)
        if re.fullmatch(r"-?\d+(?:\.\d+)?", text):
            out.append(float(text))
    return out


def groups(values: list, size: int) -> list[list]:
    if size <= 0 or len(values) % size:
        return []
    return [values[i : i + size] for i in range(0, len(values), size)]


def stream_configs(values: list) -> list[dict]:
    out: list[dict] = []
    for row in groups(values, 4):
        fmt, width, height, direction = row
        out.append(
            {
                "format": fmt,
                "width": width,
                "height": height,
                "direction": direction,
                "megapixels": round((width * height) / 1_000_000, 2),
            }
        )
    return out


def ascii_bytes(values: list[int]) -> str:
    raw = bytes(v & 0xFF for v in values)
    return raw.rstrip(b"\x00").decode("ascii", errors="replace")


def parse_sections(text: str) -> list[dict]:
    lines = text.splitlines()
    starts: list[tuple[int, int]] = []
    for index, line in enumerate(lines):
        match = SECTION_RE.match(line)
        if match:
            starts.append((index, int(match.group(1))))

    sections: list[dict] = []
    for pos, (start, device_id) in enumerate(starts):
        end = starts[pos + 1][0] if pos + 1 < len(starts) else len(lines)
        chunk = lines[start:end]
        section: dict = {
            "id": device_id,
            "resource_cost": None,
            "api1": {},
            "metadata": {},
        }
        index = 0
        while index < len(chunk):
            line = chunk[index]
            cost = re.match(r"^\s+Resource cost:\s*(\d+)", line)
            if cost:
                section["resource_cost"] = int(cost.group(1))
                index += 1
                continue
            api1 = re.match(r"^\s{4}(Has a flash unit|Facing|Orientation):\s*(.+)$", line)
            if api1:
                key = {
                    "Has a flash unit": "has_flash",
                    "Facing": "facing",
                    "Orientation": "orientation",
                }[api1.group(1)]
                value = api1.group(2).strip()
                if key == "has_flash":
                    value = value.lower() == "true"
                elif key == "orientation":
                    value = int(value)
                section["api1"][key] = value
                index += 1
                continue

            meta = META_RE.match(line)
            if not meta:
                index += 1
                continue

            name, tag, kind, count = meta.groups()
            index += 1
            rows: list[list[str]] = []
            while index < len(chunk):
                candidate = chunk[index]
                if META_RE.match(candidate) or SECTION_RE.match(candidate):
                    break
                if candidate.startswith("      ") and candidate.strip():
                    tokens = parse_tokens(candidate)
                    if tokens:
                        rows.append(tokens)
                    index += 1
                    continue
                if rows:
                    break
                index += 1

            flat = [token for row in rows for token in row]
            section["metadata"][name] = {
                "tag": tag,
                "type": kind,
                "count": int(count),
                "rows": rows,
                "values": [to_number(token) for token in flat],
            }
        sections.append(section)
    return sections


def get_values(meta: dict, name: str) -> list:
    return meta.get(name, {}).get("values", [])


def get_rows(meta: dict, name: str) -> list[list[str]]:
    return meta.get(name, {}).get("rows", [])


def get_strings(meta: dict, name: str) -> list[str]:
    return [str(value) for value in get_values(meta, name)]


def get_ints(meta: dict, name: str) -> list[int]:
    return ints(get_strings(meta, name))


def get_floats(meta: dict, name: str) -> list[float]:
    return floats(get_strings(meta, name))


def parse_public_mapping(text: str) -> dict[str, str]:
    mapping: dict[str, str] = {}
    for match in re.finditer(r'Device (\d+) maps to "(\d+)"', text):
        mapping[match.group(1)] = match.group(2)
    return mapping


def hardware_level(meta: dict) -> str | None:
    values = get_ints(meta, "android.info.supportedHardwareLevel")
    if not values:
        return None
    labels = {
        0: "LIMITED",
        1: "FULL",
        2: "LEGACY",
        3: "LEVEL_3",
        4: "EXTERNAL",
    }
    return labels.get(values[0], str(values[0]))


def sensor_name(meta: dict) -> dict | None:
    for name, entry in meta.items():
        if not name.startswith("xiaomi.sensorname."):
            continue
        raw = ints(entry["values"])
        return {
            "role": name.rsplit(".", 1)[-1],
            "value": ascii_bytes(raw),
        }
    return None


def qcfa(meta: dict) -> dict:
    out: dict = {}
    for name in (
        "org.codeaurora.qcamera3.quadra_cfa.is_qcfa_sensor",
        "org.codeaurora.qcamera3.quadra_cfa.qcfa_dimension",
        "org.codeaurora.qcamera3.quadra_cfa.activeArraySize",
        "org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations",
    ):
        values = get_values(meta, name)
        if not values:
            continue
        key = name.rsplit(".", 1)[-1]
        if key == "availableStreamConfigurations":
            out[key] = stream_configs(ints(get_strings(meta, name)))
        else:
            out[key] = values
    return out


def vendor_tags(meta: dict) -> dict:
    prefixes = (
        "xiaomi.",
        "com.xiaomi.",
        "org.codeaurora.qcamera3.",
        "com.qti.",
        "com.oplus.",
        "com.mediatek.",
    )
    out: dict = {}
    for name, entry in meta.items():
        if not name.startswith(prefixes):
            continue
        values = entry["values"]
        if entry["type"] == "byte" and values and all(
            isinstance(value, int) and 0 <= value <= 126 for value in values
        ):
            decoded = ascii_bytes(ints([str(value) for value in values]))
            if decoded and all(32 <= ord(char) < 127 for char in decoded):
                out[name] = {"type": "ascii", "value": decoded, "raw": values}
                continue
        out[name] = {"type": entry["type"], "value": values}
    return out


def max_stream(streams: list[dict], direction: str | None = None) -> dict | None:
    candidates = [
        stream
        for stream in streams
        if direction is None or stream.get("direction") == direction
    ]
    if not candidates:
        return None
    return max(candidates, key=lambda stream: stream["width"] * stream["height"])


def build_profile(section: dict) -> dict:
    meta = section["metadata"]
    standard_streams = stream_configs(
        get_values(meta, "android.scaler.availableStreamConfigurations")
    )
    xiaomi_streams = stream_configs(
        ints(get_strings(meta, "xiaomi.scaler.availableStreamConfigurations"))
    )
    xiaomi_limit_streams = stream_configs(
        ints(get_strings(meta, "xiaomi.scaler.availableLimitStreamConfigurations"))
    )
    xiaomi_sr_streams = stream_configs(
        ints(
            get_strings(
                meta, "xiaomi.scaler.availableSuperResolutionStreamConfigurations"
            )
        )
    )
    high_speed = []
    for row in groups(
        ints(get_strings(meta, "android.control.availableHighSpeedVideoConfigurations")),
        5,
    ):
        width, height, fps_min, fps_max, batch = row
        high_speed.append(
            {
                "width": width,
                "height": height,
                "fps_min": fps_min,
                "fps_max": fps_max,
                "batch_size_max": batch,
            }
        )

    fps_ranges = []
    for row in groups(
        ints(get_strings(meta, "android.control.aeAvailableTargetFpsRanges")), 2
    ):
        fps_ranges.append({"min": row[0], "max": row[1]})

    active_array = get_ints(meta, "android.sensor.info.activeArraySize")
    pixel_array = get_ints(meta, "android.sensor.info.pixelArraySize")
    physical_size = get_floats(meta, "android.sensor.info.physicalSize")

    return {
        "id": section["id"],
        "resource_cost": section["resource_cost"],
        "api1": section["api1"],
        "facing": get_strings(meta, "android.lens.facing")[:1]
        or section["api1"].get("facing"),
        "hardware_level": hardware_level(meta),
        "sensor_name": sensor_name(meta),
        "active_array": active_array[:4],
        "pixel_array": pixel_array[:2],
        "physical_size_mm": physical_size[:2],
        "apertures": get_floats(meta, "android.lens.info.availableApertures"),
        "focal_lengths_mm": get_floats(meta, "android.lens.info.availableFocalLengths"),
        "ois_modes": get_ints(meta, "android.lens.info.availableOpticalStabilization"),
        "focus_distance_calibration": get_strings(
            meta, "android.lens.info.focusDistanceCalibration"
        )[:1],
        "minimum_focus_distance": get_floats(
            meta, "android.lens.info.minimumFocusDistance"
        )[:1],
        "sensitivity_range": get_ints(meta, "android.sensor.info.sensitivityRange"),
        "exposure_time_range_ns": get_ints(
            meta, "android.sensor.info.exposureTimeRange"
        ),
        "max_frame_duration_ns": get_ints(
            meta, "android.sensor.info.maxFrameDuration"
        )[:1],
        "ae_fps_ranges": fps_ranges,
        "high_speed_configs": high_speed,
        "max_digital_zoom": (
            get_floats(meta, "android.scaler.availableMaxDigitalZoom")[:1] or [None]
        )[0],
        "capabilities": get_strings(meta, "android.request.availableCapabilities"),
        "standard_stream_count": len(standard_streams),
        "standard_max_stream": max_stream(standard_streams, "OUTPUT"),
        "xiaomi_stream_count": len(xiaomi_streams),
        "xiaomi_max_stream": max_stream(xiaomi_streams),
        "xiaomi_limit_max_stream": max_stream(xiaomi_limit_streams),
        "xiaomi_sr_max_stream": max_stream(xiaomi_sr_streams),
        "xiaomi_streams": xiaomi_streams,
        "xiaomi_limit_streams": xiaomi_limit_streams,
        "xiaomi_sr_streams": xiaomi_sr_streams,
        "qcfa": qcfa(meta),
        "physical_ids": get_ints(meta, "android.logicalMultiCamera.physicalIds"),
        "vendor_tags": vendor_tags(meta),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "dump",
        nargs="?",
        default=Path(__file__).with_name("dumpsys_media_camera.txt"),
        type=Path,
    )
    parser.add_argument(
        "--metadata-out",
        default=Path(__file__).with_name("camera_metadata.json"),
        type=Path,
    )
    parser.add_argument(
        "--profile-out",
        default=Path(__file__).with_name("camera_profile.json"),
        type=Path,
    )
    args = parser.parse_args()

    text = args.dump.read_text(errors="replace")
    sections = parse_sections(text)
    profiles = [build_profile(section) for section in sections]
    metadata = {
        "source": str(args.dump),
        "public_mapping": parse_public_mapping(text),
        "device_count": len(sections),
        "devices": sections,
    }
    profile = {
        "source": str(args.dump),
        "public_mapping": metadata["public_mapping"],
        "device_count": len(profiles),
        "devices": profiles,
    }
    args.metadata_out.write_text(json.dumps(metadata, indent=2) + "\n")
    args.profile_out.write_text(json.dumps(profile, indent=2) + "\n")
    print(f"wrote {args.metadata_out}")
    print(f"wrote {args.profile_out}")
    for device in profiles:
        name = device["sensor_name"]
        name = name["value"] if name else "unknown"
        print(
            f"  id={device['id']} {name} {device['facing']} "
            f"{device['hardware_level']} active={device['active_array']} "
            f"xiaomi_max={device['xiaomi_max_stream']}"
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
