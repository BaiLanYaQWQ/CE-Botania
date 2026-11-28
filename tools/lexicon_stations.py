"""Load and draw the non-crafting recipes referenced by the Botania lexicon."""

from __future__ import annotations

import json
from pathlib import Path

from PIL import Image, ImageDraw

STATION_LABELS = {
    "botania:petal_apothecary": "花药台",
    "botania:runic_altar": "符文祭坛",
    "botania:mana_infusion": "魔力池",
    "botania:elven_trade": "精灵交易",
    "botania:elven_trade_lexicon": "精灵交易",
    "botania:pure_daisy": "白雏菊",
    "botania:state_copying_pure_daisy": "白雏菊",
    "botania:brew": "植物酿造台",
    "botania:terra_plate": "泰拉凝聚板",
    "minecraft:smelting": "熔炉",
}

_PAGE_TYPES = {
    "botania:petal_apothecary": {"botania:petal_apothecary"},
    "botania:runic_altar": {"botania:runic_altar"},
    "botania:mana_infusion": {"botania:mana_infusion"},
    "botania:elven_trade": {"botania:elven_trade", "botania:elven_trade_lexicon"},
    "botania:pure_daisy": {"botania:pure_daisy", "botania:state_copying_pure_daisy"},
    "botania:brew": {"botania:brew"},
    "botania:terrasteel": {"botania:terra_plate"},
    "smelting": {"minecraft:smelting"},
}

_STATION_ICONS = {
    "花药台": "botania:apothecary_default",
    "符文祭坛": "botania:runic_altar",
    "魔力池": "botania:mana_pool",
    "精灵交易": "botania:alfheim_portal",
    "白雏菊": "botania:pure_daisy",
    "植物酿造台": "botania:brewery",
    "泰拉凝聚板": "botania:terra_plate",
    "熔炉": "minecraft:furnace",
}

_EXTRACTED_STATIONS = ("mana_infusion", "petal_apothecary", "runic_altar", "elven_trade", "pure_daisy")

# Botanical Brewery costs and colors are registered in BotaniaBrews.java and the custom effect classes.
_BREWS = {
    "speed": (4000, 0x59B7FF),
    "strength": (4000, 0xEE3F3F),
    "haste": (4000, 0xF4A432),
    "healing": (6000, 0xFF5ECC),
    "jump_boost": (4000, 0x32F46D),
    "regen": (7000, 0xFD6488),
    "regen_weak": (9000, 0xFD6488),
    "resistance": (4000, 0xB44E17),
    "fire_resistance": (4000, 0xF86900),
    "water_breathing": (4000, 0x84A7CF),
    "invisibility": (8000, 0xAEAEAE),
    "night_vision": (4000, 0x7C4BEB),
    "absorption": (7000, 0xF2EB23),
    "allure": (2000, 0x0034E4),
    "soul_cross": (10000, 0x47453D),
    "feather_feet": (7000, 0x26ADFF),
    "emptiness": (30000, 0xFACFFF),
    "bloodthirst": (20000, 0xC30000),
    "overload": (12000, 0x232323),
    "clear": (4000, 0xFFFFFF),
}


def supports(recipe: dict) -> bool:
    return recipe.get("type") in STATION_LABELS


def load_station_recipes(root: Path) -> dict[str, dict]:
    """Index exact ids. Preserve upstream groups and show the actual runtime data when available."""
    extracted = root / "build" / "recipes"
    sources = root / "build" / "upstream-pinned"
    index = {}
    for station in (*_EXTRACTED_STATIONS, "vanilla_crafting"):
        path = extracted / f"{station}.json"
        if path.is_file():
            for recipe in json.loads(path.read_text(encoding="utf-8")):
                if supports(recipe):
                    index[recipe["id"]] = recipe

    for namespace, directory in (
        ("botania", sources / "Xplat/src/generated/resources/data/botania/recipes"),
        ("gardenofglass", sources / "garden_of_glass/data/gardenofglass/recipes"),
    ):
        for path in sorted(directory.rglob("*.json")):
            recipe = json.loads(path.read_text(encoding="utf-8"))
            if supports(recipe):
                recipe_id = f"{namespace}:{path.relative_to(directory).with_suffix('').as_posix()}"
                index[recipe_id] = dict(recipe, id=recipe_id)

    for recipe in index.values():
        # TerrasteelBehavior implements this recipe directly, outside RecipeBookLoader.
        recipe["_server"] = recipe["id"] == "botania:terra_plate/terrasteel_ingot"
        if recipe["type"] == "botania:brew":
            brew = recipe["brew"].split(":", 1)[-1]
            recipe["mana"], recipe["_brew_color"] = _BREWS[brew]
        if recipe["type"] == "botania:elven_trade_lexicon":
            # LexiconElvenTradeRecipe sets the elven-unlock flag on the input book.
            recipe["ingredients"] = [{"item": "botania:lexicon"}]
            recipe["output"] = [{"item": "botania:lexicon_elven"}]

    runtime = root / "plugin/src/main/resources/data/recipes"
    for station in _EXTRACTED_STATIONS:
        path = runtime / f"{station}.json"
        if not path.is_file():
            continue
        alternatives = {}
        for recipe in json.loads(path.read_text(encoding="utf-8")):
            recipe_id, suffix, _ = recipe["id"].partition("#")
            if suffix:
                alternatives.setdefault(recipe_id, []).append(recipe)
                continue
            upstream = index.get(recipe_id, {})
            index[recipe_id] = dict(upstream, **recipe)
            index[recipe_id].setdefault("type", f"botania:{station}")
            index[recipe_id]["_server"] = True
            if station == "elven_trade":
                # RecipeBookLoader.loadElven reads only the first ingredient.
                index[recipe_id]["ingredients"] = recipe["ingredients"][:1]
            if "catalyst_block" not in recipe:
                index[recipe_id].pop("catalyst", None)
        for recipe_id, variants in alternatives.items():
            # The runtime stores each accepted item in a separate row, but the book can
            # present identical conversions as one slot with alternative ingredients.
            first = variants[0]
            common = all({k: v for k, v in variant.items() if k not in ("id", "ingredients")}
                         == {k: v for k, v in first.items() if k not in ("id", "ingredients")}
                         and len(variant["ingredients"]) == 1 for variant in variants)
            if common:
                index[recipe_id] = dict(index.get(recipe_id, {}), **first)
                index[recipe_id].update(id=recipe_id, type=f"botania:{station}", _server=True,
                                        ingredients=[[variant["ingredients"][0] for variant in variants]])
            else:
                for variant in variants:
                    index[variant["id"]] = dict(variant, type=f"botania:{station}", _server=True)

    return index


def page_recipes(page: dict, index: dict[str, dict]) -> list[dict]:
    """Resolve a station page, preserving the order of explicitly listed recipes."""
    types = _PAGE_TYPES.get(page["type"], set())
    if page.get("group"):
        return [recipe for recipe in index.values()
                if recipe["type"] in types and recipe.get("group") == page["group"]]
    refs = page.get("recipes") or page.get("recipe") or page.get("recipe_id") or []
    if isinstance(refs, str):
        refs = [refs]
    result = []
    for ref in refs:
        if ref not in index or index[ref]["type"] not in types:
            raise ValueError(f"Unresolved {page['type']} recipe {ref}")
        result.append(index[ref])
    return result


def ingredients(recipe: dict) -> list:
    if "ingredients" in recipe:
        return recipe["ingredients"]
    return [recipe["input"]] if "input" in recipe else [recipe["ingredient"]]


def outputs(recipe: dict) -> list:
    if recipe["type"] == "botania:brew":
        return [{"item": vessel, "brew": recipe["brew"]} for vessel in ("botania:vial", "botania:flask")]
    result = recipe.get("output", recipe.get("result"))
    return result if isinstance(result, list) else [result]


def extras(recipe: dict) -> list[tuple[str, dict | list]]:
    kind = recipe["type"]
    if kind == "botania:mana_infusion":
        catalyst = recipe.get("catalyst_block")
        if catalyst:
            return [("催化剂", {"item": catalyst})]
        if recipe.get("catalyst"):
            return [("催化剂", recipe["catalyst"])]
    if recipe.get("reagent"):
        return [("种子", recipe["reagent"])]
    if kind == "botania:runic_altar":
        return [("完成仪式", {"item": "botania:livingrock"})]
    if kind == "botania:brew":
        return [("容器", [{"item": "botania:vial"}, {"item": "botania:flask"}])]
    return []


def _ident(node) -> str:
    if isinstance(node, str):
        return node
    if node.get("tag"):
        return "#" + node["tag"].lstrip("#")
    item = node.get("item") or node.get("block") or node.get("name") or node["id"]
    # Water has a fluid texture and no item model. Show the vanilla inventory icon.
    return "minecraft:water_bucket" if item == "minecraft:water" else item


def _counts(nodes: list) -> list[tuple[object, int]]:
    """Group repeated stacks while preserving the first occurrence of each."""
    stacks = {}
    for node in nodes:
        if isinstance(node, dict):
            key = {k: v for k, v in node.items() if k != "count"}
            count = node.get("count", 1)
        else:
            key, count = node, 1
        token = json.dumps(key, sort_keys=True)
        _, previous = stacks.get(token, (node, 0))
        stacks[token] = (node, previous + count)
    return list(stacks.values())


def _brew_sprite(assets: Path, vessel: str, color: int, sprite) -> Image.Image:
    layer = "brew_vial_3" if vessel == "botania:vial" else "brew_flask_5"
    tint = color >> 16, color >> 8 & 255, color & 255
    with Image.open(assets / f"textures/item/{layer}.png") as texture:
        overlay = texture.convert("RGBA")
    overlay = Image.merge("RGBA", (*[channel.point(lambda p: p * scale // 255)
                                     for channel, scale in zip(overlay.split(), tint)],
                                   overlay.getchannel("A")))
    result = sprite(vessel).copy()
    result.alpha_composite(overlay)
    return result


def render(recipe: dict, assets: Path, sprite) -> Image.Image:
    """Draw a 106 × 64 bitmap. The supplied callback resolves item and tag icons."""
    image = Image.new("RGBA", (106, 64))
    pen = ImageDraw.Draw(image)
    border = (112, 89, 64, 191)
    inner = (237, 219, 182, 143)
    machine = (225, 206, 167, 178)
    dark = (76, 58, 44, 255)
    pen.rounded_rectangle((0, 0, 105, 63), radius=4, outline=border, fill=(246, 231, 199, 168))
    pen.line((1, 9, 1, 55), fill=(255, 250, 233, 171))

    def slot(node, count, x, y, fill=inner):
        pen.rectangle((x, y, x + 18, y + 18), outline=border, fill=fill)
        icon_node = node[0] if isinstance(node, list) else node
        ident = _ident(icon_node)
        icon = (_brew_sprite(assets, ident, recipe["_brew_color"], sprite)
                if isinstance(icon_node, dict) and icon_node.get("brew") else sprite(ident))
        image.alpha_composite(icon, (x + 1, y + 1))
        if isinstance(node, list) and len(node) > 1:
            pen.line((x + 2, y + 15, x + 4, y + 15), fill=dark)
            pen.line((x + 2, y + 17, x + 4, y + 17), fill=dark)
        if count > 1:
            pen.text((x + 18, y + 17), str(count), anchor="rs", fill="white",
                     stroke_width=1, stroke_fill=dark)

    material = _counts(ingredients(recipe))
    products = _counts(outputs(recipe))
    if len(material) > 9 or len(products) > 3:
        raise ValueError(f"Recipe exceeds the station diagram capacity: {recipe['id']}")
    columns = min(3, len(material))
    rows = (len(material) + 2) // 3
    for i, (node, count) in enumerate(material):
        x = 31 - (19 + 20 * (columns - 1)) // 2 + i % 3 * 20
        y = 32 - (19 + 20 * (rows - 1)) // 2 + i // 3 * 20
        slot(node, count, x, y)

    pen.polygon(((61, 30), (74, 30), (74, 27), (80, 32), (74, 37), (74, 34), (61, 34)), fill=dark)
    station = _STATION_ICONS[STATION_LABELS[recipe["type"]]]
    slot(station, 1, 62, 4, machine)
    for _, node in extras(recipe):
        slot(node, 1, 62, 41, machine)
    for i, (node, count) in enumerate(products):
        y = 32 - (19 + 20 * (len(products) - 1)) // 2 + i * 20
        slot(node, count, 83, y, (246, 226, 165, 215))

    return image
