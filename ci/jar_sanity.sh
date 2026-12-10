#!/usr/bin/env bash
# Usage: ci/jar_sanity.sh <jar> [expected-version]   Static checks of the shadow jar; prints every problem, exits 1 if any.
set -u
JAR="${1:?jar path}"; VER="${2:-$(sed -n 's/^projectVersion=//p' gradle.properties)}"
MAX_MB="${MAX_JAR_MB:-15}"   # size limit in MB; raise on purpose
BAD=0; fail() { echo "FAIL: $*"; BAD=1; }
LIST="$(mktemp)"; unzip -Z1 "$JAR" > "$LIST" || { echo "FAIL: not a zip"; exit 1; }
# size
SIZE=$(stat -c %s "$JAR"); [ "$SIZE" -le $((MAX_MB * 1048576)) ] || fail "jar is $SIZE bytes (> ${MAX_MB} MB)"
# plugin.yml inside carries the project version and name
PY="$(unzip -p "$JAR" plugin.yml)"
echo "$PY" | grep -qx "version: $VER" || fail "plugin.yml version is not $VER: $(echo "$PY" | grep '^version:')"
echo "$PY" | grep -qx "name: Waystones" || fail "plugin.yml name is not Waystones"
# our own classes are Java 25 (major 69); bytes 6-7 of the class file
MAIN=dev/mizarc/waystonewarps/WaystoneWarps.class
grep -qx "$MAIN" "$LIST" || fail "$MAIN missing"
MAJOR=$(unzip -p "$JAR" "$MAIN" | head -c 8 | od -An -tu1 | awk '{print $7*256+$8}')
[ "$MAJOR" = "69" ] || fail "class major version is $MAJOR, expected 69"
# relocated packages present, originals gone
has() { grep -q "^$1" "$LIST"; }
has dev/mizarc/waystonewarps/inventoryframework/ || fail "relocated inventoryframework missing"
has dev/mizarc/waystonewarps/libs/bstats/ || fail "relocated bstats missing"
for p in com/github/stefvanschie org/bstats; do has "$p/" && fail "original package $p is still in the jar"; done
# compileOnly dependencies must not be shaded
for p in com/sk89q me/clip de/bluecolored us/dynmap com/djrapitops org/geysermc net/milkbowl io/papermc org/bukkit; do
  has "$p/" && fail "compileOnly package $p found in the jar"
done
# the CI harness (src/ciHarness) must never ship
has dev/mizarc/waystonewarps/ci/ && fail "CI harness classes (dev/mizarc/waystonewarps/ci/) are in the release jar"
echo "$PY" | grep -q 'wwci' && fail "plugin.yml of the release jar declares the wwci harness command"
# bundled resources
for f in icons.yml config.yml overrides/platform_replace_blocks.yml; do grep -qx "$f" "$LIST" || fail "$f missing"; done
grep -q '^lang/defaults/.*\.properties$' "$LIST" || fail "lang/defaults/*.properties missing"
grep -q '^skins/.*\.yml$' "$LIST" || fail "skins/*.yml missing"
[ "$BAD" = 0 ] && echo "jar_sanity OK ($JAR, version $VER, $SIZE bytes)"
exit "$BAD"
