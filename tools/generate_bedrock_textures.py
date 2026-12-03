#!/usr/bin/env python3
"""
Builds src/main/resources/bedrock_textures.tsv: Java item id -> Bedrock texture path (Geyser form button images).

Inputs (nothing here needs the network once downloaded):
  Mojang bedrock-samples (https://github.com/Mojang/bedrock-samples), resource_pack/:
      textures/item_texture.json, textures/terrain_texture.json, textures/texture_list.json, blocks.json
  GeyserMC mappings (https://github.com/GeyserMC/mappings): items.json

Usage:
  python3 tools/generate_bedrock_textures.py <samples_dir> <mappings_dir> [out.tsv]

Every emitted path is checked against the paths Mojang's index files list (EXTRA_KNOWN below covers the few vanilla
paths the indexes do not list), so a typo cannot ship. The index files do not say which texture belongs to which
item, so the Java -> Bedrock association comes from GeyserMC's bedrock_identifier plus the naming rules and overrides
in this file. Irregular names (bucket -> bucket_empty, golden_axe -> gold_axe) are why the rules exist.
Re-run it when a new Minecraft version changes the inputs, and read the "unmapped" and "approximated" lists it prints.
"""
import json
import os
import re
import sys


def load(path):
    text = open(path, encoding="utf-8").read()
    return json.loads(re.sub(r"^\s*//.*$", "", text, flags=re.M))  # the Mojang files start with a // comment


def find(root, name):
    for folder, _, files in os.walk(root):
        if name in files:
            return os.path.join(folder, name)
    sys.exit("missing %s under %s" % (name, root))


if len(sys.argv) < 3:
    sys.exit(__doc__)
SAMPLES, MAPPINGS = sys.argv[1], sys.argv[2]
OUT = sys.argv[3] if len(sys.argv) > 3 else "src/main/resources/bedrock_textures.tsv"

item_tex = load(find(SAMPLES, "item_texture.json"))["texture_data"]
terrain_tex = load(find(SAMPLES, "terrain_texture.json"))["texture_data"]
blocks = load(find(SAMPLES, "blocks.json"))
texture_list = load(find(SAMPLES, "texture_list.json"))
items = load(find(MAPPINGS, "items.json"))


def paths_of(entry):
    t = entry["textures"]
    if not isinstance(t, list):
        t = [t]
    return [x["path"] if isinstance(x, dict) else x for x in t]


item_paths = {p for e in item_tex.values() for p in paths_of(e)}
terrain_paths = {p for e in terrain_tex.values() for p in paths_of(e)} | set(texture_list)
EXTRA_KNOWN = {"textures/ui/icon_steve"}  # vanilla UI texture, in no index file; Geyser itself uses it for heads
known = item_paths | terrain_paths | EXTRA_KNOWN
item_by_name = {}  # textures/items/... files; some (villagebell) are only listed in terrain_texture.json
for p in sorted(p for p in known if p.startswith("textures/items/")):
    item_by_name.setdefault(p.rsplit("/", 1)[-1], p)

# --------------------------------------------------------------------------------------------------------------
# Rules for names that differ between Java and Bedrock (the value is a Bedrock texture file name, no folder).
# --------------------------------------------------------------------------------------------------------------
NAMED = {
    "beef": "beef_raw", "cooked_beef": "beef_cooked", "porkchop": "porkchop_raw", "cooked_porkchop": "porkchop_cooked",
    "chicken": "chicken_raw", "cooked_chicken": "chicken_cooked", "mutton": "mutton_raw", "cooked_mutton": "mutton_cooked",
    "rabbit": "rabbit_raw", "cooked_rabbit": "rabbit_cooked", "cod": "fish_raw", "cooked_cod": "fish_cooked",
    "salmon": "fish_salmon_raw", "cooked_salmon": "fish_salmon_cooked", "tropical_fish": "fish_clownfish_raw",
    "pufferfish": "fish_pufferfish_raw", "golden_apple": "apple_golden", "enchanted_golden_apple": "apple_golden",
    "golden_carrot": "carrot_golden", "melon_slice": "melon", "glistering_melon_slice": "melon_speckled",
    "popped_chorus_fruit": "chorus_fruit_popped", "poisonous_potato": "potato_poisonous", "baked_potato": "potato_baked",
    "fermented_spider_eye": "spider_eye_fermented", "wheat_seeds": "seeds_wheat", "melon_seeds": "seeds_melon",
    "pumpkin_seeds": "seeds_pumpkin", "beetroot_seeds": "seeds_beetroot", "sugar_cane": "reeds",
    "nether_brick": "netherbrick", "redstone": "redstone_dust", "lapis_lazuli": "dye_powder_blue",
    "cocoa_beans": "dye_powder_brown", "bone_meal": "dye_powder_white", "ink_sac": "dye_powder_black",
    "glow_ink_sac": "dye_powder_glow", "slime_ball": "slimeball", "compass": "compass_item", "clock": "clock_item",
    "recovery_compass": "recovery_compass_item", "bucket": "bucket_empty", "water_bucket": "bucket_water",
    "lava_bucket": "bucket_lava", "milk_bucket": "bucket_milk", "powder_snow_bucket": "bucket_powder_snow",
    "tadpole_bucket": "bucket_tadpole", "axolotl_bucket": "bucket_axolotl", "cod_bucket": "bucket_cod",
    "salmon_bucket": "bucket_salmon", "pufferfish_bucket": "bucket_pufferfish", "tropical_fish_bucket": "bucket_tropical",
    "sulfur_cube_bucket": "bucket_sulfur_cube", "book": "book_normal", "enchanted_book": "book_enchanted",
    "writable_book": "book_writable", "written_book": "book_written", "knowledge_book": "book_normal",
    "map": "map_empty", "filled_map": "map_filled", "minecart": "minecart_normal", "chest_minecart": "minecart_chest",
    "furnace_minecart": "minecart_furnace", "hopper_minecart": "minecart_hopper", "tnt_minecart": "minecart_tnt",
    "command_block_minecart": "minecart_command_block", "potion": "potion_bottle_drinkable",
    "splash_potion": "potion_bottle_splash", "lingering_potion": "potion_bottle_lingering",
    "glass_bottle": "potion_bottle_empty", "dragon_breath": "dragons_breath", "heart_of_the_sea": "heartofthesea_closed",
    "nautilus_shell": "nautilus", "totem_of_undying": "totem", "fire_charge": "fireball", "firework_rocket": "fireworks",
    "firework_star": "fireworks_charge", "bow": "bow_standby", "crossbow": "crossbow_standby",
    "fishing_rod": "fishing_rod_uncast", "turtle_scute": "turtle_shell_piece", "iron_chain": "chain",
    "iron_door": "door_iron", "oak_door": "door_wood", "spruce_door": "door_spruce", "birch_door": "door_birch",
    "jungle_door": "door_jungle", "acacia_door": "door_acacia", "dark_oak_door": "door_dark_oak", "oak_sign": "sign",
    "spruce_sign": "sign_spruce", "birch_sign": "sign_birch", "jungle_sign": "sign_jungle", "acacia_sign": "sign_acacia",
    "dark_oak_sign": "sign_darkoak", "crimson_sign": "crimson_sign_item", "warped_sign": "warped_sign_item",
    "bell": "villagebell",
}
EGG_ENTITY = {"magma_cube": "lava_slime", "mooshroom": "mushroomcow", "zombified_piglin": "pigzombie",
              "skeleton_horse": "skeletonhorse", "zombie_horse": "zombiehorse", "zombie_villager": "zombievillager",
              "elder_guardian": "elderguardian", "polar_bear": "polarbear", "tropical_fish": "tropicalfish"}
COLOUR = {"light_gray": "silver"}  # Bedrock still says "silver" for light gray


def candidates(n, b, is_block):
    c = [NAMED[n]] if n in NAMED else []
    c += [b] if is_block else [b, n]  # a block's Java name can match another item (melon block vs melon slice)
    m = re.fullmatch(r"(.+)_dye", n)
    if m:
        col = COLOUR.get(m.group(1), m.group(1))
        c += ["dye_powder_%s_new" % col, "dye_powder_%s" % col]
    m = re.fullmatch(r"(.+)_(boat|raft)", n)
    if m:
        c.append("%s_%s" % (m.group(2), m.group(1).replace("dark_oak", "darkoak")))
    m = re.fullmatch(r"(.+)_spawn_egg", n)
    if m:
        e = m.group(1)
        c += ["spawn_egg_" + e, "spawn_egg_" + e.replace("_", ""), "egg_" + e, "egg_" + EGG_ENTITY.get(e, e)]
    m = re.fullmatch(r"music_disc_(.+)", n)
    if m:
        c.append("record_" + m.group(1))
    m = re.fullmatch(r"(.+)_bundle", n)
    if m:
        c.append("bundle_" + m.group(1))
    m = re.fullmatch(r"(.+)_harness", n)
    if m:
        c.append("harness_" + m.group(1))
    m = re.fullmatch(r"(.+)_hanging_sign", n)
    if m:
        c.append("sign_%s_hanging" % m.group(1).replace("dark_oak", "darkoak"))
    m = re.fullmatch(r"(.+)_bed", n)
    if m:
        c.append("bed_" + COLOUR.get(m.group(1), m.group(1)))
    if n.endswith("_map"):
        c.append("map_filled")  # one generic map icon; the index has per-structure maps but Java's names differ
    if n.startswith("golden_"):
        c.append("gold_" + n[7:])
    if n.startswith("wooden_"):
        c.append("wood_" + n[7:])
    return c


def pick(lst, data):
    return lst[data] if data is not None and len(lst) > data else lst[0]


# Block icons use one face. Most read best from the top; these read better from another side.
FACE = {"bookshelf": "side", "tnt": "side", "dispenser": "south", "dropper": "south", "furnace": "south",
        "blast_furnace": "south", "smoker": "south", "observer": "south"}
FACE_ORDER = ("up", "side", "north", "south", "east", "west", "down")


def block_texture(key, data, java_name):
    entry = blocks.get(key)
    t = entry.get("textures") if entry else None
    if t is None:
        return None
    if isinstance(t, dict):
        want = FACE.get(java_name)
        face = want if want in t else next((f for f in FACE_ORDER if f in t), next(iter(t)))
        t = t[face]
    return pick(paths_of(terrain_tex[t]), data) if t in terrain_tex else None


# Hand-picked paths, checked against the index like everything else.
OVERRIDES = {
    "lodestone": "textures/blocks/lodestone_top",
    "piston": "textures/blocks/piston_top_normal",
    "sticky_piston": "textures/blocks/piston_top_sticky",
    "player_head": "textures/ui/icon_steve",
    "grass_block": "textures/blocks/grass_side",
    "shelf_mushroom": "textures/blocks/shelf_mushroom_small",
}
# Bedrock has no flat banner icon in the index; the same colour of wool at least shows the right colour.
APPROXIMATE = {}
for col in ("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan",
            "purple", "blue", "brown", "green", "red", "black"):
    APPROXIMATE["%s_banner" % col] = "textures/blocks/wool_colored_%s" % COLOUR.get(col, col)
# Nothing sensible exists for these (technical blocks, or mob heads which Bedrock only draws in 3D).
SKIP = {"air", "light", "test_block", "test_instance_block", "creeper_head", "dragon_head", "piglin_head",
        "skeleton_skull", "wither_skeleton_skull", "zombie_head"}


def resolve(n, v):
    b = v["bedrock_identifier"].split(":")[1]
    data = v.get("bedrock_data")
    if n in OVERRIDES:
        return OVERRIDES[n], "override"
    if n in APPROXIMATE:
        return APPROXIMATE[n], "approximate"
    for name in candidates(n, b, v.get("is_block", False)):  # a flat item icon wins over a block face (doors, signs, beds, cauldron...)
        if name in item_by_name:
            return item_by_name[name], "item"
    if b in item_tex:
        return pick(paths_of(item_tex[b]), data), "item"
    p = block_texture(b, data, n) or block_texture(n, data, n)
    if p:
        return p, "block"
    for k in (b, n):
        if k in terrain_tex:
            return pick(paths_of(terrain_tex[k]), data), "terrain"
        if "textures/blocks/" + k in known:
            return "textures/blocks/" + k, "direct"
    return None, None


table, how_count, unmapped, bad = {}, {}, [], []
for jid, v in items.items():
    n = jid.split(":", 1)[1]
    if n in SKIP:
        continue
    path, how = resolve(n, v)
    if path is None:
        unmapped.append(n)
    elif path not in known:
        bad.append((n, path))
    else:
        table[n] = path
        how_count[how] = how_count.get(how, 0) + 1

os.makedirs(os.path.dirname(os.path.abspath(OUT)), exist_ok=True)
with open(OUT, "w", encoding="utf-8", newline="\n") as f:
    f.write("# Generated by tools/generate_bedrock_textures.py. Do not edit by hand; change the script and re-run.\n")
    f.write("# Format: <java item id without namespace> TAB <Bedrock texture path>. Lines starting with # are ignored.\n")
    for n in sorted(table):
        f.write("%s\t%s\n" % (n, table[n]))

print("java items: %d  mapped: %d  %s" % (len(items), len(table), how_count))
print("unmapped (%d): %s" % (len(unmapped), ", ".join(unmapped)))
print("approximated (%d): %s" % (len(APPROXIMATE), ", ".join(sorted(APPROXIMATE))))
if bad:
    print("PATH NOT IN ANY INDEX (dropped):", bad)
    sys.exit(1)
