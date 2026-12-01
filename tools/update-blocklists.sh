#!/usr/bin/env bash
# Refreshes the bundled blocklists from HaGeZi's DNS blocklists (GPL-3.0, same as Awwab).
# https://github.com/hagezi/dns-blocklists
# Output: app/src/main/assets/blocklists/<name>.txt.gz (one domain per line, comments stripped).
set -euo pipefail
cd "$(dirname "$0")/.."
BASE=https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard
OUT=app/src/main/assets/blocklists
mkdir -p "$OUT"
fetch() { # $1 = HaGeZi file name, $2 = bundled name
  local tmp; tmp=$(mktemp)
  curl -fsSL "$BASE/$1.txt" -o "$tmp"
  local version; version=$(grep -m1 '^# Version:' "$tmp" | cut -d' ' -f3)
  grep -v '^#' "$tmp" | grep -v '^$' | tr 'A-Z' 'a-z' | gzip -9n > "$OUT/$2.txt.gz"
  echo "$2: $(zcat "$OUT/$2.txt.gz" | wc -l) domains, HaGeZi version $version"
  rm -f "$tmp"
}
fetch nsfw-onlydomains adult
fetch doh-vpn-proxy-bypass-onlydomains bypass
