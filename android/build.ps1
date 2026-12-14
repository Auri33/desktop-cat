param(
    [string]$PlatformJar = "$env:LOCALAPPDATA/DesktopCatAndroidSdk/android-35/android.jar",
    [string]$BuildTools = "$env:LOCALAPPDATA/DesktopCatAndroidSdk/android-15",
    [string]$Jdk = "C:/xampp/java",
    [string]$Repository = $env:DESKTOP_CAT_GITHUB_REPO,
    [string]$Version = '1.0.0',
    [string]$Keystore = (Join-Path $env:LOCALAPPDATA DesktopCatAndroidSdk/desktop-cat-dev.p12)
)
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = $Jdk

function Run-Native($Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE" }
}

if ($Repository -and $Repository -cnotmatch '^[A-Za-z0-9-]+/[A-Za-z0-9_.-]+$') {
    throw 'Repository must have the form owner/repo'
}
if ($Version -cnotmatch '^(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$') {
    throw 'Use an X.Y.Z version with three numeric components'
}
$code = [int]$Matches[1] * 1000000 + [int]$Matches[2] * 1000 + [int]$Matches[3]
if ($code -lt 1) { throw 'Android version code must be positive' }

$source = $PSScriptRoot
$build = Join-Path $source build
$compiled = Join-Path $build classes
$dex = Join-Path $build dex
$raw = Join-Path $build unsigned.apk
$aligned = Join-Path $build aligned.apk
$signed = Join-Path $build desktop-cat-android.apk
$manifest = Join-Path $build AndroidManifest.xml

New-Item -ItemType Directory -Force $build,$compiled,$dex,(Split-Path $Keystore) | Out-Null
Remove-Item -LiteralPath $raw,$aligned -ErrorAction SilentlyContinue
$xml = Get-Content "$source/AndroidManifest.xml" -Raw -Encoding utf8
$xml.Replace('android:versionCode="1"', "android:versionCode=""$code""").Replace('android:versionName="1.0"', "android:versionName=""$Version""") |
    Set-Content -LiteralPath $manifest -Encoding utf8
Run-Native "$BuildTools/aapt.exe" @('package','-f','-m','-J',$build,'-M',$manifest,'-S',"$source/res",'-A',"$source/../assets",'-0','wav','-I',$PlatformJar,'-F',$raw)
"package dev.desktopcat; final class ReleaseConfig { static final String REPO = ""$Repository""; }" |
    Set-Content "$build/dev/desktopcat/ReleaseConfig.java" -Encoding ascii
$sources = @(Get-ChildItem "$source/src","$build/dev" -Recurse -Filter *.java | ForEach-Object FullName)
Run-Native "$Jdk/bin/javac.exe" (@('--release','8','-encoding','UTF-8','-cp',$PlatformJar,'-d',$compiled) + $sources)
$classes = @(Get-ChildItem $compiled -Recurse -Filter *.class | ForEach-Object FullName)
Run-Native "$BuildTools/d8.bat" (@('--lib',$PlatformJar,'--min-api','26','--output',$dex) + $classes)
Push-Location $dex
try {
    Run-Native "$BuildTools/aapt.exe" @('add',$raw,'classes.dex')
} finally {
    Pop-Location
}
Run-Native "$BuildTools/zipalign.exe" @('-f','4',$raw,$aligned)
if (!$env:DESKTOP_CAT_SIGN_PASSWORD) { $env:DESKTOP_CAT_SIGN_PASSWORD = 'android' }
if (!(Test-Path -LiteralPath $Keystore)) {
    if ($Repository) { throw 'A release requires the existing Android signing keystore' }
    Run-Native "$Jdk/bin/keytool.exe" @('-genkeypair','-keystore',$Keystore,'-storetype','PKCS12',
        '-storepass:env','DESKTOP_CAT_SIGN_PASSWORD','-alias','desktop-cat','-keyalg','RSA','-keysize','2048',
        '-validity','10000','-dname','CN=Desktop Cat Development')
}
Run-Native "$BuildTools/apksigner.bat" @('sign','--ks',$Keystore,'--ks-key-alias','desktop-cat',
    '--ks-pass','env:DESKTOP_CAT_SIGN_PASSWORD','--out',$signed,$aligned)
Run-Native "$BuildTools/apksigner.bat" @('verify','--verbose',$signed)
Get-Item $signed
