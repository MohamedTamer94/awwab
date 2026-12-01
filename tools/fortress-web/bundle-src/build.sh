#!/bin/sh
# Rebuilds ../adb.bundle.js from the pinned packages (exact versions in package-lock.json).
set -e
cd "$(dirname "$0")"
npm ci --ignore-scripts --no-audit --no-fund
{
  echo "/*! Tango ADB (ya-webadb) by Simon Chan and contributors — MIT License. See THIRD_PARTY_LICENSES.txt."
  echo " *  @yume-chan/adb 2.6.4, adb-daemon-webusb 2.3.2, adb-credential-web 2.1.0 and their @yume-chan dependencies. */"
  node node_modules/esbuild/bin/esbuild entry.js --bundle --format=esm --minify --legal-comments=eof --target=chrome100
} > ../adb.bundle.js
rm -rf node_modules
