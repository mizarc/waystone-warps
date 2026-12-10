#!/usr/bin/env bash
# Usage: ci/smoke.sh <paper|folia> <plain|plugins|restart|mysql|oldconfig|baddb|oldjar|harness>
# Env: MC_VERSION (required), JAR (default build/libs/Waystones-*.jar), PLUGINS_DIR (extra jars, mode plugins),
#      MIN_OPTIONAL_PLUGINS (default 3, mode plugins), START_TIMEOUT / STOP_TIMEOUT (seconds),
#      CMD_QUIET (ticks of 0.1 s the log must stay quiet after a command, default 15), CMD_CAP (max ticks to wait per command, default 200),
#      ALLOWED_WARNINGS (default ci/smoke-allowed-warnings.txt).
#      oldconfig (H4): OLD_CONFIG (default ci/fixtures/config/config-1.5.0.yml) is copied in BEFORE the first start; OLD_DB (optional,
#        an old release's storage.sqlite) too. Checks: config_version rose to the jar's, config.yml.backup-v<old> equals the fixture,
#        no lost keys (ci/lostkeys.py), log says it migrated, the second start does not migrate again.
#      harness (H7): HARNESS_JAR (default build/ci/WaystonesCiHarness.jar, built by `gradlew ciHarnessJar`) goes into plugins/ next to the jar; after "Done (" the
#        console gets `wwci run all` and the log must show CI-HARNESS PASS for every planned scenario and CI-HARNESS DONE within HARNESS_CAP seconds
#        (default 360); ci/harness_check.py judges the lines. A missing harness jar is a FAIL (never 78).
#      oldjar: used by ci/upgrade.sh for a released jar: it only has to start and stop (no commands, no log check: its problems are not ours).
#      mysql / baddb (H5): DB_DRIVER (AUTO|MYSQL|MARIADB), DB_HOST (127.0.0.1). baddb = right server, WRONG password: the plugin must
#        refuse to start with one clear message while the server keeps running and stops cleanly.
# Starts a real server with the jar, runs the admin commands from the console, checks what each one printed, stops the server and
# fails on any plugin problem in the log (ERROR/exception, a WARN of ours that is not allow-listed, no clean disable line).
# Exit 78 = nothing to test against (no server build for this version).
set -u
SRV="${1:?paper|folia}"; MODE="${2:?plain|plugins|restart|mysql|oldconfig|baddb|oldjar|harness}"; MC="${MC_VERSION:?set MC_VERSION}"
ROOT="$PWD"; JAR="${JAR:-$(ls "$ROOT"/build/libs/Waystones-*.jar 2>/dev/null | head -1)}"; JAR="$(realpath "$JAR" 2>/dev/null)"; [ -f "$JAR" ] || { echo "FAIL: no plugin jar at ${JAR:-build/libs/Waystones-*.jar}"; exit 1; }; RUN="$ROOT/run/$SRV-$MODE"; CACHE="$ROOT/.cache/servers"
START_TIMEOUT="${START_TIMEOUT:-300}"; STOP_TIMEOUT="${STOP_TIMEOUT:-90}"
CMD_QUIET="${CMD_QUIET:-15}"; CMD_CAP="${CMD_CAP:-200}"; MIN_OPTIONAL_PLUGINS="${MIN_OPTIONAL_PLUGINS:-3}"
ALLOWED_WARNINGS="${ALLOWED_WARNINGS:-$ROOT/ci/smoke-allowed-warnings.txt}"
case "$MODE" in plain|plugins|restart|mysql|oldconfig|baddb|oldjar|harness) ;; *) echo "FAIL: unknown mode '$MODE'"; exit 1 ;; esac
BUNDLED_VERSION=""
HARNESS_CAP="${HARNESS_CAP:-360}"
if [ "$MODE" = harness ]; then
  HARNESS_JAR="$(realpath "${HARNESS_JAR:-$ROOT/build/ci/WaystonesCiHarness.jar}" 2>/dev/null)"
  [ -f "$HARNESS_JAR" ] || { echo "FAIL: no harness jar at ${HARNESS_JAR:-build/ci/WaystonesCiHarness.jar} (run ./gradlew ciHarnessJar)"; exit 1; }
fi
if [ "$MODE" = oldconfig ]; then
  OLD_CONFIG="$(realpath "${OLD_CONFIG:-$ROOT/ci/fixtures/config/config-1.5.0.yml}" 2>/dev/null)"
  [ -f "$OLD_CONFIG" ] || { echo "FAIL: no old config fixture (OLD_CONFIG=${OLD_CONFIG:-unset})"; exit 1; }
  if [ -n "${OLD_DB:-}" ]; then OLD_DB="$(realpath "$OLD_DB" 2>/dev/null)"; [ -f "$OLD_DB" ] || { echo "FAIL: OLD_DB not found"; exit 1; }; fi
  RUN="$ROOT/run/$SRV-oldconfig-$(basename "$OLD_CONFIG" .yml)"
  # The config_version the jar under test ships (read from the jar, not from the source tree)
  BUNDLED_VERSION=$(python3 -c 'import re, sys, zipfile; print(re.search(r"^config_version:\s*(\d+)", zipfile.ZipFile(sys.argv[1]).read("config.yml").decode(), re.M).group(1))' "$JAR" 2>/dev/null)
  [ -n "$BUNDLED_VERSION" ] || { echo "FAIL: could not read config_version from $JAR"; exit 1; }
fi
mkdir -p "$CACHE"; rm -rf "$RUN"; mkdir -p "$RUN/plugins"; cd "$RUN" || exit 1
SUMMARY="$RUN/summary.md"
note() { echo "$*" >> "$SUMMARY"; }

# Console command -> one substring its output must contain. Each text comes from en.properties (key in brackets); a missing
# substring fails the job and names the command. Paper's MessageFormat turns '' into ' in the player_unknown text, so only the tail is matched.
CMDS=(
  "ww reload|Config and language files reloaded."            # command.reload.success
  "ww waystones status|Waystones status"                      # status.title
  "ww waystones list CISmoke|has joined this server"          # command.waystones.player_unknown
  "ww waystones trash|No deleted waystones found."            # command.waystones.trash.none
  "ww invalids list|No invalid warps found."                  # command.invalids.no_invalid_warps
)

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
if [ "$MODE" = harness ]; then cp "$HARNESS_JAR" plugins/ || { echo "FAIL: could not copy $HARNESS_JAR into plugins/"; exit 1; }; fi
if [ "$MODE" = oldconfig ]; then   # an old install: its files are there before the plugin ever starts
  mkdir -p plugins/Waystones; cp "$OLD_CONFIG" plugins/Waystones/config.yml || { echo "FAIL: could not copy the fixture"; exit 1; }
  if [ -n "${OLD_DB:-}" ]; then cp "$OLD_DB" plugins/Waystones/storage.sqlite || { echo "FAIL: could not copy OLD_DB"; exit 1; }; fi
fi

# 2a. Send one console command through fd 3 and put what it printed in $OUT: wait until the log has grown, then stayed quiet
#     for CMD_QUIET ticks (0.1 s each), at most CMD_CAP ticks in total. $1 = log file, $2 = command
send_cmd() {
  local log="$1" before last now ticks=0 quiet=0
  before=$(wc -l < "$log"); last=$before
  echo "$2" >&3
  while [ "$ticks" -lt "$CMD_CAP" ]; do
    sleep 0.1; ticks=$((ticks + 1)); now=$(wc -l < "$log")
    if [ "$now" -gt "$before" ]; then
      if [ "$now" -eq "$last" ]; then quiet=$((quiet + 1)); else quiet=0; last=$now; fi
      [ "$quiet" -ge "$CMD_QUIET" ] && break
    fi
  done
  OUT=$(tail -n +"$((before + 1))" "$log")
}

# 2b. One run: start, wait for the enabled line and "Done", send commands, check their output, stop, check the disable line.
#     $1 = log file name, $2 = yes|no (send the commands)
run_once() {
  local log="$1" cmds="${2:-yes}" bad=0; rm -f in; mkfifo in; exec 3<>in   # fd 3 keeps the FIFO open so the server never sees EOF
  java -Xmx1G -Dterminal.jline=false -Dterminal.ansi=false -jar server.jar nogui <&3 > "$log" 2>&1 &
  local pid=$! t=0
  # Commands sent before "Done" are only run after the worlds are up, which would make the quiet detection give up too early
  until grep -q "WaystoneWarps has been Enabled" "$log" && grep -q 'Done (' "$log"; do
    kill -0 "$pid" 2>/dev/null || { echo "FAIL: server exited before the plugin enabled and the server finished starting ($log)"; tail -40 "$log"; exec 3>&-; return 1; }
    [ "$t" -ge "$START_TIMEOUT" ] && { echo "FAIL: no 'WaystoneWarps has been Enabled' + 'Done (' lines in ${START_TIMEOUT}s ($log)"; tail -40 "$log"; kill "$pid"; exec 3>&-; return 1; }
    sleep 2; t=$((t + 2))
  done
  if [ "$MODE" = harness ]; then
    local hc hrc hstart=$SECONDS
    echo "wwci run all" >&3; t=0
    until grep -q "CI-HARNESS DONE" "$log"; do
      kill -0 "$pid" 2>/dev/null || { echo "FAIL: server exited while the harness was running ($log)"; tail -40 "$log"; exec 3>&-; return 1; }
      [ "$t" -ge "$HARNESS_CAP" ] && { echo "FAIL: no 'CI-HARNESS DONE' line in ${HARNESS_CAP}s ($log)"; grep "CI-HARNESS" "$log" | tail -20; bad=1; break; }
      sleep 2; t=$((t + 2))
    done
    hc=$(python3 "$ROOT/ci/harness_check.py" "$log" "$ROOT/src/ciHarness/kotlin/dev/mizarc/waystonewarps/ci/scenarios/Scenarios.kt"); hrc=$?
    echo "$hc"; note ""; note "### Harness scenarios (took $((SECONDS - hstart))s)"; note ""; note "$hc"
    [ "$hrc" = 0 ] || bad=1
  elif [ "$cmds" = yes ]; then
    local spec c want
    for spec in "${CMDS[@]}"; do
      c="${spec%%|*}"; want="${spec#*|}"
      send_cmd "$log" "$c"
      if grep -qF -- "$want" <<< "$OUT"; then
        note "| $log | \`$c\` | \`$want\` | ok |"
      else
        echo "FAIL: '$c' ($log) did not print \"$want\". It printed:"; echo "${OUT:-<nothing>}" | tail -15
        note "| $log | \`$c\` | \`$want\` | **FAIL** |"; bad=1
      fi
    done
  fi
  echo "stop" >&3; t=0
  while kill -0 "$pid" 2>/dev/null; do
    [ "$t" -ge "$STOP_TIMEOUT" ] && { echo "FAIL: server did not stop ($log)"; kill -9 "$pid"; exec 3>&-; return 1; }
    sleep 2; t=$((t + 2))
  done
  wait "$pid"; local rc=$?; exec 3>&-
  [ "$rc" = 0 ] || { echo "FAIL: server exit code $rc ($log)"; return 1; }
  if grep -q "WaystoneWarps has been Disabled" "$log"; then note "| $log | clean stop | \`WaystoneWarps has been Disabled\` | ok |"
  else echo "FAIL: no clean disable line in $log"; note "| $log | clean stop | \`WaystoneWarps has been Disabled\` | **FAIL** |"; bad=1; fi
  return "$bad"
}

# 2c. H5 baddb: the server is fine, the database password is wrong. The plugin must stay off and say why once, the server must
#     keep running (reach "Done (") and stop cleanly. The "Enabled" line must NOT appear, the "Disabled" line must.
run_baddb() {   # $1 = log file
  local log="$1" bad=0 t=0; rm -f in; mkfifo in; exec 3<>in
  java -Xmx1G -Dterminal.jline=false -Dterminal.ansi=false -jar server.jar nogui <&3 > "$log" 2>&1 &
  local pid=$!
  until grep -q 'Done (' "$log"; do
    kill -0 "$pid" 2>/dev/null || { echo "FAIL: server exited when the plugin could not reach its database ($log)"; tail -40 "$log"; exec 3>&-; return 1; }
    [ "$t" -ge "$START_TIMEOUT" ] && { echo "FAIL: no 'Done (' line in ${START_TIMEOUT}s ($log)"; tail -40 "$log"; kill "$pid"; exec 3>&-; return 1; }
    sleep 2; t=$((t + 2))
  done
  sleep 2; echo "stop" >&3; t=0
  while kill -0 "$pid" 2>/dev/null; do
    [ "$t" -ge "$STOP_TIMEOUT" ] && { echo "FAIL: server did not stop ($log)"; kill -9 "$pid"; exec 3>&-; return 1; }
    sleep 2; t=$((t + 2))
  done
  wait "$pid"; local rc=$?; exec 3>&-
  [ "$rc" = 0 ] || { echo "FAIL: server exit code $rc ($log)"; bad=1; }
  python3 - "$log" "$BADDB_PASSWORD" "$ALLOWED_WARNINGS" <<'PY' || bad=1
import re, sys
lines = open(sys.argv[1], errors="ignore").read().splitlines(); pw = sys.argv[2]; ok = True
def fail(m):
    global ok; ok = False; print("FAIL:", m)
opened = [l for l in lines if "Failed to open the" in l]
if len(opened) != 1: fail("expected exactly ONE 'Failed to open the ... database' line, found %d" % len(opened))
elif not re.search(r"Failed to open the (MYSQL|MARIADB) database: Could not connect to the database", opened[0]):
    fail("the failure line does not say it could not connect: " + opened[0])
if any("WaystoneWarps has been Enabled" in l for l in lines): fail("the plugin says it is Enabled although the database is unreachable")
if not any("WaystoneWarps has been Disabled" in l for l in lines): fail("no 'WaystoneWarps has been Disabled' line (onDisable did not finish)")
if pw and any(pw in l for l in lines): fail("the database password appears in the log")
# Problem lines other than the one expected failure (its stack trace and cause chain are part of it)
expected = re.compile(r"Failed to open the|Could not connect to the database|Access denied|PoolInitializationException|Failed to initialize pool|"
                      r"SQLException|CommunicationsException|^Caused by:|HikariPool|MySQL|MariaDB|Connection refused", re.I)
frame = re.compile(r"^\s*(at |\.\.\. \d+ more)|^[\w.$]+(Exception|Error)\b")   # stack frames and the exception lines of the printed chain
strip = lambda l: re.sub(r"^(\[[^\]]*\][: ]*)+", "", l)   # drop the [time level]: and [STDERR] prefixes
problem = re.compile(r"\bERROR\b|Exception|Could not load|NoClassDefFoundError|Unknown or incomplete command")
for l in lines:
    if problem.search(l) and not expected.search(l) and not frame.search(strip(l)): fail("unexpected problem line: " + l)
ours = re.compile(r"Waystone|mizarc", re.I); allowed = []
try:
    for raw in open(sys.argv[3], errors="ignore"):
        raw = raw.strip()
        if raw and not raw.startswith("#"): allowed.append(re.compile(raw))
except OSError: pass
for l in lines:
    if re.search(r"\bWARN\b", l) and ours.search(l) and not expected.search(l) and not frame.search(strip(l)) and not any(a.search(l) for a in allowed): fail("UNEXPECTED WARN: " + l)
trace = any(re.search(r"^\s*at [\w.$/-]+\(", strip(l)) for l in lines)
print("NOTE: a stack trace is printed for the failed connection (WaystoneWarps.kt printStackTrace)" if trace else "NOTE: no stack trace in the log")
sys.exit(0 if ok else 1)
PY
  if [ "$bad" = 0 ]; then note "| $log | wrong DB password | one clear message, plugin Disabled, server stops cleanly | ok |"
  else note "| $log | wrong DB password | one clear message, plugin Disabled, server stops cleanly | **FAIL** |"; fi
  return "$bad"
}

# 2d. H4 oldconfig: what the first start of the new jar must have done to an old config.yml. $1 = log file of that start
check_oldconfig() {
  local cfg=plugins/Waystones/config.yml old new bad=0 name; name=$(basename "$OLD_CONFIG")
  old=$(sed -n 's/^config_version: *//p' "$OLD_CONFIG"); new=$(sed -n 's/^config_version: *//p' "$cfg")
  if ! [[ "$old" =~ ^[0-9]+$ ]]; then echo "FAIL: $name has no numeric config_version"; return 1; fi
  if [ "$new" = "$BUNDLED_VERSION" ] && [ "$new" -gt "$old" ]; then note "- $name: config_version $old -> $new: ok"
  else echo "FAIL: $name: config_version is '$new' after the start, expected $BUNDLED_VERSION (was $old)"; note "- $name: config_version $old -> '$new' (expected $BUNDLED_VERSION): **FAIL**"; bad=1; fi
  if [ -f "$cfg.backup-v$old" ] && cmp -s "$OLD_CONFIG" "$cfg.backup-v$old"; then note "- backup config.yml.backup-v$old equals the fixture: ok"
  else echo "FAIL: config.yml.backup-v$old is missing or differs from $name"; note "- backup config.yml.backup-v$old: **FAIL**"; bad=1; fi
  grep -q "config.yml updated from version $old to $BUNDLED_VERSION" "$1" || { echo "FAIL: $1 has no 'config.yml updated from version $old to $BUNDLED_VERSION' line"; bad=1; }
  if python3 "$ROOT/ci/lostkeys.py" "$OLD_CONFIG" "$cfg" "$ROOT/src/main/kotlin/dev/mizarc/waystonewarps/infrastructure/config/IntegrationConfigMigration.kt"; then note "- no lost config keys: ok"
  else note "- lost config keys: **FAIL**"; bad=1; fi
  if grep -qE '^(waystone_skins|bluemap|dynmap|squaremap|pl3xmap|bedrock):' "$cfg"; then echo "FAIL: a moved section is still at the top level of the new config.yml"; grep -nE '^(waystone_skins|bluemap|dynmap|squaremap|pl3xmap|bedrock):' "$cfg"; bad=1; fi
  return "$bad"
}
# The second start must find the file up to date: no new migration, still exactly one backup
check_oldconfig_again() {   # $1 = log file of the second start
  local n; n=$(ls plugins/Waystones/config.yml.backup-v* 2>/dev/null | wc -l)
  if grep -q "config.yml updated from version" "$1"; then echo "FAIL: the second start migrated config.yml again ($1)"; note "- second start does not migrate again: **FAIL**"; return 1; fi
  if [ "$n" != 1 ]; then echo "FAIL: $n config backups after the second start, expected 1"; note "- config backups after the second start: $n: **FAIL**"; return 1; fi
  note "- second start does not migrate again, one backup: ok"
}

# 3. Log check. Strict (no other plugins): any problem line fails. Otherwise only problems that mention Waystones nearby.
#    In every mode a WARN line that mentions Waystone/mizarc fails unless a regex in ci/smoke-allowed-warnings.txt matches it.
check_log() {
  if python3 - "$1" "$2" "$ALLOWED_WARNINGS" <<'PY'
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
# WARN lines of ours that nobody explained
allowed = []
try:
    for n, raw in enumerate(open(sys.argv[3], errors="ignore"), 1):
        raw = raw.strip()
        if not raw or raw.startswith("#"): continue
        try: allowed.append(re.compile(raw))
        except re.error as e:
            print("PROBLEM: %s line %d is not a valid regex: %s" % (sys.argv[3], n, e)); sys.exit(1)
except OSError:
    print("NOTE: no allow-list at %s, every WARN of ours counts" % sys.argv[3])
warn = re.compile(r"\bWARN\b")
def foreign_tag(l):   # "[time WARN]: [BlueMap] ..." belongs to BlueMap even if its text holds our folder name
    m = tag.match(l)
    return bool(m) and not ours.search(m.group(1))
unexplained = [l for l in lines if warn.search(l) and ours.search(l) and not foreign_tag(l) and not any(a.search(l) for a in allowed)]
for l in unexplained[:20]: print("UNEXPECTED WARN (fix it, or allow-list it in ci/smoke-allowed-warnings.txt with a comment):", l)
sys.exit(1 if hits or unexplained else 0)
PY
  then note "- \`$1\` log check ($2, WARN allow-list): ok"; else note "- \`$1\` log check ($2, WARN allow-list): **FAILED**"; return 1; fi
}

# 4. Mode plugins: which optional plugins were downloaded, which really enabled, which Waystones integrations hooked.
#    Fails below MIN_OPTIONAL_PLUGINS enabled. $1 = log file
optional_report() {
  python3 - "$1" "$MIN_OPTIONAL_PLUGINS" "${PLUGINS_DIR:-}" "$RUN/optional.md" <<'PY'
import glob, os, re, sys, zipfile
log = open(sys.argv[1], errors="ignore").read(); need = int(sys.argv[2]); pdir = sys.argv[3]
def plugin_name(path):
    try:
        z = zipfile.ZipFile(path)
        for f in ("paper-plugin.yml", "plugin.yml"):
            if f in z.namelist():
                m = re.search(r"^name:\s*['\"]?([^\s'\"]+)", z.read(f).decode("utf-8", "ignore"), re.M)
                if m: return m.group(1)
    except Exception: pass
    return None
out = ["### Optional plugins (mode plugins)", "", "| slug | download |", "|---|---|"]
man = os.path.join(pdir, "MANIFEST.txt") if pdir else ""
rows = [l.rstrip("\n").split("\t") for l in open(man)] if man and os.path.isfile(man) else []
out += ["| %s | %s |" % (r[0], r[1]) for r in rows if len(r) > 1] or ["| (no MANIFEST.txt) | - |"]
out += ["", "| jar | plugin name | enabled |", "|---|---|---|"]
enabled = 0
for jar in sorted(glob.glob("plugins/*.jar")):
    name = plugin_name(jar)
    if name in ("Waystones", "WaystoneWarps"): continue   # our own jar (plugin.yml name is rootProject.name)
    ok = bool(name) and re.search(r"Enabling " + re.escape(name) + r" v", log) is not None
    enabled += ok
    out.append("| %s | %s | %s |" % (os.path.basename(jar), name or "?", "yes" if ok else "NO"))
hooked = sorted(set(re.findall(r"\]: \[(?:Waystones|WaystoneWarps)\] (.+? detected; .+)", log)))
out += ["", "Waystones integrations that hooked:", ""] + (["- " + h for h in hooked] or ["- none"])
out += ["", "Optional plugins enabled: **%d** (minimum %d)" % (enabled, need)]
open(sys.argv[4], "w").write("\n".join(out) + "\n")
print("\n".join(out))
if enabled < need:
    print("FAIL: only %d optional plugin(s) enabled, MIN_OPTIONAL_PLUGINS is %d (see the table above: missed download or failed enable)" % (enabled, need)); sys.exit(1)
PY
}

note "## smoke $SRV / $MODE (Minecraft $MC)"; note ""
note "| log | check | expected | result |"; note "|---|---|---|---|"
FAIL=0; STRICT=strict; [ "$MODE" = plugins ] && STRICT=ours
BADDB_PASSWORD="wrong-password-ci"
CFG=plugins/Waystones/config.yml
# Point config.yml at the MySQL/MariaDB service (the CI service has root / "root"). $1 = password
use_mysql() {
  sed -i -e 's/^  type: SQLITE/  type: MYSQL/' \
    -e "/^  mysql:/,/^platform_replace_blocks/{s/^    host: .*/    host: ${DB_HOST:-127.0.0.1}/;s/^    database: .*/    database: waystones_test/;s/^    username: .*/    username: root/;s/^    password: .*/    password: \"$1\"/;s/^    driver: .*/    driver: ${DB_DRIVER:-AUTO}/}" "$CFG"
  grep -q "type: MYSQL" "$CFG" || { echo "FAIL: could not switch the config to MYSQL"; FAIL=1; }
}
if [ "$MODE" = mysql ] || [ "$MODE" = baddb ]; then
  run_once first.log no || FAIL=1                     # first start writes the default config
  if [ "$MODE" = baddb ]; then use_mysql "$BADDB_PASSWORD"; else use_mysql root; fi
  check_log first.log "$STRICT" || FAIL=1
fi
if [ "$MODE" = baddb ]; then
  run_baddb run1.log || FAIL=1
elif [ "$MODE" = oldjar ]; then
  run_once run1.log no || FAIL=1
else
  run_once run1.log yes || FAIL=1; check_log run1.log "$STRICT" || FAIL=1
  if [ "$MODE" = oldconfig ]; then check_oldconfig run1.log || FAIL=1; fi
fi
if [ "$MODE" = plugins ]; then
  optional_report run1.log || FAIL=1
  [ -f "$RUN/optional.md" ] && { echo; cat "$RUN/optional.md"; } >> "$SUMMARY"
fi
if [ "$MODE" = restart ] || [ "$MODE" = mysql ] || [ "$MODE" = oldconfig ]; then
  run_once run2.log yes || FAIL=1; check_log run2.log "$STRICT" || FAIL=1     # second start: data and migrations survive a restart
  if [ "$MODE" = oldconfig ]; then check_oldconfig_again run2.log || FAIL=1; fi
fi
[ "$FAIL" = 0 ] && note "" && note "**smoke $SRV/$MODE OK**" || { note ""; note "**smoke $SRV/$MODE FAILED**"; }
cat "$SUMMARY"; [ -n "${GITHUB_STEP_SUMMARY:-}" ] && cat "$SUMMARY" >> "$GITHUB_STEP_SUMMARY"
[ "$FAIL" = 0 ] && echo "smoke $SRV/$MODE OK" || echo "smoke $SRV/$MODE FAILED (logs in $RUN)"
exit "$FAIL"
