#!/usr/bin/env python3
"""Verify the exact Samsung Notes input and the declared C01 DEX contracts offline."""
import argparse
import hashlib
import re
import struct
import sys
import zipfile

EXPECTED_SHA256 = "4da53031e8da992cea39c250875174eadcf74c285e4e644cab218a0d56f5f721"
BASE = "Lcom/samsung/android/support/senl/nt/"
COVER = BASE + "composer/main/base/view/menu/notestyle/cover/"
PREVIEW = COVER + "view/CoverPreviewLayout;"
DATA = COVER + "data/CoverData;"
CREATOR = BASE + "model/document/save/CoverThumbnailCreator;"
METHODS = {
    (PREVIEW, "initCoverPreview", "()V"),
    (PREVIEW, "getCoverData", "()" + DATA),
    (DATA, "getNoteUuid", "()Ljava/lang/String;"),
    (DATA, "isEnabled", "()Z"),
    (CREATOR, "getCoverPath", "(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;"),
}
FIELDS = {(PREVIEW, "mCoverPreview", "Landroid/widget/ImageView;")}

def sha256(path):
    with open(path, "rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def definitions(raw):
    def u32(p): return struct.unpack_from("<I", raw, p)[0]
    def u16(p): return struct.unpack_from("<H", raw, p)[0]
    def uleb(p):
        value = 0
        for shift in range(0, 35, 7):
            byte = raw[p]
            p += 1
            value |= (byte & 127) << shift
            if not byte & 128:
                return value, p
        raise ValueError("Invalid ULEB128")
    if not raw.startswith(b"dex\n"):
        raise ValueError("Unsupported DEX format")
    size, off = struct.unpack_from("<II", raw, 56)
    strings = []
    for i in range(size):
        _, p = uleb(u32(off + i * 4))
        strings.append(raw[p:raw.index(0, p)].decode("utf-8", "replace"))
    size, off = struct.unpack_from("<II", raw, 64)
    types = [strings[u32(off + i * 4)] for i in range(size)]
    size, off = struct.unpack_from("<II", raw, 72)
    protos = []
    for i in range(size):
        _, ret, params = struct.unpack_from("<III", raw, off + i * 12)
        args = [] if params == 0 else [types[u16(params + 4 + j * 2)] for j in range(u32(params))]
        protos.append("(" + "".join(args) + ")" + types[ret])
    size, off = struct.unpack_from("<II", raw, 80)
    fields = []
    for i in range(size):
        c, t, s = struct.unpack_from("<HHI", raw, off + i * 8)
        fields.append((types[c], strings[s], types[t]))
    size, off = struct.unpack_from("<II", raw, 88)
    methods = []
    for i in range(size):
        c, p, s = struct.unpack_from("<HHI", raw, off + i * 8)
        methods.append((types[c], strings[s], protos[p]))
    size, off = struct.unpack_from("<II", raw, 96)
    for i in range(size):
        c, _, _, _, _, _, p, _ = struct.unpack_from("<8I", raw, off + i * 32)
        if types[c] not in (PREVIEW, DATA, CREATOR) or p == 0:
            continue
        counts = []
        for _ in range(4):
            count, p = uleb(p)
            counts.append(count)
        for count, table, kind in zip(counts, (fields, fields, methods, methods), ("field", "field", "method", "method")):
            idx = 0
            for _ in range(count):
                delta, p = uleb(p)
                idx += delta
                _, p = uleb(p)
                if kind == "method":
                    code, p = uleb(p)
                    if code == 0:
                        continue
                yield kind, table[idx]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    args = parser.parse_args()
    digest = sha256(args.apk)
    print("SHA-256:", digest)
    if digest != EXPECTED_SHA256:
        print("Refusing unknown APK; re-analysis required.", file=sys.stderr)
        return 1
    missing = {"method": set(METHODS), "field": set(FIELDS)}
    with zipfile.ZipFile(args.apk) as apk:
        for name in apk.namelist():
            if not re.fullmatch(r"classes\d*\.dex", name):
                continue
            for kind, item in definitions(apk.read(name)):
                if item in missing[kind]:
                    missing[kind].remove(item)
                    print("OK", name, kind, *item)
    for kind, items in missing.items():
        for item in sorted(items):
            print("MISSING", kind, *item, file=sys.stderr)
    if any(missing.values()):
        return 1
    print("C01 static target contracts verified (not a runtime test).")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
