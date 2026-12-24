#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
version="${DESKTOP_CAT_VERSION:-1.0.0}"
repository="${DESKTOP_CAT_GITHUB_REPO:-Auri33/desktop-cat}"
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ || ! "$repository" =~ ^[A-Za-z0-9-]+/[A-Za-z0-9_.-]+$ ]]; then
    echo "Expected a numeric version and GitHub owner/repository" >&2
    exit 1
fi

export MACOSX_DEPLOYMENT_TARGET=12.0
output="$root/macos/build"
app="$output/Desktop Cat.app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
for arch in aarch64 x86_64; do
    target="$arch-apple-darwin"
    rustup target add "$target"
    cargo build --manifest-path "$root/macos/Cargo.toml" --locked --release --target "$target"
    swift_arch="$arch"
    [[ "$arch" != aarch64 ]] || swift_arch=arm64
    swiftc -O -target "$swift_arch-apple-macos12.0" -import-objc-header "$root/macos/Renderer.h" \
        "$root/macos/main.swift" "$root/macos/target/$target/release/libdesktop_cat_macos.a" \
        -liconv -o "$output/desktop-cat-$arch"
done
lipo -create "$output/desktop-cat-aarch64" "$output/desktop-cat-x86_64" -output "$app/Contents/MacOS/desktop-cat"
lipo "$app/Contents/MacOS/desktop-cat" -verify_arch arm64 x86_64
ditto "$root/assets" "$app/Contents/Resources/assets"
cat > "$app/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleExecutable</key><string>desktop-cat</string>
    <key>CFBundleIdentifier</key><string>dev.desktopcat.macos</string>
    <key>CFBundleName</key><string>Desktop Cat</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleShortVersionString</key><string>$version</string>
    <key>CFBundleVersion</key><string>$version</string>
    <key>LSMinimumSystemVersion</key><string>12.0</string>
    <key>LSUIElement</key><true/>
    <key>DesktopCatRepository</key><string>$repository</string>
</dict>
</plist>
PLIST
plutil -lint "$app/Contents/Info.plist"
codesign --force --sign - "$app"
codesign --verify --strict "$app"
"$app/Contents/MacOS/desktop-cat" --smoke-test
ditto -c -k --sequesterRsrc --keepParent "$app" "$output/desktop-cat-macos.zip"
