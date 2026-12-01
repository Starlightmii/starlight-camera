import sys, struct, zipfile

src, dst = sys.argv[1], sys.argv[2]
ALIGN = 4096
zin = zipfile.ZipFile(src, 'r')
zout = zipfile.ZipFile(dst, 'w')
try:
    for info in zin.infolist():
        data = zin.read(info.filename)
        name = info.filename
        is_so = name.startswith('lib/') and name.endswith('.so')
        extra = info.extra
        ctype = info.compress_type
        if is_so:
            ctype = zipfile.ZIP_STORED
            zinfo = zipfile.ZipInfo(name, info.date_time)
            zinfo.compress_type = ctype
            zinfo.external_attr = info.external_attr
            zinfo.create_system = info.create_system
            zinfo.comment = info.comment
            base = zout.fp.tell() + 30 + len(name.encode('utf-8'))
            pad = (ALIGN - (base % ALIGN)) % ALIGN
            if pad < 4:
                pad += ALIGN
            extra = struct.pack('<HH', 0xD935, pad - 4) + b'\x00' * (pad - 4)
        elif name == 'resources.arsc' and ctype == zipfile.ZIP_STORED:
            zinfo = zipfile.ZipInfo(name, info.date_time)
            zinfo.compress_type = ctype
            zinfo.external_attr = info.external_attr
            zinfo.create_system = info.create_system
            zinfo.comment = info.comment
            base = zout.fp.tell() + 30 + len(name.encode('utf-8'))
            pad = (4 - (base % 4)) % 4
            if pad:
                extra = struct.pack('<HH', 0xD935, pad) + b'\x00' * pad
        else:
            zinfo = zipfile.ZipInfo(name, info.date_time)
            zinfo.compress_type = ctype
            zinfo.external_attr = info.external_attr
            zinfo.create_system = info.create_system
            zinfo.comment = info.comment
        zinfo.extra = extra
        zout.writestr(zinfo, data)
finally:
    zin.close()
    zout.close()
