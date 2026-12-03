#!/usr/bin/env bash
# Build script for ParkWhere (泊位) on macOS / Linux.
# No Gradle, no network needed at build time.
# Requires: JDK 17+ and Android SDK (build-tools 34.0.0 + platform android-34)
# in ./sdk, $ANDROID_HOME, or ~/Library/Android/sdk.

set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
B="$ROOT/build"
OUT="$ROOT/out"

if [ -d "$ROOT/jdk/Contents/Home/bin" ]; then
  export JAVA_HOME="$ROOT/jdk/Contents/Home"
  export PATH="$JAVA_HOME/bin:$PATH"
elif [ -d "$ROOT/jdk/bin" ]; then
  export JAVA_HOME="$ROOT/jdk"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

SDK="${ANDROID_HOME:-}"
if [ -z "$SDK" ] && [ -d "$ROOT/sdk" ]; then SDK="$ROOT/sdk"; fi
if [ -z "$SDK" ] && [ -d "$HOME/Library/Android/sdk" ]; then SDK="$HOME/Library/Android/sdk"; fi
if [ -z "$SDK" ] && [ -d "$HOME/Android/Sdk" ]; then SDK="$HOME/Android/Sdk"; fi

if [ -z "$SDK" ] || [ ! -d "$SDK/platforms/android-34" ]; then
  echo "ERROR: Android SDK (android-34) not found. Set ANDROID_HOME or place sdk/ in project root." >&2
  exit 1
fi

BT="$SDK/build-tools/34.0.0"
if [ ! -x "$BT/aapt2" ]; then
  BT="$(ls -d "$SDK"/build-tools/34.* 2>/dev/null | sort -V | tail -n1 || true)"
fi
if [ -z "$BT" ] || [ ! -x "$BT/aapt2" ]; then
  echo "ERROR: Android build-tools 34.x not found under $SDK/build-tools." >&2
  exit 1
fi

AJ="$SDK/platforms/android-34/android.jar"

step() { printf "\033[36m== %s\033[0m\n" "$1"; }

step "clean"
rm -rf "$B"
mkdir -p "$B/res" "$B/gen" "$B/classes" "$B/dex" "$OUT"

step "aapt2 compile"
"$BT/aapt2" compile --dir "$APP/res" -o "$B/res"

step "aapt2 link"
"$BT/aapt2" link \
  -o "$B/base.apk" \
  -I "$AJ" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$B/gen" \
  -A "$APP/assets" \
  --min-sdk-version 21 \
  --target-sdk-version 34 \
  --version-code 15 \
  --version-name "2.4" \
  --auto-add-overlay \
  "$B"/res/*.flat

step "javac"
find "$APP/src" "$B/gen" -name '*.java' > "$B/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -nowarn \
  -bootclasspath "$AJ" -classpath "$AJ" \
  -d "$B/classes" @"$B/sources.txt"

step "d8"
jar cf "$B/classes.jar" -C "$B/classes" .
"$BT/d8" --release --min-api 21 --lib "$AJ" --output "$B/dex" "$B/classes.jar"

step "package"
python3 "$ROOT/tools/pack_apk.py" "$B/base.apk" "$B/dex/classes.dex" "$B/unaligned.apk"

step "zipalign"
"$BT/zipalign" -f -p 4 "$B/unaligned.apk" "$B/aligned.apk"

step "keystore"
KS="$ROOT/release.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias parkwhere \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass parkwhere -keypass parkwhere \
    -dname "CN=ParkWhere, OU=LittleCodeSauce, O=LCS, L=Shanghai, ST=Shanghai, C=CN"
fi

step "sign"
FINAL="$OUT/ParkWhere-2.4.apk"
rm -f "$FINAL"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:parkwhere --key-pass pass:parkwhere \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$FINAL" "$B/aligned.apk"

step "verify"
"$BT/apksigner" verify --verbose "$FINAL"
ls -lh "$FINAL"

step "bundle ios + source zip"
python3 - "$ROOT" <<'PY'
import os, sys, zipfile

root = os.path.abspath(sys.argv[1])
parent = os.path.dirname(root)
ver = "2.4"

# 1. Refresh out/parkwhere-ios.zip
ios_zip = os.path.join(root, "out", "parkwhere-ios.zip")
ios_dir = os.path.join(root, "ios")
with zipfile.ZipFile(ios_zip, "w", zipfile.ZIP_DEFLATED) as z:
    for fn in sorted(os.listdir(ios_dir)):
        if fn.startswith("."): continue
        fp = os.path.join(ios_dir, fn)
        if os.path.isfile(fp):
            z.write(fp, fn)

# 2. Bundle 泊位ParkWhere-v2.4-源码与APK.zip (excluding jdk/, sdk/, build/, .cache/)
bundle_zip = os.path.join(parent, f"泊位ParkWhere-v{ver}-源码与APK.zip")
prefix = f"泊位ParkWhere-v{ver}"
skip_top = {"jdk", "sdk", "build", ".cache", ".git"}
with zipfile.ZipFile(bundle_zip, "w", zipfile.ZIP_DEFLATED) as z:
    for dirpath, dirnames, filenames in os.walk(root):
        rel_dir = os.path.relpath(dirpath, root)
        if rel_dir == ".":
            dirnames[:] = sorted(d for d in dirnames if d not in skip_top and not d.startswith("."))
        else:
            dirnames[:] = sorted(d for d in dirnames if not d.startswith("."))
        for fn in sorted(filenames):
            if fn.startswith(".") or fn.endswith(".class"): continue
            if rel_dir == "out" and fn.startswith("ParkWhere-2.3"): continue
            fp = os.path.join(dirpath, fn)
            arc = os.path.join(prefix, fn) if rel_dir == "." else os.path.join(prefix, rel_dir, fn)
            z.write(fp, arc)

print(f"bundled: {ios_zip} ({os.path.getsize(ios_zip)//1024} KB)")
print(f"bundled: {bundle_zip} ({os.path.getsize(bundle_zip)/1024/1024:.2f} MB)")
PY
