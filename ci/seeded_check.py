#!/usr/bin/env python3
"""Helpers for ci/seeded.sh (kept apart so they can be dry-run against fake logs).

  seeded_check.py msg <en.properties> <key> [arg ...]   the console text of a lang key; an arg %CUT ends the text there
  seeded_check.py log <log> [allowed-warnings file]     strict problem check plus the WARN check; exit 1 on a hit
  seeded_check.py done <log>                            the seconds of the server's own "Done (12.3s)!" line
  seeded_check.py parse <en.properties> <key> <file>     the {n} values of the last line in <file> that matches the key
  seeded_check.py crashdb <storage.sqlite> <id> <total>  integrity ok, <id> in exactly one of warps / deleted_warps,
                                                        live + trash == <total>; prints live|trash
"""
import re, sys


def msg(props, key, args):
    text = None
    for line in open(props, encoding="utf-8"):
        if line.startswith(key + "="):
            text = line[len(key) + 1:].rstrip("\n")
            break
    if text is None:
        sys.exit("FAIL: lang key %s not in %s (renamed? update ci/seeded.sh)" % (key, props))
    text = text.encode("latin-1", "backslashreplace").decode("unicode_escape") if "\\u" in text else text
    out = text
    for i, a in enumerate(args):
        token = "{%d}" % i
        if a == "%CUT":
            out = out.split(token, 1)[0]
            break
        out = out.replace(token, a)
    if args and "{" in text:
        out = out.replace("''", "'")   # MessageFormat: strings with args write an apostrophe as ''
    print(out)


def lang(props, key):
    for line in open(props, encoding="utf-8"):
        if line.startswith(key + "="):
            return line[len(key) + 1:].rstrip("\n")
    sys.exit("FAIL: lang key %s not in %s (renamed? update ci/seeded.sh)" % (key, props))


def parse(props, key, path):
    text = lang(props, key).replace("''", "'")
    parts = re.split(r"(\{\d+\})", text)
    rx = "".join("(.*?)" if re.fullmatch(r"\{\d+\}", p) else re.escape(p) for p in parts)
    found = None
    for l in open(path, errors="ignore"):
        m = re.search(rx + "$", l.rstrip("\n"))
        found = m or found
    if not found:
        sys.exit("FAIL: no line matching %s in %s" % (key, path))
    print(" ".join(g.strip() for g in found.groups()))


def crashdb(path, wid, total):
    import sqlite3
    db = sqlite3.connect("file:%s?mode=ro" % path, uri=True)
    ok = db.execute("PRAGMA integrity_check").fetchone()[0]
    live = db.execute("SELECT COUNT(*) FROM warps WHERE id=?", (wid,)).fetchone()[0]
    trash = db.execute("SELECT COUNT(*) FROM deleted_warps WHERE id=?", (wid,)).fetchone()[0]
    all_live = db.execute("SELECT COUNT(*) FROM warps").fetchone()[0]
    all_trash = db.execute("SELECT COUNT(*) FROM deleted_warps").fetchone()[0]
    db.close()
    problems = []
    if ok != "ok":
        problems.append("integrity_check says %s" % ok)
    if live + trash != 1:
        problems.append("%s is live %d times and in the trash %d times (must be exactly one place)" % (wid, live, trash))
    if all_live + all_trash != int(total):
        problems.append("live %d + trash %d != %s" % (all_live, all_trash, total))
    for p in problems:
        print("FAIL: database: " + p)
    if not problems:
        print("live" if live else "trash")
    return 1 if problems else 0


BAD = re.compile(r"\bERROR\b|Exception|Could not load|NoClassDefFoundError|Unknown or incomplete command")
WARN = re.compile(r"\bWARN\b")
OURS = re.compile(r"Waystone|mizarc", re.I)


def log(path, allow_file=None):
    lines = open(path, errors="ignore").read().splitlines()
    allowed = []
    if allow_file:
        try:
            for raw in open(allow_file, encoding="utf-8"):
                raw = raw.strip()
                if raw and not raw.startswith("#"):
                    allowed.append(re.compile(raw))
        except FileNotFoundError:
            pass
    hits = [("PROBLEM", l) for l in lines if BAD.search(l)]
    hits += [("UNEXPECTED WARN", l) for l in lines
             if WARN.search(l) and OURS.search(l) and not any(a.search(l) for a in allowed)]
    for kind, l in hits[:25]:
        print("%s: %s" % (kind, l))
    return 1 if hits else 0


def done(path):
    m = None
    for l in open(path, errors="ignore"):
        m = re.search(r"Done \(([0-9.]+)s\)!", l) or m
    print(m.group(1) if m else "")


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    cmd = sys.argv[1]
    if cmd == "msg":
        msg(sys.argv[2], sys.argv[3], sys.argv[4:])
    elif cmd == "log":
        sys.exit(log(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None))
    elif cmd == "parse":
        parse(sys.argv[2], sys.argv[3], sys.argv[4])
    elif cmd == "crashdb":
        sys.exit(crashdb(sys.argv[2], sys.argv[3], sys.argv[4]))
    elif cmd == "done":
        done(sys.argv[2])
    else:
        sys.exit(__doc__)
