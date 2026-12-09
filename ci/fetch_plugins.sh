#!/usr/bin/env bash
# Usage: ci/fetch_plugins.sh <plugins-dir> <mc-version>   Best-effort download of the optional plugins. A miss is a warning, never a failure.
set -u
DIR="${1:?dir}"; MC="${2:?minecraft version}"; mkdir -p "$DIR"
UA="Waystones-CI (github actions)"
# Modrinth: newest file of a project for this game version (any paper-like loader); $1 slug
modrinth() {
  local url
  url=$(curl -fsSL -A "$UA" "https://api.modrinth.com/v2/project/$1/version?game_versions=%5B%22$MC%22%5D&loaders=%5B%22paper%22,%22spigot%22,%22bukkit%22%5D" \
    | python3 -c 'import sys,json; v=json.load(sys.stdin); print(v[0]["files"][0]["url"] if v else "")' 2>/dev/null)
  [ -n "$url" ] && curl -fsSL -A "$UA" -o "$DIR/$1.jar" "$url" && echo "got $1" || echo "::warning::could not fetch $1 for $MC"
}
# Hangar (PaperMC): newest release PAPER download; $1 = slug
hangar() {
  local name="${1##*/}" ver; ver=$(curl -fsSL -A "$UA" "https://hangar.papermc.io/api/v1/projects/$name/latestrelease" 2>/dev/null)
  [ -n "$ver" ] && curl -fsSL -A "$UA" -o "$DIR/$name.jar" "https://hangar.papermc.io/api/v1/projects/$name/versions/$ver/PAPER/download" \
    && echo "got $name" || echo "::warning::could not fetch $name from Hangar"
}
modrinth vault       # Vault (VaultUnlocked)
hangar PlaceholderAPI
modrinth plan        # Plan
modrinth worldguard
modrinth worldedit
modrinth dynmap
modrinth squaremap
modrinth bluemap
modrinth pl3xmap
modrinth towny
ls -l "$DIR"
