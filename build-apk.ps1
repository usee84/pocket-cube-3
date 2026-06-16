param(
    [string]$SdkRoot = "C:\tmp\android-sdk",
    [string]$Configuration = "debug"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$PackageName = "com.codex.pocketcube3"
$BuildTools = Join-Path $SdkRoot "build-tools\35.0.0"
$AndroidJar = Join-Path $SdkRoot "platforms\android-35\android.jar"
$Aapt2 = Join-Path $BuildTools "aapt2.exe"
$D8 = Join-Path $BuildTools "d8.bat"
$ZipAlign = Join-Path $BuildTools "zipalign.exe"
$ApkSigner = Join-Path $BuildTools "apksigner.bat"
$KeyToolCommand = Get-Command "keytool.exe" -ErrorAction SilentlyContinue
if (-not $KeyToolCommand) {
    $KeyToolCommand = Get-ChildItem -Path "C:\Program Files\Java" -Recurse -Filter "keytool.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
}
if (-not $KeyToolCommand) {
    throw "Missing keytool.exe. Install a JDK or add keytool to PATH."
}
$KeyTool = $KeyToolCommand.Source
if (-not $KeyTool) {
    $KeyTool = $KeyToolCommand.FullName
}

function Invoke-Checked {
    param(
        [Parameter(Mandatory = $true)]
        [string]$FilePath,
        [Parameter(Mandatory = $true)]
        [object[]]$ArgumentList
    )

    & $FilePath @ArgumentList
    if ($LASTEXITCODE -ne 0) {
        throw "Command failed: $FilePath $ArgumentList"
    }
}

foreach ($Required in @($Aapt2, $D8, $ZipAlign, $ApkSigner, $AndroidJar)) {
    if (-not (Test-Path -LiteralPath $Required)) {
        throw "Missing Android build dependency: $Required"
    }
}

$BuildDir = Join-Path $ProjectRoot "build\manual"
$CompiledResDir = Join-Path $BuildDir "compiled-res"
$ClassesDir = Join-Path $BuildDir "classes"
$DexDir = Join-Path $BuildDir "dex"
$DistDir = Join-Path $ProjectRoot "dist"
$UnsignedApk = Join-Path $BuildDir "pocket-cube-unsigned.apk"
$AlignedApk = Join-Path $BuildDir "pocket-cube-aligned.apk"
$FinalApk = Join-Path $DistDir "PocketCube3-$Configuration.apk"
$KeyStore = Join-Path $BuildDir "debug.keystore"

Remove-Item -LiteralPath $BuildDir -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $CompiledResDir, $ClassesDir, $DexDir, $DistDir | Out-Null

Invoke-Checked $Aapt2 @("compile", "--dir", (Join-Path $ProjectRoot "app\src\main\res"), "-o", (Join-Path $BuildDir "resources.zip"))

Invoke-Checked $Aapt2 @(
    "link",
    "-I", $AndroidJar,
    "--manifest", (Join-Path $ProjectRoot "app\src\main\AndroidManifest.xml"),
    "--min-sdk-version", "23",
    "--target-sdk-version", "35",
    "--version-code", "1",
    "--version-name", "1.0",
    "-o", $UnsignedApk,
    (Join-Path $BuildDir "resources.zip")
)

$JavaFiles = @()
$JavaFiles += Get-ChildItem -Path (Join-Path $ProjectRoot "app\src\main\java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }

Invoke-Checked "javac" (@("-encoding", "UTF-8", "-source", "8", "-target", "8", "-bootclasspath", $AndroidJar, "-d", $ClassesDir) + $JavaFiles)

$ClassFiles = Get-ChildItem -Path $ClassesDir -Recurse -Filter "*.class" | ForEach-Object { $_.FullName }
Invoke-Checked $D8 (@("--min-api", "23", "--lib", $AndroidJar, "--output", $DexDir) + $ClassFiles)

$apk = [System.IO.Compression.ZipFile]::Open($UnsignedApk, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    $existing = $apk.GetEntry("classes.dex")
    if ($existing) {
        $existing.Delete()
    }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apk, (Join-Path $DexDir "classes.dex"), "classes.dex") | Out-Null
}
finally {
    $apk.Dispose()
}

if (-not (Test-Path -LiteralPath $KeyStore)) {
    Invoke-Checked $KeyTool @(
        "-genkeypair",
        "-keystore", $KeyStore,
        "-storepass", "android",
        "-keypass", "android",
        "-alias", "androiddebugkey",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "10000",
        "-dname", "CN=Android Debug,O=Codex,C=US"
    ) | Out-Null
}

Invoke-Checked $ZipAlign @("-f", "-p", "4", $UnsignedApk, $AlignedApk)
Invoke-Checked $ApkSigner @("sign", "--ks", $KeyStore, "--ks-pass", "pass:android", "--key-pass", "pass:android", "--out", $FinalApk, $AlignedApk)
Invoke-Checked $ApkSigner @("verify", "--verbose", $FinalApk)

Write-Host "APK written to $FinalApk"
