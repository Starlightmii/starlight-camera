import struct, zipfile, sys
exec(open('axml_vc.py').read().split("if __name__")[0])
src,dst,newcode=sys.argv[1],sys.argv[2],int(sys.argv[3])
zin=zipfile.ZipFile(src)
b=bytearray(zin.read('AndroidManifest.xml'))
r=walk(b)
assert r, 'no manifest'
for ao,ns,an,raw,dtype,data in r[4]:
    if an=='versionCode':
        assert dtype in (0x10,0x11), hex(dtype)
        struct.pack_into('<I',b,ao+16,newcode & 0xffffffff)
        print('versionCode',data,'->',newcode)
        break
else:
    raise SystemExit('versionCode attr not found')
zout=zipfile.ZipFile(dst,'w',zipfile.ZIP_DEFLATED)
for info in zin.infolist():
    zout.writestr(info, bytes(b) if info.filename=='AndroidManifest.xml' else zin.read(info.filename))
zout.close(); print('wrote',dst)
