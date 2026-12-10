#!/usr/bin/env bash
# Usage: ci/seeded.sh <paper|folia> [normal|large|crash|soak]   (H2 + H3 + H6, docs/hardening/H2.md, H3.md, H6.md)
# Env: MC_VERSION (required), JAR (default build/libs/Waystones-*.jar), SEED_WARPS (50), SEED_DISCOVERIES (normal 500,
#      large 100000), SEED_INVALID (1), JAVA_XMX (normal 1G, large 768M), START_BUDGET (120 s), START_TIMEOUT, STOP_TIMEOUT,
#      crash only: CRASH_ROUNDS (5, max 10), CRASH_SEED (random; set it to replay the same kill delays).
#      soak only: SOAK_RELOADS (20), SOAK_THREAD_SLACK (10), SOAK_LINE_SLACK (2).
# soak: on the seeded DB, `ww reload` SOAK_RELOADS times in ONE server run; the status counts, the displays at the spawn waystone
#       and the thread count must be the same before and after, no reload may log more of our lines than the early ones (a
#       listener or task registered again on every reload logs again on every reload), strict log + WARN check, clean stop.
# crash: per round delete one seeded waystone from the console, kill -9 after 0..2 s, restart and check that it is in
#        exactly one of live / trash, live + trash is unchanged, the SQLite file is intact and a backup exists.
# Start once (plugin creates config + DB), stop, seed the DB with ci/seed_db.py, then start twice and check that the
# plugin reports exactly the seeded counts, builds the waystone in the forceloaded chunk 0,0 once, and logs nothing bad.
# Kept apart from ci/smoke.sh on purpose: the two scripts can change independently.
set -u
SRV="${1:?paper|folia}"; PROFILE="${2:-normal}"; MC="${MC_VERSION:?set MC_VERSION}"
case "$PROFILE" in
  normal|crash|soak) : "${SEED_DISCOVERIES:=500}"; : "${JAVA_XMX:=1G}" ;;
  large)  : "${SEED_DISCOVERIES:=100000}"; : "${JAVA_XMX:=768M}" ;;
  *) echo "FAIL: profile must be normal, large, crash or soak"; exit 1 ;;
esac
export SEED_DISCOVERIES SEED_WARPS="${SEED_WARPS:-50}" SEED_INVALID="${SEED_INVALID:-1}"
ROOT="$PWD"; JAR="${JAR:-$(ls "$ROOT"/build/libs/Waystones-*.jar 2>/dev/null | head -1)}"
[ -n "$JAR" ] && JAR="$(realpath "$JAR")"; [ -f "$JAR" ] || { echo "FAIL: no plugin jar at '$JAR'"; exit 1; }
CI="$(realpath "$ROOT/ci")"; LANG_EN="$(realpath "$ROOT/src/main/resources/lang/defaults/en.properties")"
ALLOW="$CI/smoke-allowed-warnings.txt"   # from H1; a missing file means an empty allow-list
RUN="$ROOT/run/$SRV-seeded-$PROFILE"; CACHE="$ROOT/.cache/servers"
START_TIMEOUT="${START_TIMEOUT:-300}"; STOP_TIMEOUT="${STOP_TIMEOUT:-90}"; START_BUDGET="${START_BUDGET:-120}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/null}"
mkdir -p "$CACHE"; rm -rf "$RUN"; mkdir -p "$RUN/plugins"; cd "$RUN" || exit 1

# 1. Server jar from the Paper fill API (same as ci/smoke.sh; exit 78 = no build exists)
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

FAIL=0; PID=""; LOG=""
fail() { echo "FAIL: $*"; FAIL=1; }

# 2. Server control. Commands go through the FIFO on fd 3 and only after the "Done (" line (see CLAUDE.md gotchas).
start_server() {
  LOG="$1"; rm -f in; mkfifo in; exec 3<>in
  local t0; t0=$(date +%s)
  java -Xmx"$JAVA_XMX" -XX:+ExitOnOutOfMemoryError -Dterminal.jline=false -Dterminal.ansi=false -jar server.jar nogui <&3 > "$LOG" 2>&1 &
  PID=$!; local t=0
  until grep -q "WaystoneWarps has been Enabled" "$LOG" && grep -q "Done (" "$LOG"; do
    kill -0 "$PID" 2>/dev/null || { fail "server exited before it was ready ($LOG)$(grep -q OutOfMemoryError "$LOG" && echo ": OUT OF MEMORY at -Xmx$JAVA_XMX, raise JAVA_XMX / large_heap")"; tail -40 "$LOG"; exec 3>&-; return 1; }
    [ "$t" -ge "$START_TIMEOUT" ] && { fail "not ready in ${START_TIMEOUT}s ($LOG)"; tail -40 "$LOG"; kill -9 "$PID"; exec 3>&-; return 1; }
    sleep 1; t=$((t + 1))
  done
  STARTUP=$(( $(date +%s) - t0 )); STARTUP_SERVER=$(python3 "$CI/seeded_check.py" "done" "$LOG")
  echo "$LOG: ready after ${STARTUP}s (server says ${STARTUP_SERVER:-?}s)"
}

# Send one command, wait until the log has grown and then stayed quiet ~1.5 s (cap 20 s), print the new lines
send_cmd() {
  local before; before=$(wc -l < "$LOG"); echo "$1" >&3
  local waited=0 quiet=0 last="$before" now
  while [ "$waited" -lt 40 ]; do
    sleep 0.5; waited=$((waited + 1)); now=$(wc -l < "$LOG")
    if [ "$now" -gt "$before" ] && [ "$now" = "$last" ]; then quiet=$((quiet + 1)); [ "$quiet" -ge 3 ] && break; else quiet=0; fi
    last="$now"
  done
  tail -n +"$((before + 1))" "$LOG"
}

stop_server() {
  echo "stop" >&3; local t=0
  while kill -0 "$PID" 2>/dev/null; do
    [ "$t" -ge "$STOP_TIMEOUT" ] && { fail "server did not stop ($LOG)"; kill -9 "$PID"; exec 3>&-; return 1; }
    sleep 1; t=$((t + 1))
  done
  wait "$PID"; local rc=$?; exec 3>&-
  [ "$rc" = 0 ] || fail "server exit code $rc ($LOG)"
  grep -q "WaystoneWarps has been Disabled" "$LOG" || fail "no clean disable line in $LOG"
  python3 "$CI/seeded_check.py" log "$LOG" "$ALLOW" || fail "problems in $LOG (strict + WARN check)"
}

msg() { python3 "$CI/seeded_check.py" msg "$LANG_EN" "$@"; }

# expect <output> <lang key> <args...>: the command output must hold the lang text (args filled in)
expect() {
  local out="$1" key="$2"; shift 2; local want; want=$(msg "$key" "$@") || { fail "lang key $key"; return; }
  printf '%s\n' "$out" | grep -qF -- "$want" || { fail "$key: expected '$want'"; printf '%s\n' "$out" | tail -8; }
}

ROUNDS=""
check_round() {   # $1 = label
  local out
  out=$(send_cmd "ww waystones status")
  expect "$out" status.counts "$EXP_ALL_WARPS" "$EXP_DISC" "$EXP_TRASH" %CUT
  expect "$out" status.usage "$EXP_USAGE_WARPS" "$EXP_USAGE_PLAYERS" %CUT
  out=$(send_cmd "ww waystones trash")
  expect "$out" command.waystones.trash.header "*" "$EXP_TRASH"
  out=$(send_cmd "ww invalids list")
  if [ "$EXP_INVALID" -gt 0 ]; then expect "$out" command.invalids.list.header "$EXP_INVALID"
  else expect "$out" command.invalids.no_invalid_warps; fi
  out=$(send_cmd "ww waystones list $SEED_OWNER")
  if printf '%s\n' "$out" | grep -qF -- "$(msg command.waystones.player_unknown "$SEED_OWNER")"; then
    echo "::warning::$1: the server did not read the seeded usercache.json, 'list' check skipped (status count still checked)"
  else
    expect "$out" command.waystones.list.header "$SEED_OWNER" "$EXP_OWNED"
  fi
  # The structure in the forceloaded chunk: Paper only (Folia console commands cannot select entities across regions)
  local built="skipped (Folia)"
  if [ "$SRV" = paper ]; then
    sleep 5   # displays spawn a few ticks after the chunk is set up; checked once, a failed execute logs red text
    out=$(send_cmd "execute if block $SEED_SPAWN_X $SEED_SPAWN_Y $SEED_SPAWN_Z minecraft:lodestone")
    printf '%s\n' "$out" | grep -q "Test passed" || fail "$1: no lodestone at the seeded spawn waystone"
    out=$(send_cmd "execute if entity @e[type=minecraft:block_display]")
    built=$(printf '%s\n' "$out" | grep -oE "[Cc]ount: [0-9]+" | tail -1 | tr 'C' 'c')   # Paper prints "Test passed. Count: 3"
    [ "$built" = "count: 3" ] || fail "$1: block displays ${built:-none}, expected exactly 3 (one waystone loaded)"
  fi
  [ "$STARTUP" -le "$START_BUDGET" ] || fail "$1: startup ${STARTUP}s is over START_BUDGET ${START_BUDGET}s"
  ROUNDS="$ROUNDS| $1 | ${STARTUP}s (server ${STARTUP_SERVER:-?}s) | $built |"$'\n'
}

# 3. First start: plugin writes config + migrates the DB; Paper forceloads chunk 0,0 (kept in the world data)
start_server first.log || { echo "seeded $SRV/$PROFILE FAILED"; exit 1; }
[ "$SRV" = paper ] && send_cmd "forceload add 0 0" > /dev/null
stop_server
DB=plugins/Waystones/storage.sqlite
[ -f "$DB" ] || { fail "no $DB after the first start"; exit 1; }

# 4. Seed twice: the second run must report the same (idempotent seeding)
seed_failed() {   # $1 = what failed; keep the reason and the folder layout in the artifact (seed*.err, tree.txt)
  fail "$1"; cat seed*.err 2> /dev/null
  find . -path ./libraries -prune -o -path ./plugins -prune -o -path ./versions -prune -o -path ./cache -prune -o -type f -print 2> /dev/null | head -80 > tree.txt; cat tree.txt
  exit 1
}
python3 "$CI/seed_db.py" "$DB" "$RUN" usercache.json > seed1.env 2> seed1.err || seed_failed "seeding"
python3 "$CI/seed_db.py" "$DB" "$RUN" usercache.json > seed.env 2> seed.err || seed_failed "second seeding"
diff -q seed1.env seed.env > /dev/null || { fail "seeding is not idempotent"; diff seed1.env seed.env; }
# shellcheck disable=SC1091
. ./seed.env; cat seed.env

# 5a. crash: SQLite only (MySQL DDL cannot roll back, CLAUDE.md), the database type stays the default SQLITE
if [ "$PROFILE" = crash ]; then
  ROUNDS_N="${CRASH_ROUNDS:-5}"; RANDOM="${CRASH_SEED:-$$}"; TOTAL=$((EXP_ALL_WARPS + EXP_TRASH))
  IFS=, read -r -a TARGETS <<< "$CRASH_IDS"
  [ "$ROUNDS_N" -le "${#TARGETS[@]}" ] || { fail "CRASH_ROUNDS $ROUNDS_N > ${#TARGETS[@]} seeded targets"; ROUNDS_N=${#TARGETS[@]}; }
  CROWS=""
  for ((r = 1; r <= ROUNDS_N; r++)); do
    id="${TARGETS[$((r - 1))]}"; ms=$((RANDOM % 2001))
    start_server "crash$r.log" || break
    echo "ww waystones delete $id" >&3
    sleep "$((ms / 1000)).$(printf '%03d' $((ms % 1000)))"
    kill -9 "$PID"; wait "$PID" 2>/dev/null; exec 3>&-
    start_server "recover$r.log" || break
    send_cmd "ww waystones status" > "status$r.txt"
    read -r live _ trash _ <<< "$(python3 "$CI/seeded_check.py" parse "$LANG_EN" status.counts "status$r.txt")"
    [ $((${live:-0} + ${trash:-0})) = "$TOTAL" ] || fail "round $r: plugin reports live ${live:-?} + trash ${trash:-?}, expected $TOTAL"
    stop_server
    where=$(python3 "$CI/seeded_check.py" crashdb "$DB" "$id" "$TOTAL") || { fail "round $r (kill after ${ms} ms)"; echo "$where"; where="BROKEN"; }
    find plugins/Waystones/backups -type f 2>/dev/null | grep -q . || fail "round $r: no file in plugins/Waystones/backups"
    echo "round $r: delete ${id:0:8}, kill -9 after ${ms} ms -> $where"
    CROWS="$CROWS| $r | ${id:0:8} | ${ms} ms | $where |"$'\n'
  done
  {
    echo "### Crash run: $SRV (seed ${CRASH_SEED:-$$}, rerun with CRASH_SEED to replay)"
    echo "| round | waystone | kill after | ended in |"; echo "|---|---|---|---|"; printf '%s' "$CROWS"
    echo; [ "$FAIL" = 0 ] && echo "Result: OK" || echo "Result: FAILED (logs in the artifact)"
  } >> "$SUMMARY"
  [ "$FAIL" = 0 ] && echo "crash $SRV OK" || echo "crash $SRV FAILED (logs in $RUN)"
  exit "$FAIL"
fi

# 5b. soak (H6): many reloads in one run. check_round before and after = status counts, trash, invalids, owner list and (Paper)
#     exactly 3 block displays at the spawn waystone, so a reload that doubled displays or lost rows fails there.
thread_count() {   # live JVM threads of the server, -1 when jcmd is missing
  local n; command -v jcmd > /dev/null || { echo -1; return; }
  n=$(jcmd "$PID" Thread.print 2> /dev/null | grep -c '^"'); if [ "${n:-0}" -gt 0 ]; then echo "$n"; else echo -1; fi
}
if [ "$PROFILE" = soak ]; then
  N="${SOAK_RELOADS:-20}"; TSLACK="${SOAK_THREAD_SLACK:-10}"; LSLACK="${SOAK_LINE_SLACK:-2}"
  [ "$N" -ge 5 ] || { fail "SOAK_RELOADS must be at least 5"; N=5; }
  start_server soak.log || { echo "soak $SRV FAILED"; exit 1; }
  check_round before
  threads_before=$(thread_count); counts=()
  for ((i = 1; i <= N; i++)); do
    out=$(send_cmd "ww reload")
    expect "$out" command.reload.success
    counts+=("$(printf '%s\n' "$out" | grep -ciE 'waystone|mizarc')")
  done
  check_round after
  threads_after=$(thread_count)
  # Lines of ours per reload. The first reload may log extra (first-time setup), so the baseline is the biggest of reloads 2-4
  base=0; for i in 1 2 3; do [ "${counts[$i]}" -gt "$base" ] && base="${counts[$i]}"; done
  growth=""; for ((i = 4; i < N; i++)); do [ "${counts[$i]}" -gt $((base + LSLACK)) ] && growth="$growth $((i + 1)):${counts[$i]}"; done
  [ -z "$growth" ] || fail "reloads log more lines of ours than the early ones (baseline $base, slack $LSLACK; reload:lines =$growth): something is registered again on every reload"
  if [ "$threads_before" -ge 0 ] && [ "$threads_after" -gt $((threads_before + TSLACK)) ]; then
    fail "thread count grew from $threads_before to $threads_after over $N reloads (slack $TSLACK)"
  fi
  stop_server
  {
    echo "### Reload soak: $SRV ($N reloads)"
    echo "Seeded: $EXP_ALL_WARPS waystones, $EXP_DISC discoveries, $EXP_TRASH trashed. Lines of ours per reload: ${counts[*]} (baseline $base, slack $LSLACK)."
    echo "Threads before / after: $threads_before / $threads_after (-1 = jcmd not available, check skipped; slack $TSLACK)."
    echo; echo "| run | startup | displays at spawn waystone |"; echo "|---|---|---|"; printf '%s' "$ROUNDS"
    echo; [ "$FAIL" = 0 ] && echo "Result: OK" || echo "Result: FAILED (logs in the artifact)"
  } >> "$SUMMARY"
  [ "$FAIL" = 0 ] && echo "soak $SRV OK" || echo "soak $SRV FAILED (logs in $RUN)"
  exit "$FAIL"
fi

# 5. Two seeded starts: counts after load, then again after a restart (no lost rows, no duplicate displays)
for r in run1 run2; do
  start_server "$r.log" || break
  check_round "$r"
  stop_server
done

{
  echo "### Seeded run: $SRV / $PROFILE"
  echo "Seeded: $EXP_ALL_WARPS waystones ($EXP_INVALID in a missing world), $EXP_DISC discoveries, $EXP_TRASH trashed,"
  echo "$EXP_USAGE_WARPS + $EXP_USAGE_PLAYERS usage rows. Heap $JAVA_XMX, budget ${START_BUDGET}s."
  echo; echo "| run | startup | displays at spawn waystone |"; echo "|---|---|---|"; printf '%s' "$ROUNDS"
  echo; [ "$FAIL" = 0 ] && echo "Result: OK" || echo "Result: FAILED (logs in the artifact)"
} >> "$SUMMARY"
[ "$FAIL" = 0 ] && echo "seeded $SRV/$PROFILE OK" || echo "seeded $SRV/$PROFILE FAILED (logs in $RUN)"
exit "$FAIL"
