#!/usr/bin/env bash
# Usage: ci/gradle_retry.sh <gradle args...>   (e.g. ci/gradle_retry.sh test -PwwRepeat=50)
# Runs ./gradlew and runs it AGAIN (max 3 tries, 30 s / 60 s pause) only when the failure was fetching a dependency
# Set GRADLE_LOG=<file> to keep the whole output (every try, appended) for the diagnosis artifact.
# (Maven Central answers 429 Too Many Requests to shared GitHub runner IPs). A failed test or compile is never retried.
set -u -o pipefail
LOG="$(mktemp)"; TRIES=3
for ((i = 1; i <= TRIES; i++)); do
  ./gradlew "$@" 2>&1 | tee "$LOG"; rc=${PIPESTATUS[0]}
  [ -n "${GRADLE_LOG:-}" ] && { mkdir -p "$(dirname "$GRADLE_LOG")"; { echo "=== try $i (exit $rc) ==="; cat "$LOG"; } >> "$GRADLE_LOG"; }
  [ "$rc" = 0 ] && exit 0
  if [ "$i" -lt "$TRIES" ] && grep -qE "Received status code (429|5[0-9][0-9])|Could not (resolve|download|GET)|Read timed out|Connection (reset|timed out)|Premature end of Content-Length" "$LOG" \
     && ! grep -qE "^[A-Za-z0-9_.]+ > .* FAILED$|^e: file:|Compilation error" "$LOG"; then
    echo "::warning::gradle $* failed fetching dependencies (try $i of $TRIES); retrying in $((i * 30)) s"
    sleep $((i * 30)); continue
  fi
  exit "$rc"
done
