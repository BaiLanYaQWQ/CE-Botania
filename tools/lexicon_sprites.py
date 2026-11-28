"""Render lexicon icons from local resource packs and the Minecraft client JAR.

Use MINECRAFT_CLIENT_JAR to point to a local 1.20.1 client (the upstream Botania
asset version). An installed vanilla 1.20.1 client and the workspace's usual
build/download paths are detected automatically. No assets are downloaded.
"""
from __future__ import annotations

from functools import lru_cache
from io import BytesIO
import json
from math import ceil, cos, floor, radians, sin, sqrt
import os
from pathlib import Path
import zipfile

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parents[1]
CLIENT_CANDIDATES = (
    ROOT / "build/minecraft-1.20.1.jar",
    Path.home() / ".minecraft/versions/1.20.1/1.20.1.jar",
    Path("/tmp/botania-mc-client-1.20.1.jar"),
)
# Representative members of the upstream ingredient tags used by the lexicon.
# Keep these here so an extra upstream checkout is unnecessary for rebuilding.
TAG_ICONS = {
    "botania:dragonstone_gems": "botania:dragonstone",
    "botania:dreamwood_logs": "botania:dreamwood_log",
    "botania:elementium_blocks": "botania:elementium_block",
    "botania:elementium_ingots": "botania:elementium_ingot",
    "botania:elementium_nuggets": "botania:elementium_nugget",
    "botania:floating_flowers": "botania:black_floating_flower",
    "botania:livingwood_logs": "botania:livingwood_log",
    "botania:mana_diamond_gems": "botania:mana_diamond",
    "botania:mana_dusts": "botania:mana_powder",
    "botania:manasteel_blocks": "botania:manasteel_block",
    "botania:manasteel_ingots": "botania:manasteel_ingot",
    "botania:manasteel_nuggets": "botania:manasteel_nugget",
    "botania:marimorphosis_convertable": "minecraft:stone",
    "botania:mundane_floating_flowers": "botania:black_floating_flower",
    "botania:petals": "botania:pink_petal",
    "botania:seed_apothecary_reagent": "minecraft:wheat_seeds",
    "botania:terrasteel_blocks": "botania:terrasteel_block",
    "botania:terrasteel_ingots": "botania:terrasteel_ingot",
    "botania:terrasteel_nuggets": "botania:terrasteel_nugget",
    "minecraft:sand": "minecraft:sand",
}
ITEM_ALIASES = {"minecraft:short_grass": "minecraft:grass"}
GRASS_TINT = (124, 189, 107)
TINTED_SPRITES = {"block/grass": GRASS_TINT,
                  "block/tall_grass_top": GRASS_TINT,
                  "block/fern": GRASS_TINT,
                  "block/large_fern_top": GRASS_TINT,
                  "block/lily_pad": (113, 146, 52),
                  "item/potion_overlay": (56, 93, 198)}
FACE_LIGHT = {"up": 1, "down": .5, "north": .8, "south": .8, "east": .6, "west": .6}


def resource_id(value, default="minecraft"):
    namespace, separator, path = value.partition(":")
    return (namespace, path) if separator else (default, namespace)


def rotate(point, axis, angle):
    index = "xyz".index(axis)
    first, second = (index + 1) % 3, (index + 2) % 3
    turned = list(point)
    turned[first] = point[first] * cos(angle) - point[second] * sin(angle)
    turned[second] = point[first] * sin(angle) + point[second] * cos(angle)
    return turned


def face_corners(start, end, side):
    """Return ordered face vertices and the model's default UV rectangle."""
    x0, y0, z0 = start
    x1, y1, z1 = end
    if side == "up":
        return (x0, y1, z0), (x1, y1, z0), (x0, y1, z1), (x0, z0, x1, z1)
    if side == "down":
        return (x0, y0, z1), (x1, y0, z1), (x0, y0, z0), (x0, 16-z1, x1, 16-z0)
    if side == "north":
        return (x1, y1, z0), (x0, y1, z0), (x1, y0, z0), (16-x1, 16-y1, 16-x0, 16-y0)
    if side == "south":
        return (x0, y1, z1), (x1, y1, z1), (x0, y0, z1), (x0, 16-y1, x1, 16-y0)
    if side == "east":
        return (x1, y1, z1), (x1, y1, z0), (x1, y0, z1), (16-z1, 16-y1, 16-z0, 16-y0)
    return (x0, y1, z0), (x0, y1, z1), (x0, y0, z0), (z0, 16-y1, z1, 16-y0)


class SpriteLibrary:
    """Return a 16 × 16 RGBA copy for an item ID, tag, or recipe ingredient."""

    def __init__(self, assets, minecraft_jar=None):
        assets = Path(assets)
        self.pack = assets.parent
        self.root = ROOT
        upstream = self.root / "build/upstream-pinned/Xplat/src"
        self.resources = (upstream / "generated/resources", upstream / "main/resources")
        requested = minecraft_jar or os.environ.get("MINECRAFT_CLIENT_JAR")
        jar = Path(requested).expanduser() if requested else next(
            (path for path in CLIENT_CANDIDATES if path.is_file()), None)
        self.minecraft = zipfile.ZipFile(jar) if jar else None
        self.ingredient = lru_cache(maxsize=None)(self.ingredient)
        self.model = lru_cache(maxsize=None)(self.model)
        self.texture = lru_cache(maxsize=None)(self.texture)
        self.sprite = lru_cache(maxsize=None)(self.sprite)

    def __call__(self, ingredient):
        if isinstance(ingredient, (list, tuple)):
            ingredient = next(iter(ingredient), None)
        if isinstance(ingredient, dict):
            if "tag" in ingredient:
                ingredient = "#" + ingredient["tag"].lstrip("#")
            else:
                ingredient = ingredient.get("item") or ingredient.get("id") or ingredient.get("name")
        if isinstance(ingredient, (list, tuple, dict)):
            return self(ingredient)
        if not isinstance(ingredient, str):
            raise LookupError(f"Missing item ID for {ingredient!r}")
        return self.sprite(self.ingredient(ingredient)).copy()

    def bytes(self, path, namespace, upstream):
        if path.startswith("assets/"):
            local = self.pack / path.removeprefix("assets/")
            if not upstream and local.is_file():
                return local.read_bytes()
        for directory in self.resources:
            local = directory / path
            if local.is_file():
                return local.read_bytes()
        if namespace == "minecraft" and self.minecraft:
            try:
                return self.minecraft.read(path)
            except KeyError:
                pass
        raise FileNotFoundError(path)

    def ingredient(self, item):
        if item.startswith("#"):
            namespace, path = resource_id(item[1:])
            tag = f"{namespace}:{path}"
            if tag in TAG_ICONS:
                return self.ingredient(TAG_ICONS[tag])
            for folder in ("items", "item", "blocks", "block"):
                try:
                    raw = self.bytes(f"data/{namespace}/tags/{folder}/{path}.json", namespace, True)
                except FileNotFoundError:
                    continue
                for value in json.loads(raw)["values"]:
                    ident = value.get("id") if isinstance(value, dict) else value
                    return self.ingredient(ident)
            if namespace == "botania" and path.startswith("petals/"):
                return f"botania:{path.removeprefix('petals/')}_petal"
            raise LookupError(f"Missing item tag {item}")
        namespace, path = resource_id(item.split("{", 1)[0])
        if namespace == "botania" and path.startswith("apothecary_"):
            path = "apothecary_default"
        item = f"{namespace}:{path}"
        return ITEM_ALIASES.get(item, item)

    def model(self, model_id, upstream=False):
        namespace, path = resource_id(model_id)
        if path.startswith("builtin/"):
            return {"generated": path == "builtin/generated"}
        data = json.loads(self.bytes(f"assets/{namespace}/models/{path}.json", namespace, upstream))
        if "parent" in data:
            parent = self.model(data["parent"], upstream)
            data = {**parent, **data,
                    "display": {**parent.get("display", {}), **data.get("display", {})},
                    "textures": {**parent.get("textures", {}), **data.get("textures", {})}}
        return data

    def texture(self, location, upstream=False):
        namespace, path = resource_id(location)
        try:
            raw = self.bytes(f"assets/{namespace}/textures/{path}.png", namespace, upstream)
        except FileNotFoundError:
            if namespace != "minecraft":
                raise
            name = self.root / "assets/lexicon/minecraft" / f"{Path(path).name}.png"
            raw = name.read_bytes()
        with Image.open(BytesIO(raw)) as source:
            image = source.convert("RGBA")
        # Animated block and item textures are strips. Their default pose uses the first frame.
        if image.height > image.width and path.startswith(("block/", "item/")):
            image = image.crop((0, 0, image.width, image.width))
        return image

    def sprite(self, item):
        namespace, path = resource_id(item)
        if item in ENTITY_MODELS:
            return self.entity_sprite(*ENTITY_MODELS[item])
        for upstream in (False, True):
            for model_path in (f"item/{path}", f"block/{path}"):
                try:
                    model = self.model(f"{namespace}:{model_path}", upstream)
                    image = self.render(model, upstream)
                except FileNotFoundError:
                    continue
                if image.getbbox():
                    return image
        # Local packs may have a native renderer rather than a JSON item model.
        for kind in ("item", "block"):
            try:
                texture = self.texture(f"{namespace}:{kind}/{path}")
            except FileNotFoundError:
                continue
            if texture.getbbox():
                return texture.resize((16, 16), Image.Resampling.NEAREST)
        hint = " Set MINECRAFT_CLIENT_JAR to the vanilla 1.20.1 client." if not self.minecraft else ""
        raise LookupError(f"Missing renderable icon for {item}.{hint}")

    def entity_sprite(self, texture, boxes, gui):
        atlas = self.texture(texture)
        atlas_scale = atlas.width // 64
        model = {"display": {"gui": gui}, "elements": []}
        textures = {}
        for index, (start, end, (u, v), turns) in enumerate(boxes):
            # Minecraft ModelPart lays out box faces in one unfolded atlas strip.
            width, height, depth = (round(abs(a - b)) for a, b in zip(start, end))
            if turns:
                width = height = depth = 8
            uv = {
                "east": (u, v + depth, u + depth, v + depth + height),
                "south": (u + depth, v + depth, u + depth + width, v + depth + height),
                "west": (u + depth + width, v + depth, u + 2*depth + width, v + depth + height),
                "north": (u + 2*depth + width, v + depth, u + 2*depth + 2*width, v + depth + height),
                "up": (u + depth, v, u + depth + width, v + depth),
                "down": (u + depth + width, v, u + depth + 2*width, v + depth),
            }
            faces = {}
            for side, rectangle in uv.items():
                key = f"{index}/{side}"
                textures[key] = atlas.crop(tuple(coord * atlas_scale for coord in rectangle))
                faces[side] = {"texture": key, "uv": [0, 0, 16, 16]}
            model["elements"].append({"from": start, "to": end, "faces": faces, "turns": turns})
        return rasterize(model, textures.__getitem__)

    def render(self, model, upstream):
        textures = model.get("textures", {})

        def resolve(value):
            while value.startswith("#"):
                value = textures[value[1:]]
            return self.texture(textures.get(value, value), upstream)

        loader = model.get("loader")
        if loader == "botania:mana_gun":
            return self.render(self.model(model["gun_noclip"], upstream), upstream)
        if loader == "botania:floating_flower":
            flower = self.render(self.model(model["flower"]["parent"], upstream), upstream)
            island = self.render(self.model("botania:block/islands/island_grass", upstream), upstream)
            island.alpha_composite(flower.resize((11, 11), Image.Resampling.NEAREST), (2, 0))
            return island

        if model.get("elements") and "cross" not in textures:
            return rasterize(model, resolve)

        layers = [value for key, value in sorted(textures.items()) if key.startswith("layer")]
        image = Image.new("RGBA", (16, 16))
        if layers:
            for layer in layers:
                texture = resolve(layer).resize((16, 16), Image.Resampling.NEAREST)
                namespace, path = resource_id(layer)
                if namespace == "minecraft" and path in TINTED_SPRITES:
                    texture = ImageChops.multiply(texture, Image.new(
                        "RGBA", texture.size, (*TINTED_SPRITES[path], 255)))
                image.alpha_composite(texture)
            return image
        if "cross" in textures:
            return resolve("#cross").resize((16, 16), Image.Resampling.NEAREST)
        return image


CHEST_BOXES = [((1, 0, 1), (15, 10, 15), (0, 19), 0),
               ((1, 10, 1), (15, 15, 15), (0, 0), 0),
               ((7, 8, 15), (9, 12, 16), (0, 0), 0)]
CHEST_POSE = {"rotation": [30, 30, 0]}

# Static idle poses for special items that the game renders via entity renderers.
ENTITY_MODELS = {
    "minecraft:player_head": (
        "minecraft:entity/player/wide/steve",
        [((4, 4, 4), (12, 12, 12), (0, 0), 0),
         ((3.75, 3.75, 3.75), (12.25, 12.25, 12.25), (32, 0), 0)],
        {"scale": [1, 1, 1]}),
    "minecraft:skeleton_skull": (
        "minecraft:entity/skeleton/skeleton",
        [((4, 4, 4), (12, 12, 12), (0, 0), 0)],
        {"scale": [1, 1, 1]}),
    "minecraft:zombie_head": (
        "minecraft:entity/zombie/zombie",
        [((4, 4, 4), (12, 12, 12), (0, 0), 0)],
        {"scale": [1, 1, 1]}),
    "minecraft:chest": ("minecraft:entity/chest/normal", CHEST_BOXES, CHEST_POSE),
    "minecraft:ender_chest": ("minecraft:entity/chest/ender", CHEST_BOXES, CHEST_POSE),
    "botania:corporea_index": (
        "botania:model/corporea_index",
        [((2.8, 2.8, 2.8), (13.2, 13.2, 13.2), (0, 0), 1),
         ((3.45, 3.45, 3.45), (12.55, 12.55, 12.55), (0, 0), 2),
         ((4.02, 4.02, 4.02), (11.98, 11.98, 11.98), (32, 0), 3)],
        {}),
}


def diagonal_turn(point, turns):
    # CorporeaIndexBlockEntityRenderer rotates 60 degrees around (1, 0, 1).
    x, y, z = point
    diagonal = (x + z - 16) / sqrt(2)
    perpendicular = (x - z) / sqrt(2)
    angle = radians(60 * turns)
    y -= 8
    perpendicular, y = (perpendicular * cos(angle) - y * sin(angle),
                        perpendicular * sin(angle) + y * cos(angle))
    return 8 + (diagonal + perpendicular) / sqrt(2), y + 8, 8 + (diagonal - perpendicular) / sqrt(2)


def rasterize(model, resolve):
    """Project the model's visible quads into its GUI pose with a depth buffer."""
    size = 32
    samples = [[] for _ in range(size * size)]
    gui = model.get("display", {}).get("gui", {})
    gui_angles = list(map(radians, gui.get("rotation", [30, 45, 0])))
    scale = gui.get("scale", [.625, .625, .625])
    tx, ty, tz = gui.get("translation", [0, 0, 0])

    def project(point, rotation):
        if rotation:
            origin = rotation["origin"]
            angle = radians(rotation["angle"])
            axis = rotation["axis"]
            change = rotate([coord - zero for coord, zero in zip(point, origin)], axis, angle)
            if rotation.get("rescale"):
                change = [coord if i == axis else coord / cos(angle)
                          for i, coord in zip("xyz", change)]
            point = [zero + coord for zero, coord in zip(origin, change)]
        point = [(coord - 8) * factor for coord, factor in zip(point, scale)]
        for axis, angle in zip("zyx", reversed(gui_angles)):
            point = rotate(point, axis, angle)
        x, y, z = point
        return (x + tx + 8) * size / 16, (-y - ty + 8) * size / 16, z + tz

    for order, element in enumerate(model["elements"]):
        for side, face in element["faces"].items():
            a, b, c, default_uv = face_corners(element["from"], element["to"], side)
            rotation = element.get("rotation")
            turns = element.get("turns")
            if turns:
                a, b, c = (diagonal_turn(p, turns) for p in (a, b, c))
            a, b, c = (project(p, rotation) for p in (a, b, c))
            ax, ay, az = a
            bx, by, bz = (p - q for p, q in zip(b, a))
            cx, cy, cz = (p - q for p, q in zip(c, a))
            determinant = bx * cy - cx * by
            if determinant <= .00001:
                continue
            x_bounds = (ax, ax + bx, ax + cx, ax + bx + cx)
            y_bounds = (ay, ay + by, ay + cy, ay + by + cy)
            x_range = range(max(0, floor(min(x_bounds))), min(size, ceil(max(x_bounds))))
            y_range = range(max(0, floor(min(y_bounds))), min(size, ceil(max(y_bounds))))
            texture = resolve(face["texture"])
            if face.get("tintindex") == 0:
                path = model.get("textures", {}).get(face["texture"].removeprefix("#"), "")
                _, path = resource_id(path)
                if path.startswith("block/grass_block_"):
                    texture = ImageChops.multiply(texture, Image.new("RGBA", texture.size, (*GRASS_TINT, 255)))
            light = FACE_LIGHT[side] if element.get("shade", True) else 1
            u0, v0, u1, v1 = face.get("uv", default_uv)
            width, height = texture.size
            for y in y_range:
                for x in x_range:
                    dx, dy = x + .5 - ax, y + .5 - ay
                    u = (cy * dx - cx * dy) / determinant
                    v = (bx * dy - by * dx) / determinant
                    if not (0 <= u < 1 and 0 <= v < 1):
                        continue
                    depth = az + bz * u + cz * v
                    for _ in range(face.get("rotation", 0) // 90):
                        u, v = v, 1 - u
                    px = min(width - 1, floor((u0 + (u1 - u0) * u) * width / 16))
                    py = min(height - 1, floor((v0 + (v1 - v0) * v) * height / 16))
                    r, g, b, alpha = texture.getpixel((max(0, px), max(0, py)))
                    if alpha:
                        samples[y * size + x].append(
                            (depth, order, (round(r * light), round(g * light), round(b * light), alpha)))
    image = Image.new("RGBA", (size, size))
    for index, hits in enumerate(samples):
        if not hits:
            continue
        hits.sort(reverse=True)
        channels = [0., 0., 0.]
        remaining = 1.
        for _, _, color in hits:
            alpha = color[3] / 255 * remaining
            channels = [old + channel * alpha for old, channel in zip(channels, color)]
            remaining -= alpha
            if not remaining:
                break
        alpha = 1 - remaining
        image.putpixel((index % size, index // size),
                       (*[round(channel / alpha) for channel in channels], round(alpha * 255)))
    return image.resize((16, 16), Image.Resampling.BOX)
