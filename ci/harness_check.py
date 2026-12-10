#!/usr/bin/env python3
"""Usage: ci/harness_check.py <server log> [Scenarios.kt]
Checks the CI-HARNESS lines the harness plugin (src/ciHarness) printed. Fails on: no PLAN, any FAIL, a planned id without PASS,
a PASS for an id that was not planned, a harness cleanup NOTE, no DONE (or numbers that differ from the lines), and, when Scenarios.kt
is given, a PLAN that differs from the scenarios declared there (a scenario silently dropped). Prints a markdown table, exits 1 on any problem."""
import re, sys

lines = open(sys.argv[1], errors="ignore").read().splitlines()
line_re = re.compile(r"CI-HARNESS (PLAN|PASS|FAIL|DONE|NOTE)\b:? ?(.*)$")
plan, passed, failed, done, notes = [], [], {}, [], []
for l in lines:
    m = line_re.search(l)
    if not m: continue
    kind, rest = m.group(1), m.group(2).strip()
    if kind == "PLAN": plan.append(rest)
    elif kind == "PASS": passed.append(rest)
    elif kind == "FAIL":
        head, _, why = rest.partition(":")
        failed[head.strip()] = why.strip() or rest
    elif kind == "DONE": done.append(rest)
    else: notes.append(rest)

problems = []
if len(plan) != 1: problems.append("expected exactly one CI-HARNESS PLAN line, found %d (did 'wwci run all' reach the plugin?)" % len(plan))
ids = plan[0].split() if plan else []
if ids == ["none"]: ids = []
for i in ids:
    if i in failed: problems.append("%s FAILED: %s" % (i, failed[i]))
    elif i not in passed: problems.append("%s was planned but never printed PASS" % i)
for i in passed:
    if i not in ids: problems.append("PASS for '%s' which was not in the PLAN" % i)
for i, why in failed.items():
    if i not in ids: problems.append("%s FAILED: %s" % (i, why))
for n in notes: problems.append("harness note: " + n)
if len(done) != 1: problems.append("expected exactly one CI-HARNESS DONE line, found %d" % len(done))
else:
    m = re.fullmatch(r"pass=(\d+) fail=(\d+)", done[0])
    if not m: problems.append("unreadable DONE line: " + done[0])
    elif int(m.group(1)) != len(passed) or int(m.group(2)) != len(failed):
        problems.append("DONE says %s but %d PASS and %d FAIL lines were printed" % (done[0], len(passed), len(failed)))
if len(sys.argv) > 2:
    declared = re.findall(r'Scenario\("([a-z0-9-]+)"', open(sys.argv[2], errors="ignore").read())
    if not declared: problems.append("no Scenario(\"id\", ...) found in " + sys.argv[2])
    elif ids and ids != declared: problems.append("PLAN %s differs from the scenarios in the source %s" % (ids, declared))

print("| scenario | result |\n|---|---|")
for i in ids: print("| %s | %s |" % (i, "**FAIL**: " + failed[i] if i in failed else ("ok" if i in passed else "**no PASS**")))
for p in problems: print("FAIL:", p)
sys.exit(1 if problems else 0)
