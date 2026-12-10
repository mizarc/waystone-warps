#!/usr/bin/env python3
"""Seeds the plugin's own storage.sqlite (created and migrated by a first server start) for ci/seeded.sh.

Usage: seed_db.py <storage.sqlite> <server run folder> [usercache.json to write]
Env: SEED_WARPS (50), SEED_DISCOVERIES (500), SEED_INVALID (1), SEED_OWNER (CISeedOwner), WORLD_UID (optional override).
Prints shell assignments (EXP_*) with what the plugin must report. Idempotent: every row it owns is derived from
fixed ids and is deleted before it is inserted again, so a second run leaves exactly the same data.
Table/column names come from infrastructure/persistence/migrations (SQLite, schema 13); a missing column fails here.
"""
import json, math, os, sqlite3, struct, sys, time, uuid
from datetime import datetime, timezone

NS = uuid.UUID("5e3d9c1a-7b2f-4c0e-9a51-c15eed000000")   # every seeded id is uuid5(NS, label)
SPAWN_WARP = (8, 200, 8)        # chunk 0,0: ci/seeded.sh forceloads it and checks the structure there
FAR_X, FAR_Z, STEP = 4096, 4096, 32   # the other waystones: one per chunk, never near spawn
SKIN, ICON = "SMOOTH_STONE", "LODESTONE"   # skins/default.yml key (default_waystone_skin) and the plugin's icon default

REQUIRED = {
    "warps": ["id", "playerId", "creationTime", "name", "worldId", "positionX", "positionY", "positionZ", "icon",
              "iconMeta", "block", "accessLevel", "groupId", "paidCost", "skinPaidCost"],
    "discoveries": ["warpId", "playerId", "discoveredTime", "lastVisitedTime", "isFavourite"],
    "whitelist": ["warpId", "playerId", "creationTime"],
    "warp_coowners": ["warpId", "playerId", "permissions"],
    "deleted_warps": ["id", "playerId", "creationTime", "name", "worldId", "positionX", "positionY", "positionZ", "icon",
                      "iconMeta", "block", "accessLevel", "groupId", "paidCost", "skinPaidCost", "deletedAt",
                      "deletedBy", "reason", "coOwners", "whitelist", "discoveries"],
    "warp_usage": ["warpId", "teleports", "lastUsed"],
    "player_usage": ["playerId", "teleports", "lastUsed"],
    "warp_player_usage": ["playerId", "warpId", "teleports"],
}


def sid(label):
    return str(uuid.uuid5(NS, label))


def offline_uuid(name):
    # UUID.nameUUIDFromBytes("OfflinePlayer:<name>"): an MD5 type-3 uuid, what an offline-mode server gives the player
    return str(uuid.UUID(bytes=_md5_v3(("OfflinePlayer:" + name).encode())))


def _md5_v3(data):
    import hashlib
    b = bytearray(hashlib.md5(data).digest())
    b[6] = (b[6] & 0x0F) | 0x30
    b[8] = (b[8] & 0x3F) | 0x80
    return bytes(b)


def world_uid(run):
    if os.environ.get("WORLD_UID"):
        return str(uuid.UUID(os.environ["WORLD_UID"]))
    found = []
    for root, _, files in os.walk(run):
        if "uid.dat" in files and "/plugins" not in root and "/.cache" not in root:
            found.append(os.path.join(root, "uid.dat"))
    # The overworld: the shortest path that is not a nether/end folder
    main = sorted((f for f in found if "nether" not in f and "the_end" not in f), key=len)
    if not main:
        sys.exit("FAIL: no overworld uid.dat under %s (found: %s); set WORLD_UID" % (run, found or "none"))
    raw = open(main[0], "rb").read()
    if len(raw) < 16:
        sys.exit("FAIL: %s is %d bytes, expected 16" % (main[0], len(raw)))
    most, least = struct.unpack(">qq", raw[:16])   # DataOutputStream.writeLong(most), writeLong(least)
    return str(uuid.UUID(int=((most & (2**64 - 1)) << 64) | (least & (2**64 - 1))))


def check_schema(db):
    for table, cols in REQUIRED.items():
        have = {r[1] for r in db.execute("PRAGMA table_info(%s)" % table)}
        if not have:
            sys.exit("FAIL: table %s missing (did the first start migrate the database?)" % table)
        missing = [c for c in cols if c not in have]
        if missing:
            sys.exit("FAIL: %s lacks %s: update ci/seed_db.py to the new schema" % (table, missing))


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    path, run = sys.argv[1], sys.argv[2]
    n_warps = int(os.environ.get("SEED_WARPS", "50"))
    n_disc = int(os.environ.get("SEED_DISCOVERIES", "500"))
    n_invalid = int(os.environ.get("SEED_INVALID", "1"))
    owner_name = os.environ.get("SEED_OWNER", "CISeedOwner")
    if n_warps < 1:
        sys.exit("FAIL: SEED_WARPS must be at least 1")
    world = world_uid(run)
    owner = offline_uuid(owner_name)
    now = datetime.now(timezone.utc).replace(microsecond=0)
    iso = now.strftime("%Y-%m-%dT%H:%M:%SZ")          # Instant.parse format
    now_ms = int(now.timestamp() * 1000)

    warps = []   # (id, worldId, x, y, z, name)
    for i in range(n_warps):
        x, y, z = SPAWN_WARP if i == 0 else (FAR_X + STEP * i + 8, 100, FAR_Z + 8)
        warps.append((sid("warp-%d" % i), world, x, y, z, "Seed %d" % i))
    invalid = [(sid("invalid-%d" % i), sid("missing-world"), 8, 100, 8 + 32 * i, "Seed lost %d" % i) for i in range(n_invalid)]
    trashed = sid("trashed-0")
    per_warp = math.ceil(n_disc / n_warps) if n_disc else 0
    players = [sid("player-%d" % p) for p in range(per_warp)]

    db = sqlite3.connect(path)
    check_schema(db)
    all_ids = [w[0] for w in warps + invalid] + [trashed]
    old = [sid("warp-%d" % i) for i in range(n_warps, n_warps + 1000)] + all_ids   # also clears a larger earlier seed
    with db:
        for table, col in [("warps", "id"), ("deleted_warps", "id"), ("discoveries", "warpId"), ("whitelist", "warpId"),
                           ("warp_coowners", "warpId"), ("warp_usage", "warpId"), ("warp_player_usage", "warpId")]:
            db.executemany("DELETE FROM %s WHERE %s=?" % (table, col), [(i,) for i in old])
        db.executemany("DELETE FROM player_usage WHERE playerId=?", [(p,) for p in [sid("player-%d" % i) for i in range(20)] + players + [owner]])

        db.executemany(
            "INSERT INTO warps (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, icon, "
            "iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            [(w[0], owner, iso, w[5], w[1], w[2], w[3], w[4], ICON, None, SKIN, "PUBLIC", None, None, None)
             for w in warps + invalid])
        disc = 0
        rows = []
        for w in warps:
            for p in players:
                if disc >= n_disc:
                    break
                rows.append((w[0], p, iso, iso, 1 if disc % 7 == 0 else 0))
                disc += 1
        db.executemany("INSERT INTO discoveries (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) "
                       "VALUES (?,?,?,?,?)", rows)
        extra = players[:3] or [sid("player-extra")]
        db.executemany("INSERT INTO whitelist (warpId, playerId, creationTime) VALUES (?,?,?)",
                       [(w[0], extra[0], iso) for w in warps[:5]])
        db.executemany("INSERT INTO warp_coowners (warpId, playerId, permissions) VALUES (?,?,?)",
                       [(w[0], extra[-1], 127) for w in warps[:5]])
        db.executemany("INSERT INTO warp_usage (warpId, teleports, lastUsed) VALUES (?,?,?)",
                       [(w[0], 10 + i, now_ms) for i, w in enumerate(warps)])
        usage_players = players[:20] or [owner]
        db.executemany("INSERT INTO player_usage (playerId, teleports, lastUsed) VALUES (?,?,?)",
                       [(p, 5, now_ms) for p in usage_players])
        db.executemany("INSERT INTO warp_player_usage (playerId, warpId, teleports) VALUES (?,?,?)",
                       [(p, warps[0][0], 5) for p in usage_players])
        # One trashed waystone, deleted just now (so trash expiry never purges it), carrying its archived rows
        archived = ",".join("%s:%d:%d:0" % (p, now_ms, now_ms) for p in players[:3])
        db.execute(
            "INSERT INTO deleted_warps (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, "
            "icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost, deletedAt, deletedBy, reason, "
            "coOwners, whitelist, discoveries) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            (trashed, owner, iso, "Seed trashed", world, FAR_X - 64, 100, FAR_Z - 64, ICON, None, SKIN, "PUBLIC",
             None, None, None, str(now_ms).zfill(13), None, "ADMIN_DELETE", "", "", archived))

    # Read back what is really in the file (also proves the counts after a second, idempotent run)
    q = lambda sql, args=(): db.execute(sql, args).fetchone()[0]
    marks = ",".join("?" * len(all_ids))
    got = {
        "EXP_WARPS": q("SELECT COUNT(*) FROM warps WHERE id IN (%s)" % marks, all_ids),
        "EXP_ALL_WARPS": q("SELECT COUNT(*) FROM warps"),
        "EXP_DISC": q("SELECT COUNT(*) FROM discoveries"),
        "EXP_TRASH": q("SELECT COUNT(*) FROM deleted_warps"),
        "EXP_OWNED": q("SELECT COUNT(*) FROM warps WHERE playerId=?", (owner,)),
        "EXP_INVALID": n_invalid,
        "EXP_USAGE_WARPS": q("SELECT COUNT(*) FROM warp_usage"),
        "EXP_USAGE_PLAYERS": q("SELECT COUNT(*) FROM player_usage"),
    }
    db.execute("PRAGMA wal_checkpoint(TRUNCATE)")
    db.close()
    if got["EXP_WARPS"] != n_warps + n_invalid or got["EXP_DISC"] < n_disc:
        sys.exit("FAIL: seeding wrote %s, wanted %d waystones and %d discoveries" % (got, n_warps + n_invalid, n_disc))

    if len(sys.argv) > 3:
        # The server's name cache, so `ww waystones list <owner>` (getOfflinePlayerIfCached) knows the owner
        json.dump([{"name": owner_name, "uuid": owner, "expiresOn": "2099-12-31 23:59:59 +0000"}],
                  open(sys.argv[3], "w"))
    print("WORLD_UID=%s" % world)
    print("SEED_OWNER=%s" % owner_name)
    print("SEED_SPAWN_X=%d SEED_SPAWN_Y=%d SEED_SPAWN_Z=%d" % SPAWN_WARP)
    # Waystones ci/seeded.sh crash may delete (never #0, the one at spawn), one per round
    print("CRASH_IDS=%s" % ",".join(w[0] for w in warps[1:11]))
    for k, v in got.items():
        print("%s=%d" % (k, v))


if __name__ == "__main__":
    main()
