#!/usr/bin/env bash
# Usage: ci/smoke.sh <paper|folia> <plain|plugins|restart|mysql>   Env: MC_VERSION (required), JAR (default build/libs/Waystones-*.jar), PLUGINS_DIR (extra jars, mode plugins).
# Starts a real server with the jar, runs the admin commands from the console, stops it and fails on any plugin problem in the log.
set -u
SRV="${1:?paper|folia}"; MODE="${2:?plain|plugins|restart|mysql}"; MC="${MC_VERSION:?set MC_VERSION}"
ROOT="$PWD"; JAR="${JAR:-$(ls "$ROOT"/build/libs/Waystones-*.jar | head -1)}"; JAR="$(realpath "$JAR")"; [ -f "$JAR" ] || { echo "FAIL: no plugin jar at $JAR"; exit 1; }; RUN="$ROOT/run/$SRV-$MODE"; CACHE="$ROOT/.cache/servers"
START_TIMEOUT="${START_TIMEOUT:-300}"; STOP_TIMEOUT="${STOP_TIMEOUT:-90}"
mkdir -p "$CACHE"; rm -rf "$RUN"; mkdir -p "$RUN/plugins"; cd "$RUN" || exit 1

# 1. Server jar from the Paper fill API (newest build of this version; exit 78 = no build exists)
SJAR="$CACHE/$SRV-$MC.jar"
if [ ! -s "$SJAR" ]; then
  URL=$(curl -fsSL -A "Waystones-CI" "https://fill.papermc.io/v3/projects/$SRV/versions/$MC/builds" | python3 -c '
import sys, json
b = json.load(sys.stdin)
b = [x for x in b if x.get("channel") in ("STABLE", "BETA", "ALPHA")]
print(b[0]["downloads"]["server:default"]["url"] if b else "")' 2>/dev/null)
  [ -n "${URL:-}" ] || { echo "::warning::no $SRV build for $MC"; exit 78; }
  curl -fsSL -A "Waystones-CI" -o "$SJAR" "$URL" || exit 78
fi
cp "$SJAR" server.jar
echo "eula=true" > eula.txt
printf 'online-mode=false\nserver-port=25565\nspawn-protection=0\ngenerate-structures=false\nview-distance=4\nsimulation-distance=4\n' > server.properties
cp "$JAR" plugins/ || { echo "FAIL: could not copy $JAR into plugins/"; exit 1; }
if [ "$MODE" = plugins ] && [ -d "${PLUGINS_DIR:-}" ]; then cp "$PLUGINS_DIR"/*.jar plugins/ 2>/dev/null; fi

# 2. One run: start, wait for the enabled line, send commands through a FIFO, stop. $1 = log file name
run_once() {
  local log="$1" cmds="${2:-yes}"; rm -f in; mkfifo in; exec 3<>in   # fd 3 keeps the FIFO open so the server never sees EOF
  java -Xmx1G -Dterminal.jline=false -Dterminal.ansi=false -jar server.jar nogui <&3 > "$log" 2>&1 &
  local pid=$! t=0
  until grep -q "WaystoneWarps has been Enabled" "$log"; do
    kill -0 "$pid" 2>/dev/null || { echo "FAIL: server exited before the plugin enabled"; tail -40 "$log"; exec 3>&-; return 1; }
    [ "$t" -ge "$START_TIMEOUT" ] && { echo "FAIL: no enabled line in ${START_TIMEOUT}s"; tail -40 "$log"; kill "$pid"; exec 3>&-; return 1; }
    sleep 2; t=$((t + 2))
  done
  if [ "$cmds" = yes ]; then
    for c in "ww reload" "ww waystones status" "ww waystones list CISmoke" "ww waystones trash" "ww invalids list"; do echo "$c" >&3; sleep 3; done
  fi
  echo "stop" >&3; t=0
  while kill -0 "$pid" 2>/dev/null; do
    [ "$t" -ge "$STOP_TIMEOUT" ] && { echo "FAIL: server did not stop"; kill -9 "$pid"; exec 3>&-; return 1; }
    sleep 2; t=$((t + 2))
  done
  wait "$pid"; local rc=$?; exec 3>&-
  [ "$rc" = 0 ] || { echo "FAIL: server exit code $rc"; return 1; }
}

# 3. Log check. Strict (no other plugins): any problem line fails. Otherwise only problems that mention Waystones nearby.
check_log() {
  python3 - "$1" "$2" <<'PY'
import re, sys
lines = open(sys.argv[1], errors="ignore").read().splitlines(); strict = sys.argv[2] == "strict"
bad = re.compile(r"\bERROR\b|Exception|Could not load|NoClassDefFoundError|Unknown or incomplete command")
ours = re.compile(r"Waystone|mizarc", re.I)
hits = [i for i, l in enumerate(lines) if bad.search(l)]
# A line tagged with another plugin ("[Plan] Failed to enable geolocation") is that plugin's own problem, unless the line itself mentions us
tag = re.compile(r"^\[[^\]]*\]: \[([^\]]+)\]")
def foreign(l):
    m = tag.match(l)
    return bool(m) and not ours.search(m.group(1)) and not ours.search(l)
if not strict: hits = [i for i in hits if not foreign(lines[i]) and any(ours.search(x) for x in lines[max(0, i - 3):i + 6])]
for i in hits[:20]: print("PROBLEM:", lines[i])
sys.exit(1 if hits else 0)
PY
}

FAIL=0; STRICT=strict; [ "$MODE" = plugins ] && STRICT=ours
if [ "$MODE" = mysql ]; then
  run_once first.log no || FAIL=1                     # first start writes the default config
  CFG=plugins/Waystones/config.yml
  sed -i -e 's/^  type: SQLITE/  type: MYSQL/' \
    -e '/^  mysql:/,/^platform_replace_blocks/{s/^    host: .*/    host: 127.0.0.1/;s/^    database: .*/    database: waystones_test/;s/^    username: .*/    username: root/;s/^    password: .*/    password: "root"/}' "$CFG"
  grep -q "type: MYSQL" "$CFG" || { echo "FAIL: could not switch the config to MYSQL"; FAIL=1; }
  check_log first.log "$STRICT" || FAIL=1
fi
run_once run1.log yes || FAIL=1; check_log run1.log "$STRICT" || FAIL=1
if [ "$MODE" = restart ] || [ "$MODE" = mysql ]; then
  run_once run2.log yes || FAIL=1; check_log run2.log "$STRICT" || FAIL=1     # second start: data and migrations survive a restart
  grep -q "WaystoneWarps has been Disabled" run1.log || { echo "FAIL: no clean disable line in run1"; FAIL=1; }
fi
[ "$FAIL" = 0 ] && echo "smoke $SRV/$MODE OK" || echo "smoke $SRV/$MODE FAILED (logs in $RUN)"
exit "$FAIL"
