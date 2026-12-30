"""Add classes.dex and META-INF/xposed/* to an aapt2-linked APK.

Keeps each original entry's compression method (important for resources.arsc, which
must stay uncompressed on modern Android).  Alignment/signing are done by zipalign
and apksigner afterwards.
"""
import os
import sys
import zipfile

base, dex_path, extra_dir, out = sys.argv[1:5]

with zipfile.ZipFile(base, "r") as zin, zipfile.ZipFile(out, "w") as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
        zi.compress_type = item.compress_type
        zi.external_attr = item.external_attr
        zi.internal_attr = item.internal_attr
        zi.create_system = item.create_system
        zout.writestr(zi, data)

    zout.write(dex_path, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
    for root, _dirs, files in os.walk(extra_dir):
        for name in files:
            full = os.path.join(root, name)
            arc = os.path.relpath(full, extra_dir).replace(os.sep, "/")
            zout.write(full, arc, compress_type=zipfile.ZIP_DEFLATED)
            print("packed", arc)

print("packed", out)
