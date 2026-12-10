#!/usr/bin/env bash
# Usage: ci/fetch_plugins.sh <plugins-dir> <mc-version>   Best-effort download of the optional plugins. A miss is a warning, never a failure.
# Writes <plugins-dir>/MANIFEST.txt, one line per slug: "<slug><TAB>got|missed<TAB><source>" (ci/smoke.sh prints it and checks how many really enabled).
set -u
DIR="${1:?dir}"; MC="${2:?minecraft version}"; mkdir -p "$DIR"
UA="Waystones-CI (github actions)"
MAN="$DIR/MANIFEST.txt"; : > "$MAN"
record() { printf '%s\t%s\t%s\n' "$1" "$2" "$3" >> "$MAN"; }
# Modrinth: newest file of a project for this game version (any paper-like loader); $1 slug
modrinth() {
  local url
  url=$(curl -fsSL -A "$UA" "https://api.modrinth.com/v2/project/$1/version?game_versions=%5B%22$MC%22%5D&loaders=%5B%22paper%22,%22spigot%22,%22bukkit%22%5D" \
    | python3 -c 'import sys,json; v=json.load(sys.stdin); print(v[0]["files"][0]["url"] if v else "")' 2>/dev/null)
  if [ -n "$url" ] && curl -fsSL -A "$UA" -o "$DIR/$1.jar" "$url"; then echo "got $1"; record "$1" got modrinth
  else rm -f "$DIR/$1.jar"; echo "::warning::could not fetch $1 for $MC"; record "$1" missed modrinth; fi
}
# Hangar (PaperMC): newest release PAPER download; $1 = slug
hangar() {
  local name="${1##*/}" ver; ver=$(curl -fsSL -A "$UA" "https://hangar.papermc.io/api/v1/projects/$name/latestrelease" 2>/dev/null)
  if [ -n "$ver" ] && curl -fsSL -A "$UA" -o "$DIR/$name.jar" "https://hangar.papermc.io/api/v1/projects/$name/versions/$ver/PAPER/download"; then
    echo "got $name"; record "$name" got hangar
  else rm -f "$DIR/$name.jar"; echo "::warning::could not fetch $name from Hangar"; record "$name" missed hangar; fi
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
echo "optional plugins: got $(grep -c '	got	' "$MAN") of $(wc -l < "$MAN")"
ls -l "$DIR"
