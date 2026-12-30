"""Normalize CraftEngine and upstream workbench recipes for the lexicon."""

import json
from collections import Counter, defaultdict
from pathlib import Path

from PIL import Image, ImageDraw
import yaml

from decorative_blocks import is_removed_block


NORMAL_APOTHECARY = "botania:apothecary_default"
WATER_BOTTLE = "minecraft:water_bottle"
CE_WORKBENCH_TYPES = {"shaped", "shapeless", "shaped_transform", "shapeless_transform"}
UPSTREAM_WORKBENCH_TYPES = {
    "minecraft:crafting_shaped",
    "minecraft:crafting_shapeless",
    "botania:armor_upgrade",
    "botania:mana_upgrade",
    "botania:mana_upgrade_shapeless",
    "botania:twig_wand",
}

# A static bitmap shows one member per tag. The legend retains the tag itself,
# so the example material never reads as the only ingredient the recipe accepts.
TAG_EXAMPLES = {
    "#botania:petals": "botania:pink_petal",
    "#botania:dreamwood_logs": "botania:dreamwood_log",
    "#botania:livingwood_logs": "botania:livingwood_log",
    "#botania:mundane_floating_flowers": "botania:white_floating_flower",
    "#minecraft:leaves": "minecraft:oak_leaves",
    "#minecraft:saplings": "minecraft:oak_sapling",
    "#minecraft:wool": "minecraft:white_wool",
    "#c:wooden_chests": "minecraft:chest",
    "#c:quartz_blocks": "minecraft:quartz_block",
    "#c:dyes": "minecraft:red_dye",
    "#minecraft:dyes": "minecraft:red_dye",
    "#c:glass_blocks": "minecraft:glass",
}
TAG_NAMES = {
    "#botania:livingwood_logs": "任意活木原木",
    "#botania:petals": "任意神秘花瓣",
    "#botania:mana_dusts": "任意魔力粉尘",
    "#botania:manasteel_ingots": "魔钢锭",
    "#botania:terrasteel_ingots": "泰拉钢锭",
    "#minecraft:wool": "任意羊毛",
    "#botania:dreamwood_logs": "任意梦之木原木",
    "#botania:dragonstone_gems": "龙石",
    "#botania:elementium_ingots": "源质钢锭",
    "#botania:mana_diamond_gems": "魔力钻石",
    "#botania:manasteel_blocks": "魔钢块",
    "#botania:mundane_floating_flowers": "任意浮空神秘花",
    "#botania:terrasteel_nuggets": "泰拉钢粒",
    "#minecraft:leaves": "任意树叶",
    "#minecraft:saplings": "任意树苗",
    "#c:wooden_chests": "任意木箱",
    "#c:quartz_blocks": "任意石英块",
    "#c:dyes": "任意染料",
    "#minecraft:dyes": "任意染料",
    "#c:glass_blocks": "任意玻璃方块",
}

TRANSFORM_NOTES = {
    "botania:carry_mana": "保留原物品中储存的魔力",
    "botania:carry_armor": "保留原护甲的附魔等数据",
    "botania:phantom_ink": "切换护甲穿戴时的可见状态",
    "botania:ancient_will": "为头盔附加对应的远古意志",
}


def options(node):
    """Return the distinct item IDs or tags accepted by one slot."""
    if isinstance(node, list):
        return tuple(dict.fromkeys(item for option in node for item in options(option)))
    if isinstance(node, str):
        return (node,)
    if "tag" in node:
        return ("#" + node["tag"].lstrip("#"),)
    return options(node.get("item") or node["id"])


def upstream_record(recipe):
    kind = recipe.get("type")
    if kind == "botania:gog_alternation":
        return upstream_record(recipe["base"])
    if kind == "botania:nbt_output_wrapper":
        return upstream_record(recipe["recipe"])
    if kind == "botania:laputa_shard_upgrade":
        # Datagen stores just the serializer; getIngredients and getResultItem
        # in LaputaShardUpgradeRecipe supply the two inputs and the result.
        return {
            "type": "minecraft:crafting_shapeless",
            "ingredients": ["botania:laputa_shard", "botania:life_essence"],
            "result": {"item": "botania:laputa_shard"},
        }
    if kind == "botania:water_bottle_matching_shaped":
        return {**recipe, "type": "minecraft:crafting_shaped",
                "key": {**recipe["key"], "B": WATER_BOTTLE}}
    return recipe


def normalize(recipe_id, recipe, *, server=False):
    raw = recipe if server else upstream_record(recipe)
    if raw.get("type") not in (CE_WORKBENCH_TYPES if server else UPSTREAM_WORKBENCH_TYPES):
        return None
    pattern = raw.get("pattern")
    ingredients = raw.get("ingredients")
    if pattern:
        key = raw.get("key") or ingredients
        if len(pattern) > 3 or any(len(row) > 3 for row in pattern):
            raise ValueError(f"{recipe_id}: invalid workbench pattern")
        slots = tuple(
            options(key[symbol]) if symbol != " " else ()
            for row in pattern for symbol in row.ljust(3)
        )
    elif ingredients:
        if isinstance(ingredients, dict):
            ingredients = ingredients.values()
        slots = tuple(options(item) for item in ingredients)
    else:
        return None
    result = raw.get("result") or raw.get("output")
    if result is None:
        return None
    if len(slots) > 9:
        raise ValueError(f"{recipe_id}: workbench has more than nine inputs")
    return {
        "id": recipe_id,
        "_server": server,
        "shaped": bool(pattern),
        "slots": slots,
        "result": options(result)[0],
        "count": int(result.get("count", 1)) if isinstance(result, dict) else 1,
        "notes": tuple(dict.fromkeys(TRANSFORM_NOTES[processor["type"]]
                                    for processor in recipe.get("transform-processors", ())
                                    if processor["type"] in TRANSFORM_NOTES)),
    }


def read_tags(configuration):
    members = defaultdict(list)
    for path in sorted((configuration / "items").glob("*.yml")):
        items = yaml.safe_load(path.read_text(encoding="utf-8")).get("items", {})
        for item_id, item in items.items():
            for tag in item.get("settings", {}).get("tags", []):
                members["#" + tag.lstrip("#")].append(item_id)
    return members


def load_recipes(root):
    """Load exact IDs for upstream book references and active CE recipes."""
    root = Path(root)
    sources = root / "build/recipes"
    index = {}

    def add(recipe_id, raw, *, server=False):
        record = normalize(recipe_id, raw, server=server)
        if record is not None:
            index[recipe_id] = record

    upstream = root / "build/upstream-pinned"
    roots = (
        ("botania", upstream / "Fabric/src/generated/resources/data/botania/recipes"),
        ("botania", upstream / "Xplat/src/generated/resources/data/botania/recipes"),
        ("gardenofglass", upstream / "garden_of_glass/data/gardenofglass/recipes"),
    )
    for namespace, folder in roots:
        for path in sorted(folder.rglob("*.json")):
            rel = path.relative_to(folder).with_suffix("")
            if len(rel.parts) == 1 or rel.parts[0] in {"conversions", "dynamic"}:
                add(f"{namespace}:{rel.as_posix()}", json.loads(path.read_text(encoding="utf-8")))
    for filename in ("vanilla_crafting.json", "conversions.json"):
        path = sources / filename
        if path.exists():
            for recipe in json.loads(path.read_text(encoding="utf-8")):
                add(recipe["id"], recipe)

    configuration = root / "pack/configuration"
    for path in sorted((configuration / "recipes").glob("*.yml")):
        for recipe_id, recipe in yaml.safe_load(path.read_text(encoding="utf-8"))["recipes"].items():
            add(recipe_id, recipe, server=True)

    # Show optional recipes in the flower entry without advertising them in the base catalog.
    from gen_floating_furniture import recipes as floating_recipes
    for recipe_id, raw in floating_recipes().items():
        add(recipe_id, raw, server=True)
        index[recipe_id].update(_server=False, optional=True)
    members = read_tags(configuration)
    examples = {tag: ids[0] for tag, ids in members.items() if ids}
    examples.update({tag: item for tag, item in TAG_EXAMPLES.items()
                     if tag not in members or item in members[tag]})
    for recipe in index.values():
        recipe["tag_examples"] = {
            tag: examples[tag] for slot in recipe["slots"] for tag in slot if tag in examples
        }
    return index


def page_recipes(page, recipe_index):
    """Resolve every workbench reference in Patchouli display order."""
    if page.get("heading") == "botania.page.shinyFlowers5":
        return [r for r in recipe_index.values() if r.get("optional")]
    multi = page.get("recipes") or ()
    if isinstance(multi, str):
        multi = (multi,)
    refs = (page.get("recipe") or page.get("recipe_id"), page.get("recipe2"), *multi)
    records = {}
    for recipe_id in filter(None, refs):
        if recipe_id.startswith("botania:apothecary_"):
            recipe_id = NORMAL_APOTHECARY
        if recipe_id not in recipe_index:
            raise KeyError(f"No workbench recipe data for {recipe_id}")
        recipe = recipe_index[recipe_id]
        if recipe["result"].endswith("_floating_flower") or any(
            "#botania:mundane_floating_flowers" in slot for slot in recipe["slots"]
        ):
            continue
        if is_removed_block(recipe["result"]) or any(
            any(is_removed_block(item) for item in slot) for slot in recipe["slots"]
        ):
            continue
        records[recipe["id"]] = recipe
    return list(records.values())


def legend(recipe, item_name):
    """Return a materials legend using the caller's name lookup."""
    counts = Counter(filter(None, recipe["slots"]))
    lines = []
    for accepted, count in counts.items():
        names = []
        for item in accepted:
            if item.startswith("#botania:petals/"):
                item = "botania:" + item.split("/", 1)[1] + "_petal"
            names.append("水瓶" if item == WATER_BOTTLE else TAG_NAMES.get(item) or item_name(item))
        lines.append(f"{'／'.join(names)} ×{count}")
    lines.append(f"→ {item_name(recipe['result'])} ×{recipe['count']}")
    return lines + list(recipe["notes"])


def display_item_id(item_id):
    if item_id.startswith("botania:apothecary_"):
        return NORMAL_APOTHECARY
    if item_id == WATER_BOTTLE:
        return "minecraft:potion"
    return item_id


def stack_number(pen, x, y, count):
    # Three-by-five numerals stay legible without system fonts.
    digits = (
        ("111", "101", "101", "101", "111"),
        ("010", "110", "010", "010", "111"),
        ("111", "001", "111", "100", "111"),
        ("111", "001", "111", "001", "111"),
        ("101", "101", "111", "001", "001"),
        ("111", "100", "111", "001", "111"),
        ("111", "100", "111", "101", "111"),
        ("111", "001", "001", "010", "010"),
        ("111", "101", "111", "101", "111"),
        ("111", "101", "111", "001", "111"),
    )
    value = str(count)
    left = x - 4 * len(value) + 1
    dots = [(left + char * 4 + col, y + row)
            for char, digit in enumerate(value) for row, bits in enumerate(digits[int(digit)])
            for col, bit in enumerate(bits) if bit == "1"]
    for px, py in dots:
        pen.rectangle((px - 1, py - 1, px + 1, py + 1), fill=(42, 31, 22, 255))
    pen.point(dots, fill=(255, 249, 226, 255))


def render(recipe, assets, sprite):
    """Draw the 100 by 62 workbench bitmap from 16 by 16 item sprites."""
    diagram = Image.new("RGBA", (100, 62))
    pen = ImageDraw.Draw(diagram)
    ink = (82, 66, 48, 145)
    for offset in (3, 22, 41, 60):
        pen.line((offset, 3, offset, 60), fill=ink)
        pen.line((3, offset, 60, offset), fill=ink)
    pen.rectangle((79, 22, 98, 41), outline=ink)
    arrow = (72, 57, 42, 255)
    pen.polygon([(64, 30), (69, 30), (69, 27), (75, 32),
                 (69, 37), (69, 34), (64, 34)], fill=arrow)
    if not recipe["shaped"]:
        # Crossing arrows mark the grid as order-independent.
        pen.line([(84, 7), (87, 7), (91, 12), (96, 12)], fill=arrow)
        pen.line([(84, 12), (87, 12), (91, 7), (96, 7)], fill=arrow)
        for y in (7, 12):
            pen.line([(94, y - 2), (96, y), (94, y + 2)], fill=arrow)

    for index, choices in enumerate(recipe["slots"]):
        if not choices:
            continue
        x, y = 5 + index % 3 * 19, 5 + index // 3 * 19
        item = choices[0]
        if item.startswith("#"):
            item = recipe["tag_examples"][item]
        diagram.alpha_composite(sprite(display_item_id(item)), (x, y))
        if len(choices) > 1 or choices[0].startswith("#"):
            pen.rectangle((x + 11, y + 12, x + 15, y + 16), fill=arrow)
            pen.line((x + 12, y + 14, x + 14, y + 14), fill=(255, 249, 226, 255))
            pen.point([(x + 13, y + 13), (x + 13, y + 15)], fill=(255, 249, 226, 255))

    diagram.alpha_composite(sprite(display_item_id(recipe["result"])), (81, 24))
    if recipe["count"] > 1:
        stack_number(pen, 96, 35, recipe["count"])
    return diagram
