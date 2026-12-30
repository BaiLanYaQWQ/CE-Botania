#!/usr/bin/env python3
"""从 Botania 的 Java 模型类提取几何体，生成 Minecraft block model。

上游有些方块（水晶、沙漏、风箱、酿造台、晴天娃娃）的几何体写在
`client/model/*.java` 的 `CubeListBuilder.addBox(...)` 里，资源包里只有
一个 `builtin/entity` 占位。这里解析那些 addBox，转成 block model 的 elements。

用法：python3 tools/extract_java_models.py <botania-repo 路径>
"""
from __future__ import annotations

import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "pack/resourcepack/assets/botania/models/block"

# 要提取的模型：方块名 → (Java 文件, 纹理键)
TARGETS = {
    "mana_pylon":   ("ManaPylonModel.java",   "botania:model/pylon_mana"),
    "natura_pylon": ("NaturaPylonModel.java", "botania:model/pylon_natura"),
    "gaia_pylon":   ("GaiaPylonModel.java",   "botania:model/pylon_gaia"),
    "avatar":       ("AvatarModel.java",      "botania:model/avatar"),
    "teru_teru_bozu": ("TeruTeruBozuModel.java", "botania:model/teru_teru_bozu"),
    "hourglass":    ("HourglassModel.java",   "botania:model/hourglass"),
    "bellows":      ("BellowsModel.java",     "botania:model/bellows"),
    "brewery":      ("BotanicalBreweryModel.java", "botania:model/brewery"),
}

BOX_RE = re.compile(
    r'(?P<child>\w+)",\s*CubeListBuilder\.create\(\)\.texOffs\((?P<u>\d+),\s*(?P<v>\d+)\)\s*'
    r'\.addBox\((?P<x>[-\d.]+)F?,\s*(?P<y>[-\d.]+)F?,\s*(?P<z>[-\d.]+)F?,\s*'
    r'(?P<w>[-\d.]+)F?,\s*(?P<h>[-\d.]+)F?,\s*(?P<d>[-\d.]+)F?\)\s*,\s*'
    r'PartPose\.(?P<pose>offset|offsetAndRotation)\((?P<ox>[-\d.]+)F?,\s*(?P<oy>[-\d.]+)F?,\s*(?P<oz>[-\d.]+)F?'
    r'(?P<extra>[^)]*)\)',
    re.S,
)

def _num(value: str) -> float:
    return float(value.replace("F", ""))

def _face_uv(u, v, w, h, d):
    """MC 标准盒子 UV 展开。"""
    return {
        "up":    [u + d, v, u + d + w, v + d],
        "down":  [u + d + w, v + d, u + d + 2 * w, v],
        "north": [u + d, v + d, u + d + w, v + d + h],
        "south": [u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h],
        "west":  [u, v + d, u + d, v + d + h],
        "east":  [u + d + w, v + d, u + d + w + d, v + d + h],
    }

def texture_size(texture: str) -> tuple[int, int]:
    """拿到纹理的真实像素尺寸，UV 要按它归一化。"""
    from PIL import Image
    path = ROOT / "pack/resourcepack/assets/botania/textures" / (texture.split(":")[1] + ".png")
    if path.is_file():
        with Image.open(path) as im:
            return im.size
    return 64, 64


def extract_pylon(source: str, texture: str) -> dict:
    # PylonBlockEntityRenderer translates up 24 pixels and flips model Y and Z.
    # Preserve the zero-time pose, including children using the default (0, 0) UV.
    pattern = BOX_RE.pattern.replace(r'\.texOffs\((?P<u>\d+),\s*(?P<v>\d+)\)',
                                     r'(?:\.texOffs\((?P<u>\d+),\s*(?P<v>\d+)\))?')
    elements = []
    sides = ("north", "east", "south", "west")
    for m in re.finditer(pattern, source, re.S):
        x, y, z, w, h, d, ox, oy, oz = (_num(m[k]) for k in ("x","y","z","w","h","d","ox","oy","oz"))
        u, v = int(m["u"] or 0), int(m["v"] or 0)
        turn = 0
        if m["pose"] == "offsetAndRotation":
            pitch, yaw, roll = (p.strip() for p in m["extra"].lstrip(",").split(","))
            if _num(pitch) or _num(roll):
                raise ValueError(f"Unexpected pylon rotation: {m['extra']}")
            turn = {"Mth.PI": 2, "Mth.PI / 2": 1, "-Mth.PI / 2": -1,
                    "Mth.HALF_PI": 1, "-Mth.HALF_PI": -1}[yaw]

        def position(px, py, pz):
            for _ in range(turn % 4):
                px, pz = pz, -px
            return [8 + ox + px, 24 - oy - py, 8 - oz - pz]

        corners = list(zip(position(x, y, z), position(x+w, y+h, z+d)))
        # After the renderer flips Z, entity NORTH faces block SOUTH.
        rects = {"south": (u+d,v+d,u+d+w,v+d+h), "north": (u+2*d+w,v+d,u+2*d+2*w,v+d+h),
                 "west": (u,v+d,u+d,v+d+h), "east": (u+d+w,v+d,u+2*d+w,v+d+h),
                 "up": (u+d,v,u+d+w,v+d), "down": (u+d+w,v+d,u+d+2*w,v)}
        faces = {}
        for side, rect in rects.items():
            face = {"texture": "#all", "uv": [n/4 for n in rect]}  # 64x64 layer
            if side in sides:
                side = sides[(sides.index(side) + turn) % 4]
            elif turn:
                face["rotation"] = (turn * (90 if side == "up" else -90)) % 360
            faces[side] = face
        elements.append({"name": m["child"], "from": list(map(min, corners)),
                         "to": list(map(max, corners)), "faces": faces})
    if not elements or len(elements) != source.count(".addBox("):
        raise ValueError(f"Incomplete pylon geometry for {texture}")
    return {"textures": {"particle": texture, "all": texture}, "elements": elements}


def extract(java: Path, texture: str) -> dict | None:
    text = java.read_text(encoding="utf-8")
    if java.name.endswith("PylonModel.java"):
        return extract_pylon(text, texture)
    # The original models use texOffs(0,0) implicitly, mirror(), and PartPose.ZERO.
    text = text.replace("PartPose.ZERO", "PartPose.offset(0,0,0)")
    text = re.sub(r"CubeListBuilder\.create\(\)(?!\.texOffs)", "CubeListBuilder.create().texOffs(0,0)", text)
    boxes = list(BOX_RE.finditer(text.replace(".mirror()", "")))
    if not boxes or len(boxes) != text.count(".addBox("):
        raise ValueError(f"Missing parts in {java}")
    tex_w, tex_h = texture_size(texture)
    elements = []
    for m in boxes:
        part = m["child"]
        # At rest there is no sand and the weather doll only has one face.
        if part in {"sad_face", "sand_top", "sand_bottom"}:
            continue
        x, y, z, w, h, d, ox, oy, oz = (_num(m[k]) for k in ("x","y","z","w","h","d","ox","oy","oz"))
        origin_y = {"hourglass": 9.5, "avatar": 25.6}.get(texture.split("/")[-1], 24)
        pivot = [8 + ox, origin_y - oy, 8 + oz]
        start = [pivot[0] + x, pivot[1] - y - h, pivot[2] + z]
        rotation = None
        if part == "funnel":
            start = [5, 2, 5]  # BellowsModel translates the fold separately.
        elif part == "cloth":
            # Approximate the compound rotation with one axis supported by vanilla.
            start = [4, 0, 4]
            rotation = {"axis": "y", "angle": 45, "origin": [8, 4, 8]}
        elif m["pose"] == "offsetAndRotation":
            pitch, yaw, roll = map(_num, m["extra"].lstrip(",").split(","))
            rotation = {"axis": "x" if pitch else "z", "angle": round(-math.degrees(pitch or roll)),
                        "origin": pivot}
        rects = _face_uv(int(m["u"]), int(m["v"]), w, h, d)
        if part.startswith("left_"):
            rects["west"], rects["east"] = rects["east"], rects["west"]
            for rect in rects.values():
                rect[0], rect[2] = rect[2], rect[0]
        faces = {side: {"texture": "#all", "uv": [v * 16 / dim for v, dim in zip(uv, (tex_w, tex_h)*2)]}
                 for side, uv in rects.items()}
        # One plate is rendered six times by BotanicalBreweryModel, at intervals of 60°.
        for i in range(6 if part == "plate" else 1):
            if part == "plate":
                quadrant = round(i * 60 / 90)
                angle = i * 60 - quadrant * 90
                start = [6 + (7, 0, -7, 0)[quadrant % 4], 6, 6 + (0, -7, 0, 7)[quadrant % 4]]
                rotation = {"axis": "y", "angle": angle, "origin": [8, 6, 8]} if angle else None
            element = {"name": part if part != "plate" else f"plate_{i}", "from": start,
                       "to": [round(a+b, 4) for a, b in zip(start, (w,h,d))], "faces": faces}
            if rotation:
                element["rotation"] = rotation
            elements.append(element)
    return {"ambientocclusion": False, "textures": {"particle": texture, "all": texture}, "elements": elements}


def machine_item(name):
    return {"parent": "botania:block/" + name, "display": {
        "gui": {"rotation": [30, 45, 0], "scale": [.625]*3},
        "ground": {"translation": [0, 3, 0], "scale": [.25]*3},
        "fixed": {"rotation": [0, 180, 0], "scale": [.5]*3},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [.375]*3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [.4]*3},
    }}


def static_renderers():
    """Vanilla resting poses for blocks whose upstream models are renderer-only."""
    def save(name, textures, elements, *, item=False):
        data = {"ambientocclusion": False, "textures": textures, "elements": elements}
        (OUT / f"{name}.json").write_text(json.dumps(data, indent=2))
        if item:
            (OUT.parent / "item" / f"{name}.json").write_text(json.dumps(machine_item(name), indent=2))

    def plane(axis, start, end, uv, turn):
        sides = ("north", "south") if axis == "z" else ("east", "west")
        return {"from": start, "to": end, "rotation": {"axis": "y", "angle": turn, "origin": [8, 8, 8]},
                "shade": False, "faces": {side: {"texture": "#icon", "uv": uv} for side in sides}}

    # LuminizerBlockEntityRenderer draws a camera-facing 0.75-block sprite with 1/8 padding.
    # Cross two quads for visibility from either side. Wisp uses the same approach at a smaller size.
    for name in ("light_relay", "fork_light_relay", "toggle_light_relay", "detector_light_relay", "mana_flame"):
        flame = name == "mana_flame"
        size, y = (3, 8) if flame else (6, 7.8)
        uv = [0, 0, 16, 16] if flame else [2, 2, 14, 14]
        save(name, {"icon": "botania:block/" + name, "particle": "#icon"}, [
            plane("z", [8-size, y-size, 8], [8+size, y+size, 8], uv, 45),
            plane("x", [8, y-size, 8-size], [8, y+size, 8+size], uv, 45),
        ])
    # Particle textures use a separate atlas. Reuse the upstream sprite in the block atlas.
    textures = OUT.parents[1] / "textures"
    (textures / "block/mana_flame.png").write_bytes((textures / "particle/wisp.png").read_bytes())

    # AnimatedTorchBlockEntityRenderer lays a vanilla redstone torch on its side.
    save("animated_torch", {"particle": "#torch", "torch": "minecraft:block/redstone_torch"}, [{
        "from": [7, 2, 3], "to": [9, 4, 13],
        "faces": {side: {"texture": "#torch", "uv": rect, "rotation": angle}
                  for side, rect, angle in (("north", [7,6,9,8], 0), ("south", [7,14,9,16], 0),
                         ("up", [7,6,9,16], 0), ("down", [7,6,9,16], 180),
                         ("east", [7,6,9,16], 90), ("west", [7,6,9,16], 270))}
    }])

    # The real skull uses the player's skin. Use the animated Gaia item sprite for its static shell.
    for name, start in (("gaia_head", [4,0,4]), ("gaia_wall_head", [4,4,8])):
        save(name, {"particle": "#head", "head": "botania:item/gaia_head"}, [{
            "from": start, "to": [n+8 for n in start],
            "faces": {side: {"texture": "#head", "uv": [3.5,4,12.5,13]}
                      for side in ("north", "south", "west", "east", "up", "down")}
        }], item=name == "gaia_head")

    # CorporeaIndexBlockEntityRenderer has two concentric ring passes and a solid core.
    # UV coordinates refer to its 64x32 layer even though the PNG is double resolution.
    parts = []
    for layer, axis in enumerate(("z", "x", "y")):
        half = 4 * .875 ** layer
        parts.append({"from": [8-half]*3, "to": [8+half]*3,
                      "rotation": {"axis": axis, "angle": 45, "origin": [8,8,8]},
                      "faces": {side: {"texture": "#all", "uv": [v*16/d for v,d in zip(uv,(64,32)*2)]}
                                for side,uv in _face_uv(32 if layer == 2 else 0, 0, 8, 8, 8).items()}})
    save("corporea_index", {"all": "botania:model/corporea_index", "particle": "#all"}, parts, item=True)


def moving_parts():
    avatar = json.loads((OUT / "avatar.json").read_text())
    for rod in ("dirt", "divining", "fire", "missile", "rainbow", "tornado"):
        path = "botania:model/avatar_" + rod
        avatar["textures"] = {"particle": path, "all": path}
        (OUT / f"avatar_{rod}.json").write_text(json.dumps(avatar, indent=2))

    # The renderer scales each half from the outside towards the waist.
    for sand in ("sand", "red_sand", "soul_sand", "mana_powder"):
        tex = "botania:item/mana_powder" if sand == "mana_powder" else "minecraft:block/" + sand
        box = {"from": [6, 6, 6], "to": [10, 10, 10],
               "faces": {side: {"texture": "#all", "uv": [6,6,10,10]}
                         for side in ("down", "up", "north", "south", "west", "east")}}
        (OUT / f"hourglass_{sand}.json").write_text(json.dumps({
            "textures": {"all": tex, "particle": tex}, "elements": [box]}, indent=2))


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    model_dir = Path(sys.argv[1]) / "Xplat/src/main/java/vazkii/botania/client/model"
    OUT.mkdir(parents=True, exist_ok=True)
    static_renderers()
    for name, (java_name, texture) in TARGETS.items():
        java = model_dir / java_name
        if not java.is_file():
            print(f"  跳过 {name}：找不到 {java_name}")
            continue
        model = extract(java, texture)
        if model is None:
            print(f"  跳过 {name}：没解析到 addBox")
            continue
        (OUT / f"{name}.json").write_text(
            json.dumps(model, ensure_ascii=False, indent=2), encoding="utf-8")
        if java.name.endswith("PylonModel.java"):
            for part, prefix in (("ring", "plate"), ("crystal", "shard")):
                pieces = [e for e in model["elements"] if e["name"].startswith(prefix)]
                (OUT / f"{name}_{part}.json").write_text(
                    json.dumps({**model, "elements": pieces}, indent=2), encoding="utf-8")
        else:
            (OUT.parent / "item" / f"{name}.json").write_text(
                json.dumps(machine_item(name), indent=2), encoding="utf-8")
        print(f"  {name}: {len(model['elements'])} 个立方体")
    moving_parts()
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
