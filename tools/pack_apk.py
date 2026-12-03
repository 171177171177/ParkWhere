"""Assemble the final APK.

aapt2 produces the resource APK; this adds classes.dex and guarantees the two
invariants Android 11+ enforces at install time: resources.arsc is stored
uncompressed, and the archive is 4-byte aligned (zipalign runs afterwards).
"""
import sys
import zipfile


def main():
    src, dex, out = sys.argv[1], sys.argv[2], sys.argv[3]
    with zipfile.ZipFile(src, "r") as zin, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            data = zin.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, info.date_time)
            zi.external_attr = info.external_attr
            if info.filename == "resources.arsc":
                zi.compress_type = zipfile.ZIP_STORED
            elif info.filename.endswith((".png", ".jpg", ".ogg", ".wav")):
                zi.compress_type = zipfile.ZIP_DEFLATED
            else:
                zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, data)

        with open(dex, "rb") as f:
            dex_bytes = f.read()
        zi = zipfile.ZipInfo("classes.dex", (2026, 1, 1, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, dex_bytes)

    print("packed:", out)


if __name__ == "__main__":
    main()
