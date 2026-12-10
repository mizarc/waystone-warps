#!/usr/bin/env python3
"""Config keys an upgrade lost (H4; shared by ci/upgrade.sh and ci/smoke.sh mode oldconfig).

  lostkeys.py <old config.yml> <new config.yml> [IntegrationConfigMigration.kt]

Every key of the OLD file (dotted path, by indentation: the config is plain two-space YAML) must still exist in the NEW file,
either at the same path or at the place a migration moved it to. Moves are read from the `"old" to "new"` pairs of
IntegrationConfigMigration.kt (config version 20: bluemap -> integrations.maps.bluemap, bedrock -> integrations.bedrock, ...), so
the list cannot drift from the plugin. `waystone_skins` is removed on purpose (config version 3, SkinPackMigration: it becomes a
skin pack file) and is not reported. Prints `LOST KEY: <path>` per key; exit 1 when there is one.
"""
import re, sys

# Used when the Kotlin source is not given or cannot be read (same list as IntegrationConfigMigration.MOVES)
DEFAULT_MOVES = [("bluemap", "integrations.maps.bluemap"), ("dynmap", "integrations.maps.dynmap"),
                 ("squaremap", "integrations.maps.squaremap"), ("pl3xmap", "integrations.maps.pl3xmap"),
                 ("bedrock", "integrations.bedrock")]
REMOVED_ON_PURPOSE = ("waystone_skins",)


def keys(path):
    out, stack = set(), []
    for line in open(path, errors="ignore"):
        m = re.match(r"^( *)([A-Za-z0-9_.\-]+):", line)
        if not m:
            continue
        depth = len(m.group(1)) // 2
        stack = stack[:depth] + [m.group(2)]
        out.add(".".join(stack))
    return out


def moves(kt):
    if kt:
        try:
            found = re.findall(r'"([A-Za-z0-9_]+)"\s+to\s+"([A-Za-z0-9_.]+)"', open(kt, errors="ignore").read())
            if found:
                return found
        except OSError:
            print("NOTE: %s not readable, using the built-in move list" % kt)
    return DEFAULT_MOVES


def lost(old_keys, new_keys, move_list):
    result = []
    for k in sorted(old_keys - new_keys):
        if any(k == r or k.startswith(r + ".") for r in REMOVED_ON_PURPOSE):
            continue
        moved = False
        for old, new in move_list:
            if k == old or k.startswith(old + "."):
                moved = True
                if (new + k[len(old):]) in new_keys or (k == old and any(n.startswith(new + ".") for n in new_keys)):
                    break
                result.append(k)
                break
        if not moved:
            result.append(k)
    return result


def main(argv):
    if len(argv) < 3:
        sys.exit(__doc__)
    old, new = keys(argv[1]), keys(argv[2])
    if not old:
        print("FAIL: no keys found in %s (not a YAML config?)" % argv[1])
        return 1
    missing = lost(old, new, moves(argv[3] if len(argv) > 3 else None))
    for k in missing:
        print("LOST KEY:", k)
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
