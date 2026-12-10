#!/usr/bin/env python3
"""Builds ONE diagnosis report from every artifact of a workflow run (Extended checks, Nightly).

Usage: collect_diagnosis.py <downloaded artifacts dir> <out dir> [title]
Env:   NEEDS_JSON = toJSON(needs) of the workflow, for the job result table (optional)
Writes <out>/diagnosis.md (also fits $GITHUB_STEP_SUMMARY) and <out>/raw/ (every file, so nothing is lost).
Reads: step logs (diag/*.log, the script output with the real FAIL lines), summary.md, *.err, tree.txt, server logs,
       Gradle logs, JUnit XML (failed tests), PIT output. It only reads text; a file it cannot parse is listed, never fatal.
"""
import json, os, re, shutil, sys, xml.etree.ElementTree as ET

PROBLEM = re.compile(r"\bERROR\b|Exception|Caused by|OutOfMemoryError|^FAIL|FAIL:|UNEXPECTED WARN|PROBLEM:|SEVERE|Could not", re.M)
GRADLE_HIT = re.compile(r"FAILED|What went wrong|Could not|error:|^e: |Execution failed|Timeout|OutOfMemory|MutationAnalysis|PIT |Exception", re.I)
CAP = 12_000


def read(path):
    try:
        return open(path, errors="ignore").read()
    except OSError as e:
        return "(unreadable: %s)" % e


def clip(text, cap=CAP):
    return text if len(text) <= cap else text[:cap // 2] + "\n... (cut) ...\n" + text[-cap // 2:]


def block(text, lang=""):
    return "```%s\n%s\n```\n" % (lang, text.rstrip("\n").replace("```", "'''"))


def problems(text, limit=15):
    out = []
    for line in text.splitlines():
        if PROBLEM.search(line):
            out.append(line[:300])
            if len(out) >= limit:
                break
    return out


def failed_tests(path):
    out = []
    try:
        for case in ET.parse(path).getroot().iter("testcase"):
            for kind in ("failure", "error"):
                node = case.find(kind)
                if node is not None:
                    detail = (node.get("message") or "") + "\n" + "\n".join((node.text or "").splitlines()[:25])
                    out.append("%s.%s\n%s" % (case.get("classname"), case.get("name"), detail.strip()))
    except (ET.ParseError, OSError):
        pass
    return out


def section(art, root):
    files = []
    for d, _, names in os.walk(root):
        for n in sorted(names):
            files.append(os.path.join(d, n))
    rel = lambda f: os.path.relpath(f, root)
    body, status = [], "no step log"
    for f in files:
        r = rel(f)
        if r.endswith(".jar"):
            continue
        text = None
        base = os.path.basename(f)
        if ("/diag/" in "/" + r and "gradle" not in base) or base.startswith("step"):
            text = read(f)
            bad = [l for l in text.splitlines() if re.match(r"^FAIL|.*\bFAILED\b|^::error", l)]
            status = "FAILED" if bad else ("ok" if status == "no step log" else status)
            body.append("**%s** (script output; failing lines first)\n" % r)
            if bad:
                body.append(block("\n".join(bad[:25])))
            body.append(block(clip("\n".join(text.splitlines()[-60:]), 6000)))
        elif base == "summary.md":
            text = read(f)
            if "**FAIL" in text or "FAILED" in text:
                status = "FAILED"
            elif status == "no step log":
                status = "ok"
            text = re.sub(r"^#+ ", "", text, flags=re.M)   # keep the report's own headings the only ones
            body.append("**%s**\n\n%s\n" % (r, clip(text, 4000)))
        elif base.endswith(".err") or base == "tree.txt":
            body.append("**%s**\n" % r + block(clip(read(f), 4000)))
        elif base.endswith(".xml") and "test-results" in r:
            for t in failed_tests(f):
                status = "FAILED"
                body.append("**failed test** `%s`\n" % r + block(clip(t, 3000)))
        elif base.endswith(".log"):
            text = read(f)
            if "gradle" in base or "pit" in base:
                hits = [l[:300] for l in text.splitlines() if GRADLE_HIT.search(l)][:40]
                if "BUILD FAILED" in text:
                    status = "FAILED"
                elif "BUILD SUCCESSFUL" in text and status == "no step log":
                    status = "ok"
                if hits:
                    body.append("**%s** (Gradle lines that matter)\n" % r + block("\n".join(hits)))
                body.append("**%s** (last 50 lines)\n" % r + block(clip("\n".join(text.splitlines()[-50:]), 5000)))
            else:
                hits = problems(text)
                if hits:
                    body.append("**%s** (problem lines)\n" % r + block("\n".join(hits)))
        elif base == "mutations.xml":
            text = read(f)
            body.append("**%s**: %d mutations, %d SURVIVED, %d KILLED, %d NO_COVERAGE\n" % (
                r, text.count("<mutation "), text.count('status="SURVIVED"'), text.count('status="KILLED"'), text.count('status="NO_COVERAGE"')))
    if not any(not r.endswith(".jar") for r in map(rel, files)):
        body.append("(artifact is empty)\n")
    elif not body:
        body.append("(no problem lines found in the logs; the cause is in the step log or the job never got this far)\n")
    return status, "\n".join(body)


def main():
    src, out = sys.argv[1], sys.argv[2]
    title = sys.argv[3] if len(sys.argv) > 3 else "Diagnosis"
    os.makedirs(out, exist_ok=True)
    raw = os.path.join(out, "raw")
    if os.path.isdir(src):
        shutil.copytree(src, raw, dirs_exist_ok=True, ignore=shutil.ignore_patterns("*.jar"))
    lines = ["# %s\n" % title]
    try:
        needs = json.loads(os.environ.get("NEEDS_JSON", "{}"))
        lines.append("| job | result |\n|---|---|")
        for job, info in needs.items():
            lines.append("| %s | %s |" % (job, info.get("result")))
        lines.append("")
    except ValueError:
        pass
    arts = sorted(d for d in os.listdir(raw)) if os.path.isdir(raw) else []
    parts, table = [], ["| artifact | verdict |", "|---|---|"]
    for art in arts:
        status, text = section(art, os.path.join(raw, art))
        table.append("| %s | %s |" % (art, status))
        parts.append("## %s  [%s]\n\n%s" % (art, status, text))
    if not arts:
        lines.append("**No artifacts were downloaded**: every job died before uploading. Read the job logs on the run page.\n")
    lines += table + [""]
    lines.append("Raw logs of every job are in the `raw/` folder of this artifact. 'no step log' = that artifact has no script output.\n")
    report = "\n".join(lines) + "\n" + "\n".join(parts)
    open(os.path.join(out, "diagnosis.md"), "w").write(report)
    print("diagnosis: %d artifacts, %d bytes" % (len(arts), len(report)))


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    main()
