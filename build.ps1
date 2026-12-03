# Build script for ParkWhere (泊位).
# Toolchain is fully local: JDK 17 + build-tools 34 + platform android-34 under ./sdk.
# No Gradle, no network needed at build time.

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$jdk  = (Get-Content "$root\jdkdir.txt" -Raw).Trim()
$sdk  = "$root\sdk"
$bt   = "$sdk\build-tools\34.0.0"
$aj   = "$sdk\platforms\android-34\android.jar"
$py   = "C:\Users\Admin\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe"

$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"
$ErrorActionPreference = "Continue"
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }

$app = "$root\app"
$b   = "$root\build"
$out = "$root\out"

function Step($name) { Write-Host "== $name" -ForegroundColor Cyan }

Step "clean"
if (Test-Path $b) { Remove-Item $b -Recurse -Force -ErrorAction SilentlyContinue }
New-Item -ItemType Directory -Force -Path "$b\res", "$b\gen", "$b\classes", "$b\dex", $out | Out-Null

Step "aapt2 compile"
& "$bt\aapt2.exe" compile --dir "$app\res" -o "$b\res"
if ($LASTEXITCODE -ne 0) { Write-Host "aapt2 compile failed" -ForegroundColor Red; exit 1 }

Step "aapt2 link"
$flats = (Get-ChildItem "$b\res" -Recurse -Filter *.flat).FullName
& "$bt\aapt2.exe" link `
    -o "$b\base.apk" `
    -I $aj `
    --manifest "$app\AndroidManifest.xml" `
    --java "$b\gen" `
    -A "$app\assets" `
    --min-sdk-version 21 `
    --target-sdk-version 34 `
    --version-code 15 `
    --version-name "2.4" `
    --auto-add-overlay `
    $flats
if ($LASTEXITCODE -ne 0) { Write-Host "aapt2 link failed" -ForegroundColor Red; exit 1 }

Step "javac"
$srcs = @()
$srcs += (Get-ChildItem "$app\src" -Recurse -Filter *.java).FullName
$srcs += (Get-ChildItem "$b\gen" -Recurse -Filter *.java).FullName
$javacOut = & "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -nowarn `
    -bootclasspath $aj -classpath $aj -d "$b\classes" $srcs 2>&1
$javacExit = $LASTEXITCODE
if ($javacOut) { $javacOut | Out-String | Write-Host }
if ($javacExit -ne 0) { Write-Host "javac failed" -ForegroundColor Red; exit 1 }

Step "d8"
# javac output is jarred first: passing every .class path on one command line
# overflows the Windows limit once the app grows past a few dozen classes.
& "$jdk\bin\jar.exe" cf "$b\classes.jar" -C "$b\classes" .
if ($LASTEXITCODE -ne 0) { Write-Host "jar failed" -ForegroundColor Red; exit 1 }
& "$bt\d8.bat" --release --min-api 21 --lib $aj --output "$b\dex" "$b\classes.jar"
if ($LASTEXITCODE -ne 0) { Write-Host "d8 failed" -ForegroundColor Red; exit 1 }

Step "package"
& $py "$root\tools\pack_apk.py" "$b\base.apk" "$b\dex\classes.dex" "$b\unaligned.apk"
if ($LASTEXITCODE -ne 0) { Write-Host "pack failed" -ForegroundColor Red; exit 1 }

Step "zipalign"
& "$bt\zipalign.exe" -f -p 4 "$b\unaligned.apk" "$b\aligned.apk"
if ($LASTEXITCODE -ne 0) { Write-Host "zipalign failed" -ForegroundColor Red; exit 1 }

Step "keystore"
$ks = "$root\release.keystore"
if (-not (Test-Path $ks)) {
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $ks -alias parkwhere `
        -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass parkwhere -keypass parkwhere `
        -dname "CN=ParkWhere, OU=LittleCodeSauce, O=LCS, L=Shanghai, ST=Shanghai, C=CN" 2>&1 | Out-Null
}

Step "sign"
$final = "$out\ParkWhere-2.4.apk"
if (Test-Path $final) { Remove-Item $final -Force }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:parkwhere --key-pass pass:parkwhere `
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
    --out $final "$b\aligned.apk"
if ($LASTEXITCODE -ne 0) { Write-Host "apksigner failed" -ForegroundColor Red; exit 1 }

Step "verify"
& "$bt\apksigner.bat" verify --verbose $final
& "$bt\aapt2.exe" dump badging $final | Select-Object -First 8

Get-Item $final | Select-Object FullName, @{n = "MB"; e = { [math]::Round($_.Length / 1MB, 2) } } | Format-List

Step "bundle ios + source zip"
& $py -c @"
import os, zipfile
root = os.path.abspath(r'$root')
parent = os.path.dirname(root)
ver = '2.4'
ios_zip = os.path.join(root, 'out', 'parkwhere-ios.zip')
ios_dir = os.path.join(root, 'ios')
with zipfile.ZipFile(ios_zip, 'w', zipfile.ZIP_DEFLATED) as z:
    for fn in sorted(os.listdir(ios_dir)):
        if fn.startswith('.'): continue
        fp = os.path.join(ios_dir, fn)
        if os.path.isfile(fp): z.write(fp, fn)
bundle_zip = os.path.join(parent, f'泊位ParkWhere-v{ver}-源码与APK.zip')
prefix = f'泊位ParkWhere-v{ver}'
skip_top = {'jdk', 'sdk', 'build', '.cache', '.git'}
with zipfile.ZipFile(bundle_zip, 'w', zipfile.ZIP_DEFLATED) as z:
    for dirpath, dirnames, filenames in os.walk(root):
        rel_dir = os.path.relpath(dirpath, root)
        if rel_dir == '.':
            dirnames[:] = sorted(d for d in dirnames if d not in skip_top and not d.startswith('.'))
        else:
            dirnames[:] = sorted(d for d in dirnames if not d.startswith('.'))
        for fn in sorted(filenames):
            if fn.startswith('.') or fn.endswith('.class'): continue
            if rel_dir == 'out' and fn.startswith('ParkWhere-2.3'): continue
            fp = os.path.join(dirpath, fn)
            arc = os.path.join(prefix, fn) if rel_dir == '.' else os.path.join(prefix, rel_dir, fn)
            z.write(fp, arc)
print('bundled:', bundle_zip)
"@
