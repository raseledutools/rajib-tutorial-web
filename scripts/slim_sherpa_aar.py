#!/usr/bin/env python3
"""Keeps the offline voice ENGINE out of the Ras Clone APK.

Usage: slim_sherpa_aar.py <sherpa.aar> <assets_dir> <out_dir>
 - writes <out_dir>/engine-<version>-<abi>.zip (the native libraries the app downloads from settings)
 - writes <assets_dir>/engine.sha256 (the app loads a downloaded library only when its hash matches)
 - rewrites the AAR without native libraries; its System.loadLibrary("sherpa-onnx-jni") becomes
   loadLibrary("log") (always present on Android). LocalVoice System.load()s the real files first.
"""
import hashlib, io, os, sys, zipfile

VERSION = "1.13.8"
LIBS = ("libonnxruntime.so", "libsherpa-onnx-jni.so")
ABIS = ("arm64-v8a", "armeabi-v7a")
OLD = b"\x01\x00\x0fsherpa-onnx-jni"   # class-file UTF8 constant
NEW = b"\x01\x00\x03log"


def main(aar, assets, out):
    os.makedirs(assets, exist_ok=True)
    os.makedirs(out, exist_ok=True)
    with open(aar, "rb") as f:
        src = zipfile.ZipFile(io.BytesIO(f.read()))

    hashes = []
    for abi in ABIS:
        with zipfile.ZipFile(os.path.join(out, "engine-%s-%s.zip" % (VERSION, abi)), "w", zipfile.ZIP_DEFLATED) as z:
            for lib in LIBS:
                data = src.read("jni/%s/%s" % (abi, lib))
                z.writestr(lib, data)
                hashes.append("%s %s/%s" % (hashlib.sha256(data).hexdigest(), abi, lib))
    with open(os.path.join(assets, "engine.sha256"), "w") as f:
        f.write("\n".join(hashes) + "\n")

    classes = io.BytesIO()
    patched = 0
    with zipfile.ZipFile(io.BytesIO(src.read("classes.jar"))) as old, \
            zipfile.ZipFile(classes, "w", zipfile.ZIP_DEFLATED) as new:
        for i in old.infolist():
            data = old.read(i)
            if i.filename.endswith(".class") and OLD in data:
                data = data.replace(OLD, NEW)
                patched += 1
            new.writestr(i.filename, data)
    if not patched:
        sys.exit("no loadLibrary constant found: the AAR changed")

    with zipfile.ZipFile(aar, "w", zipfile.ZIP_DEFLATED) as z:
        for i in src.infolist():
            if i.filename.startswith("jni/"):
                continue
            z.writestr(i.filename, classes.getvalue() if i.filename == "classes.jar" else src.read(i))
    print("patched classes:", patched)


if __name__ == "__main__":
    main(*sys.argv[1:4])
