import struct, sys, zipfile, io

def parse_pool(b, off):
    hsz = struct.unpack_from('<H', b, off+2)[0]
    str_count = struct.unpack_from('<I', b, off+8)[0]
    flags = struct.unpack_from('<I', b, off+16)[0]
    str_start = struct.unpack_from('<I', b, off+20)[0]
    utf8 = bool(flags & (1<<8))
    idx = off + hsz
    offs = struct.unpack_from('<%dI' % str_count, b, idx)
    def s(i):
        if i is None or i >= len(offs) or i == 0xFFFFFFFF:
            return None
        o = off + str_start + offs[i]
        if utf8:
            n = b[o]
            if n & 0x80:
                n = ((n & 0x7f) << 8) | b[o+1]; o += 2
            else:
                o += 1
            m = b[o]; o += 1
            if m & 0x80:
                m = ((m & 0x7f) << 8) | b[o+1]; o += 2
            else:
                o += 1
            return b[o:o+m].decode('utf-8')
        else:
            n = struct.unpack_from('<H', b, o)[0]; o += 2
            return b[o:o+n*2].decode('utf-16-le')
    return s

def patch(buf, newcode):
    s = parse_pool(buf, 8)
    o = 8 + struct.unpack_from('<I', buf, 12)[0]
    changed = False
    while o + 8 <= len(buf):
        typ = struct.unpack_from('<H', buf, o)[0]
        csz = struct.unpack_from('<I', buf, o+4)[0]
        if typ == 0x0102:
            name = struct.unpack_from('<I', buf, o+20)[0]
            if s(name) == 'manifest':
                aStart = struct.unpack_from('<H', buf, o+24)[0]
                aSize = struct.unpack_from('<H', buf, o+26)[0]
                aCount = struct.unpack_from('<H', buf, o+28)[0]
                for i in range(aCount):
                    ao = o + 16 + aStart + i*aSize
                    ns, an, rawv = struct.unpack_from('<III', buf, ao)
                    t = ao + 12
                    tvsz, res0, dtype = struct.unpack_from('<HBB', buf, t)
                    val = struct.unpack_from('<I', buf, t+4)[0]
                    if s(an) == 'versionCode' and s(ns) == 'http://schemas.android.com/apk/res/android':
                        struct.pack_into('<I', buf, t+4, newcode & 0xFFFFFFFF)
                        changed = True
                        print('patched versionCode', val, '->', newcode, 'dtype', hex(dtype))
        o += csz
    return changed

if __name__ == '__main__':
    src, dst, newcode = sys.argv[1], sys.argv[2], int(sys.argv[3])
    zin = zipfile.ZipFile(src)
    m = zin.read('AndroidManifest.xml')
    buf = bytearray(m)
    ch = patch(buf, newcode)
    print('changed =', ch)
    if not ch:
        sys.exit(1)
    zout = zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED)
    for info in zin.infolist():
        data = bytes(buf) if info.filename == 'AndroidManifest.xml' else zin.read(info.filename)
        zout.writestr(info, data)
    zout.close()
    print('wrote', dst)
