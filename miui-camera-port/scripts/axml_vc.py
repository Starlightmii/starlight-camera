import struct, zipfile, sys

def pool(b, off):
    hsz = struct.unpack_from('<H', b, off+2)[0]
    n = struct.unpack_from('<I', b, off+8)[0]
    flags = struct.unpack_from('<I', b, off+16)[0]
    start = struct.unpack_from('<I', b, off+20)[0]
    utf8 = bool(flags & 0x100)
    offs = struct.unpack_from('<%dI' % n, b, off+hsz)
    def s(i):
        if i == 0xFFFFFFFF or i >= n: return None
        o = off + start + offs[i]
        if utf8:
            l = b[o]
            if l & 0x80: l = ((l & 0x7f) << 8) | b[o+1]; o += 2
            else: o += 1
            m = b[o]
            if m & 0x80: m = ((m & 0x7f) << 8) | b[o+1]; o += 2
            else: o += 1
            return b[o:o+m].decode('utf-8')
        l = struct.unpack_from('<H', b, o)[0]; o += 2
        return b[o:o+l*2].decode('utf-16-le')
    return s

def walk(b):
    s = pool(b, 8)
    o = 8 + struct.unpack_from('<I', b, 12)[0]
    while o + 8 <= len(b):
        typ = struct.unpack_from('<H', b, o)[0]
        csz = struct.unpack_from('<I', b, o+4)[0]
        if typ == 0x0102:
            name = s(struct.unpack_from('<I', b, o+20)[0])
            if name == 'manifest':
                astart = struct.unpack_from('<H', b, o+24)[0]
                asize = struct.unpack_from('<H', b, o+26)[0]
                acount = struct.unpack_from('<H', b, o+28)[0]
                attrs = []
                for i in range(acount):
                    ao = o + 16 + astart + i*asize
                    ns, an, raw = struct.unpack_from('<III', b, ao)
                    tvsz, res0, dtype = struct.unpack_from('<HBB', b, ao+12)
                    data = struct.unpack_from('<I', b, ao+16)[0]
                    attrs.append((ao, s(ns), s(an), raw, dtype, data))
                return o, astart, asize, acount, attrs
        o += csz
    return None

if __name__ == '__main__':
    for f in sys.argv[1:]:
        b = zipfile.ZipFile(f).read('AndroidManifest.xml')
        r = walk(b)
        print(f, 'manifest?', bool(r))
        if r:
            print('  attrs:')
            for ao, ns, an, raw, dtype, data in r[4]:
                if an in ('versionCode','versionName'):
                    print('   ', an, 'ns=', ns, 'dtype=', hex(dtype), 'data=', data, 'off=', ao+16)
