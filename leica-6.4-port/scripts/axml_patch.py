#!/usr/bin/env python3
"""
Binary AndroidManifest.xml (AXML) versionCode reader & patcher for Leica Camera v6.4.
Supports explicit versionCode or dynamic auto-bump (`+1` or `0`).
Credits: Starlight.
"""

import struct
import sys
import zipfile


def parse_pool(b, off):
    hsz = struct.unpack_from("<H", b, off + 2)[0]
    str_count = struct.unpack_from("<I", b, off + 8)[0]
    flags = struct.unpack_from("<I", b, off + 16)[0]
    str_start = struct.unpack_from("<I", b, off + 20)[0]
    utf8 = bool(flags & (1 << 8))
    idx = off + hsz
    offs = struct.unpack_from("<%dI" % str_count, b, idx)

    def s(i):
        if i is None or i >= len(offs) or i == 0xFFFFFFFF:
            return None
        o = off + str_start + offs[i]
        if utf8:
            n = b[o]
            if n & 0x80:
                o += 2
            else:
                o += 1
            m = b[o]
            if m & 0x80:
                m = ((m & 0x7F) << 8) | b[o + 1]
                o += 2
            else:
                o += 1
            return b[o : o + m].decode("utf-8", errors="replace")
        else:
            n = struct.unpack_from("<H", b, o)[0]
            o += 2
            return b[o : o + n * 2].decode("utf-16-le", errors="replace")

    return s


def read_version_code(buf):
    """Return integer android:versionCode from raw AXML bytes, or None if not found."""
    s = parse_pool(buf, 8)
    o = 8 + struct.unpack_from("<I", buf, 12)[0]
    while o + 8 <= len(buf):
        typ = struct.unpack_from("<H", buf, o)[0]
        csz = struct.unpack_from("<I", buf, o + 4)[0]
        if csz <= 0:
            break
        if typ == 0x0102:
            name = struct.unpack_from("<I", buf, o + 20)[0]
            if s(name) == "manifest":
                a_start = struct.unpack_from("<H", buf, o + 24)[0]
                a_size = struct.unpack_from("<H", buf, o + 26)[0]
                a_count = struct.unpack_from("<H", buf, o + 28)[0]
                for i in range(a_count):
                    ao = o + 16 + a_start + i * a_size
                    ns, an, _rawv = struct.unpack_from("<III", buf, ao)
                    if (
                        s(an) == "versionCode"
                        and s(ns) == "http://schemas.android.com/apk/res/android"
                    ):
                        return struct.unpack_from("<I", buf, ao + 16)[0]
        o += csz
    return None


def patch(buf, newcode):
    """Patch android:versionCode in-place inside a mutable bytearray `buf`."""
    s = parse_pool(buf, 8)
    o = 8 + struct.unpack_from("<I", buf, 12)[0]
    changed = False
    while o + 8 <= len(buf):
        typ = struct.unpack_from("<H", buf, o)[0]
        csz = struct.unpack_from("<I", buf, o + 4)[0]
        if csz <= 0:
            break
        if typ == 0x0102:
            name = struct.unpack_from("<I", buf, o + 20)[0]
            if s(name) == "manifest":
                a_start = struct.unpack_from("<H", buf, o + 24)[0]
                a_size = struct.unpack_from("<H", buf, o + 26)[0]
                a_count = struct.unpack_from("<H", buf, o + 28)[0]
                for i in range(a_count):
                    ao = o + 16 + a_start + i * a_size
                    ns, an, _rawv = struct.unpack_from("<III", buf, ao)
                    t = ao + 12
                    _tvsz, _res0, dtype = struct.unpack_from("<HBB", buf, t)
                    val = struct.unpack_from("<I", buf, t + 4)[0]
                    if (
                        s(an) == "versionCode"
                        and s(ns) == "http://schemas.android.com/apk/res/android"
                    ):
                        target = (val + 1) if newcode <= 0 else newcode
                        struct.pack_into("<I", buf, t + 4, target & 0xFFFFFFFF)
                        changed = True
                        print(f"[axml_patch] versionCode {val} -> {target} (dtype {hex(dtype)})")
        o += csz
    return changed


if __name__ == "__main__":
    if len(sys.argv) < 4:
        print("Usage: axml_patch.py <in.apk> <out.apk> <versionCode|+1|0>")
        sys.exit(2)
    src, dst, raw_code = sys.argv[1], sys.argv[2], sys.argv[3]
    newcode = 0 if raw_code in ("+1", "0", "auto") else int(raw_code)
    with zipfile.ZipFile(src, "r") as zin:
        buf = bytearray(zin.read("AndroidManifest.xml"))
        if not patch(buf, newcode):
            print("ERROR: versionCode attribute not found in AndroidManifest.xml", file=sys.stderr)
            sys.exit(1)
        with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
            for info in zin.infolist():
                data = bytes(buf) if info.filename == "AndroidManifest.xml" else zin.read(info.filename)
                zout.writestr(info, data)
    print(f"[axml_patch] wrote {dst}")
