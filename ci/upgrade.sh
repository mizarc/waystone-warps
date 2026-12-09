#!/usr/bin/env bash
# Usage: ci/upgrade.sh   Env: MC_VERSION, JAR (new jar), GH_TOKEN, REPO (owner/repo, default $GITHUB_REPOSITORY).
# Old release jar starts once and stops; the new jar replaces it and starts again. Config keys, backups and commands must survive.
set -u
MC="${MC_VERSION:?set MC_VERSION}"; NEW="$(realpath "${JAR:-$(ls build/libs/Waystones-*.jar | head -1)}")"; REPO="${REPO:-${GITHUB_REPOSITORY:?}}"; ROOT="$PWD"
RUN="$ROOT/run/upgrade"; mkdir -p "$RUN/old"; rm -rf "$RUN/old"/* "$RUN/plugins"; mkdir -p "$RUN/plugins"
# 1. newest published release jar (exit 78 = there is no release yet, nothing to upgrade from)
gh release download --repo "$REPO" --pattern 'Waystones-*.jar' --dir "$RUN/old" 2>/dev/null || { echo "::warning::no release jar to upgrade from"; exit 78; }
OLD=$(ls "$RUN/old"/Waystones-*.jar | head -1); echo "upgrading from $(basename "$OLD") to $(basename "$NEW")"
# 2. smoke.sh starts and stops one server (its run folder is only wiped at its own start), so reuse it for the old jar
start_stop() {  # $1 jar, $2 name
  JAR="$1" MC_VERSION="$MC" bash "$ROOT/ci/smoke.sh" paper "$2" || return 1
}
# smoke.sh wipes its run folder, so run it for the old jar, keep that folder as the base and start the new jar on top of it
start_stop "$OLD" upgrade-old || { echo "FAIL: the old release did not start cleanly"; exit 1; }
BASE="$ROOT/run/paper-upgrade-old"; cp "$BASE/plugins/Waystones/config.yml" "$RUN/config.old.yml"
cd "$BASE" || exit 1; rm -f plugins/Waystones-*.jar; cp "$NEW" plugins/
rm -f in; mkfifo in; exec 3<>in; FAIL=0
java -Xmx1G -Dterminal.jline=false -Dterminal.ansi=false -jar server.jar nogui <&3 > upgrade.log 2>&1 &
PID=$!; T=0
until grep -q "WaystoneWarps has been Enabled" upgrade.log; do
  kill -0 "$PID" 2>/dev/null || { echo "FAIL: new jar did not enable"; tail -40 upgrade.log; exit 1; }
  [ "$T" -ge 300 ] && { echo "FAIL: timeout"; kill "$PID"; exit 1; }; sleep 2; T=$((T + 2))
done
echo "ww waystones list CISmoke" >&3; sleep 3; echo "ww waystones status" >&3; sleep 3; echo stop >&3; wait "$PID"; exec 3>&-
# 3. checks
python3 - "$RUN/config.old.yml" plugins/Waystones/config.yml <<'PY' || FAIL=1
import re, sys
def keys(path):  # dotted paths of every key, by indentation (the config is plain two-space YAML)
    out, stack = set(), []
    for l in open(path, errors="ignore"):
        m = re.match(r"^( *)([A-Za-z0-9_.\-]+):", l)
        if not m or l.lstrip().startswith("#"): continue
        d = len(m.group(1)) // 2; stack = stack[:d] + [m.group(2)]; out.add(".".join(stack))
    return out
lost = sorted(keys(sys.argv[1]) - keys(sys.argv[2]))
for k in lost: print("LOST KEY:", k)
sys.exit(1 if lost else 0)
PY
ls plugins/Waystones/config.yml.backup-v* >/dev/null 2>&1 || {
  OV=$(sed -n 's/^config_version: *//p' "$RUN/config.old.yml"); NV=$(sed -n 's/^config_version: *//p' plugins/Waystones/config.yml)
  [ "$OV" = "$NV" ] || { echo "FAIL: config_version $OV -> $NV but no config.yml.backup-v* file"; FAIL=1; }; }
ls plugins/Waystones/backups/* >/dev/null 2>&1 || { echo "FAIL: no database backup file in plugins/Waystones/backups"; FAIL=1; }
grep -qE "\bERROR\b|Exception|Could not load|NoClassDefFoundError" upgrade.log && { echo "FAIL: problem lines after the upgrade:"; grep -E "\bERROR\b|Exception|Could not load|NoClassDefFoundError" upgrade.log | head -10; FAIL=1; }
grep -q "Unknown or incomplete command" upgrade.log && { echo "FAIL: ww waystones list is not a command"; FAIL=1; }
[ "$FAIL" = 0 ] && echo "upgrade OK" || echo "upgrade FAILED (logs in $BASE)"
exit "$FAIL"
