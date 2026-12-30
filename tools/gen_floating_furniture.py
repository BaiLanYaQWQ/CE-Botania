"""Build an optional CE furniture pack from the upstream functional floating flower tag."""
from pathlib import Path
import json
import zipfile

import yaml

from gen_content import ASSETS, ROOT, load_lang


def model(name):
    path = ASSETS / "models" / (name.removeprefix("botania:") + ".json")
    return json.loads(path.read_text(encoding="utf-8"))


def bake(flower_id, island="grass"):
    """Resolve the mod-only floating_flower loader as vanilla elements in 1/16-block units."""
    source = model("block/" + flower_id)
    flower = model(source["flower"]["parent"])
    if source["loader"] != "botania:floating_flower" or flower["parent"] != "botania:block/shapes/cross":
        raise ValueError("Unexpected flower geometry: " + flower_id)
    soil = model("block/islands/island_" + island)
    base = model(soil["parent"])
    cross = model(flower["parent"])["elements"]
    # Upstream scales about the block centre, then moves the flower up by 0.2 blocks.
    def transform(point):
        return [round(8 + (v - 8) * .5 + dy, 5) for v, dy in zip(point, (0, 3.2, 0))]

    for face in cross:
        face["from"] = transform(face["from"])
        face["to"] = transform(face["to"])
        face["rotation"]["origin"] = transform(face["rotation"]["origin"])
    base["elements"].extend(cross)
    base["textures"].update(soil["textures"], **flower["textures"], particle="#cross")
    base["ambientocclusion"] = False
    return base


def definition(item):
    # Use a fixed collision volume. No invisible blocks or support checks.
    return {
        "settings": {"item": item, "hit_times": 1, "sounds": {
            "place": "minecraft:block.gravel.place", "break": "minecraft:block.gravel.break"}},
        "variants": {"ground": {
            # Bukkit animates a nonpersistent copy. Only the hitbox belongs to CE.
            "elements": [],
            "hitboxes": [{"type": "shulker", "scale": .8, "position": "0,0.1,0", "peek": 0,
                          "interactive": True, "interaction_entity": True, "blocks_building": True}],
            "loot_spawn_offset": "0,0.5,0"}},
        "loot": {"pools": [{"rolls": 1, "entries": [{"type": "furniture_item", "item": item}]}]},
    }


def recipes():
    tags = json.loads((ROOT / "plugin/src/main/resources/data/tags.json").read_text())
    names = sorted(item.removeprefix("botania:") for item in tags["botania:functional_floating_flowers"])
    if len(set(names)) != 36 or not all(n.startswith("floating_") for n in names):
        raise ValueError("Invalid functional floating flowers tag")
    result = {}
    for name in names:
        item = "botania:" + name
        flower = name.removeprefix("floating_")
        result[item] = {
            "type": "shaped", "category": "misc", "group": "floating_flowers", "pattern": ["F", "S", "D"],
            "ingredients": {"F": f"botania:{flower}", "S": "botania:grass_seeds", "D": "minecraft:dirt"},
            "result": {"id": item, "count": 1},
        }
    return result


def build(output):
    lang = {locale: load_lang(locale) for locale in ("zh_cn", "en_us")}
    config = {"items": {}, "furniture": {}, "recipes": recipes(), "lang": {locale: {} for locale in lang}}
    version = yaml.safe_load((ROOT / "pack/pack.yml").read_text(encoding="utf-8"))["version"]
    files = {"pack.yml": f"name: botania_floating\nnamespace: botania\nversion: '{version}'\nenable: true\n".encode()}
    assets = "resourcepack/assets/botania/"
    for texture in ("island_top.png", "island_side.png"):
        files[assets + "textures/block/" + texture] = (ASSETS / "textures/block" / texture).read_bytes()
    for item in config["recipes"]:
        name = item.removeprefix("botania:")
        key = "botania.block." + name
        for locale, strings in lang.items():
            config["lang"][locale][key] = strings["block.botania." + name]
        config["items"][item] = {
            "material": "paper",
            "model": {"type": "minecraft:model", "path": "botania:item/" + name},
            "data": {"item_name": f"<!i><white><lang:{key}>"},
            "behavior": {"type": "furniture_item", "furniture": item,
                         "rules": {"ground": {"rotation": "four", "alignment": "center"}}},
        }
        config["furniture"][item] = definition(item)
        files[assets + "models/item/" + name + ".json"] = json.dumps(bake(name), separators=(",", ":")).encode()
    files["configuration/floating.yml"] = yaml.safe_dump(config, allow_unicode=True, sort_keys=False).encode()
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w") as archive:
        for path, data in sorted(files.items()):
            archive.writestr(zipfile.ZipInfo(path), data, compress_type=zipfile.ZIP_DEFLATED)
    print(f"{len(config['recipes'])} functional floating flowers / {len(config['recipes'])} recipes / 0 custom blocks -> {output}")


if __name__ == "__main__":
    build(ROOT / "plugin/build/libs/CE-Botania-floating-furniture.zip")
