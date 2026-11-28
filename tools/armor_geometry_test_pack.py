#!/usr/bin/env python3
"""Build a shader-free CE test overlay from tools/extract_armor_geometry.py output."""
import argparse
import hashlib
import json
import math
from pathlib import Path

from PIL import Image
from armor_geometry_to_glb import SLOT_PARTS, dot, subtract
from extract_armor_geometry import IDENTITY, bake_box, pose_matrix, transform

SETS = ("manasteel", "elementium", "terrasteel", "manaweave")
# Vanilla FaceInfo order, where each digit selects the min/max extent on X/Y/Z.
FACE_CORNERS = {
    "down": ("001", "000", "100", "101"), "up": ("010", "011", "111", "110"),
    "north": ("110", "100", "000", "010"), "south": ("011", "001", "101", "111"),
    "west": ("010", "000", "001", "011"), "east": ("111", "101", "100", "110"),
}
AXIS_FACE = {(-1,0,0): "west", (1,0,0): "east", (0,-1,0): "down",
             (0,1,0): "up", (0,0,-1): "north", (0,0,1): "south"}
SIGNS = (-1, -1, 1)  # inverse of the player's CustomHeadLayer basis
SKIN = {"body": ((-4, 0, -2, 8, 12, 4), (16, 16)),
        "right_arm": ((-8, 0, -2, 4, 12, 4), (40, 16)),
        "right_leg": ((-3.9, 12, -2, 4, 12, 4), (0, 16))}


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(",", ":")) + "\n")


def make_element(part, box, center_y, atlas_side):
    matrix = part["matrix_transformed"]
    pivot = [8 - matrix[0][3], center_y - matrix[1][3], 8 + matrix[2][3]]
    vertices = [[s * coord for s, coord in zip(SIGNS, point)] for point in box["vertices_local"]]
    low = list(map(min, zip(*vertices)))
    high = list(map(max, zip(*vertices)))
    element = {"from": [p + v for p, v in zip(pivot, low)],
               "to": [p + v for p, v in zip(pivot, high)], "faces": {}}
    angles = [math.atan2(matrix[2][1], matrix[2][2]),
              math.asin(max(-1, min(1, -matrix[2][0]))),
              math.atan2(matrix[1][0], matrix[0][0])]
    angles = [s * v for s, v in zip(SIGNS, angles)]
    if any(abs(v) > 1e-9 for v in angles):
        element["rotation"] = dict(origin=pivot, **dict(zip("xyz", map(math.degrees, angles))))
    # Verify the flattened hierarchy against every audited world-space corner.
    rotation = pose_matrix([0, 0, 0], angles)
    for vertex, original in zip(vertices, box["vertices_transformed"]):
        rotated = transform(rotation, vertex, 0)
        target = [8 - original[0], center_y - original[1], 8 + original[2]]
        if max(abs(p + v - t) for p, v, t in zip(pivot, rotated, target)) > 1e-5:
            raise ValueError(f"rotation mismatch: {part['path']}")
    for face in box["faces"]:
        side = AXIS_FACE[tuple(s * n for s, n in zip(SIGNS, face["normal_local"]))]
        by_corner = {}
        for index, uv in zip(face["indices"], face["uv_pixels"]):
            key = "".join("1" if v == hi else "0" for v, hi in zip(vertices[index], high))
            by_corner[key] = [x * 16 / atlas_side for x in uv]
        ordered = [by_corner[c] for c in FACE_CORNERS[side]]
        # For ModelPart box UVs this change of basis needs only swapped endpoints.
        (u0,v0), (u1,v1), (u2,v2), (u3,v3) = ordered
        if (u0,v1,u2,v3) != (u1,v2,u3,v0):
            raise ValueError(f"unexpected UV orientation: {part['path']} {side}")
        element["faces"][side] = {"uv": [u0,v0,u2,v2], "texture": "#armor"}
    return element


def visor_interior(shell, texture, atlas):
    """Use the padded half of the atlas for the inside of open-backed helmets."""
    unit = atlas.width / 16

    def region(side):
        u, v, U, V = shell["faces"][side]["uv"]
        return tuple(round(c * unit) for c in (min(u, U), min(v, V), max(u, U), max(v, V)))

    crown = texture.crop(region("up"))
    offsets = {}
    for side in ("south", "west", "east"):
        x0, y0, x1, y1 = region(side)
        panel = texture.crop((x0, y0, x1, y1))
        if panel.getchannel("A").getextrema() == (255, 255):
            continue
        # The front visor and back of the original metal shells have coincident
        # cutouts. Use metal from the crown behind them, leaving the face open.
        backing = crown.resize(panel.size, Image.Resampling.NEAREST)
        backing.alpha_composite(panel)
        if backing.getchannel("A").getextrema() != (255, 255):
            raise ValueError("The crown must provide an opaque interior")
        shade = backing.convert("RGB").point(lambda value: round(value * .68))
        atlas.paste(shade, (texture.width + x0, y0))
        offsets[side] = texture.width / unit
    return offsets


def helmet_lining(shell, offsets):
    """Reverse each wall on its own plane, keeping the front opening intact."""
    for axis, (low_face, high_face) in enumerate((("west", "east"), ("down", "up"),
                                                  ("north", "south"))):
        for side, inward, edge, inset in ((low_face, high_face, "from", 1/64),
                                          (high_face, low_face, "to", -1/64)):
            low, high = shell["from"].copy(), shell["to"].copy()
            low[axis] = high[axis] = shell[edge][axis] + inset
            u0, v0, u1, v1 = shell["faces"][side]["uv"]
            u0 += offsets.get(side, 0)
            u1 += offsets.get(side, 0)
            uv = [u0, v1, u1, v0] if axis == 1 else [u1, v0, u0, v1]
            plane = {"from": low, "to": high, "faces": {inward: {"texture": "#armor", "uv": uv}}}
            if "rotation" in shell:
                plane["rotation"] = shell["rotation"]
            yield plane


def paint_face(image, texture, reference, boxes, skin_depth, scale):
    # The target UV face defines an affine screen perpendicular to its normal.
    pts, uv, normal = reference
    axis_u, axis_v = subtract(pts[1], pts[0]), subtract(pts[3], pts[0])
    low = [round(min(p[k] for p in uv) * scale) for k in (0, 1)]
    high = [round(max(p[k] for p in uv) * scale) for k in (0, 1)]
    depth = {}
    for box in boxes:
        for face in box["faces"]:
            if dot(face["normal_transformed"], normal) < 1e-7:
                continue
            corners = [box["vertices_transformed"][i] for i in face["indices"]]
            screen = []
            for corner in corners:
                offset = subtract(corner, pts[0])
                u = dot(offset, axis_u) / dot(axis_u, axis_u)
                v = dot(offset, axis_v) / dot(axis_v, axis_v)
                screen.append([(uv[0][k] + u*(uv[1][k]-uv[0][k]) +
                                v*(uv[3][k]-uv[0][k])) * scale for k in (0, 1)])
            # Orthographic projection preserves parallelograms.
            a, b = subtract(screen[1], screen[0]), subtract(screen[3], screen[0])
            det = a[0]*b[1] - a[1]*b[0]
            if abs(det) < 1e-9:
                continue
            x0, y0 = screen[0]
            tex = face["uv_pixels"]
            z = [dot(p, normal) for p in corners]
            for y in range(max(low[1], math.floor(min(p[1] for p in screen))),
                           min(high[1], math.ceil(max(p[1] for p in screen)))):
                for x in range(max(low[0], math.floor(min(p[0] for p in screen))),
                               min(high[0], math.ceil(max(p[0] for p in screen)))):
                    dx, dy = x + .5 - x0, y + .5 - y0
                    u, v = (dx*b[1]-dy*b[0])/det, (a[0]*dy-a[1]*dx)/det
                    if not (0 <= u <= 1 and 0 <= v <= 1):
                        continue
                    height = z[0] + u*(z[1]-z[0]) + v*(z[3]-z[0])
                    if height < skin_depth-.03 or height <= depth.get((x, y), -math.inf):
                        continue
                    tx, ty = [int(tex[0][k] + u*(tex[1][k]-tex[0][k]) +
                                  v*(tex[3][k]-tex[0][k])) for k in (0, 1)]
                    color = texture.getpixel((min(tx,texture.width-1), min(ty,texture.height-1)))
                    if color[3]:
                        image.putpixel((x, y), color)
                        depth[x, y] = height


def outward_bracer(box, sleeve, wrap_edges):
    # Fit the rigid guard to the outside of the vanilla right sleeve. With the
    # original X offset the skin-depth test clips the guard's decorated face.
    vertices = box["vertices_transformed"]
    dx = min(p[0] for p in sleeve) - min(p[0] for p in vertices)
    depth_scale, depth_offset = 1., 0.
    if wrap_edges:
        # Meet both front and back at the corners of the worn sleeve.
        source_z = [p[2] for p in vertices]
        target_z = [p[2] for p in sleeve]
        depth_scale = (max(target_z) - min(target_z)) / (max(source_z) - min(source_z))
        depth_offset = min(target_z) - min(source_z) * depth_scale
    return {**box, "vertices_transformed": [(x + dx, y, z * depth_scale + depth_offset)
                                            for x, y, z in vertices],
            "faces": [f for f in box["faces"] if tuple(f["normal_local"]) != (1, 0, 0)]}


def bake_worn(layer, parts, texture, material):
    scale = 4
    image = Image.new("RGBA", (64*scale, 32*scale))
    dilation = .5 if layer == "inner" else 1.
    for root, (skin, offset) in SKIN.items():
        panel = bake_box(skin, offset, False, None, (dilation,)*3, IDENTITY, (64, 32))
        boxes = []
        for part in parts:
            if part["path"].split("/")[0] != root:
                continue
            if layer == "outer" and part["path"] == "right_arm/right_arm_main":
                wrap_edges = material in ("manaweave", "manasteel")
                boxes.extend(outward_bracer(box, panel["vertices_local"], wrap_edges)
                             for box in part["boxes"])
            else:
                boxes.extend(part["boxes"])
        for face in panel["faces"]:
            normal = face["normal_local"]
            pts = [panel["vertices_local"][i] for i in face["indices"]]
            paint_face(image, texture, (pts, face["uv_pixels"], normal), boxes,
                       dot(pts[0], normal) - dilation, scale)
        if root == "right_leg" and layer == "outer":
            boot = next(p for p in parts if p["path"] == root)["boxes"][0]
            fit_boot(image, texture, boot, panel, scale)
    return image


def fit_boot(image, texture, boot, panel, scale):
    """Map the original sole and its adjoining side edges onto the vanilla foot."""
    upstream = {face["direction"]: face for face in boot["faces"]}
    for target in panel["faces"]:
        normal = target["normal_local"]
        if normal[1] < 0:
            continue
        source = upstream[target["direction"]]
        us, vs = zip(*source["uv_pixels"])
        ut, vt = zip(*target["uv_pixels"])
        src = (int(min(us)), int(min(vs)), int(max(us)), int(max(vs)))
        dst = tuple(round(v * scale) for v in (min(ut), min(vt), max(ut), max(vt)))
        if normal[1] == 0:
            src = (src[0], src[3]-1, src[2], src[3])
            dst = (dst[0], dst[3]-scale, dst[2], dst[3])
        patch = texture.crop(src).resize((dst[2]-dst[0], dst[3]-dst[1]), Image.Resampling.NEAREST)
        image.paste(patch, dst)


def configure_items(text, material):
    for suffix, context, model in (("helmet","head","helmet"), ("chestplate","fixed","set")):
        name = f"{material}_{suffix}"
        start = text.index(f"\n  botania:{name}:\n")
        end = text.find("\n  botania:", start + 1)
        end = len(text) if end < 0 else end
        section = text[start:end]
        old = f"      type: minecraft:model\n      path: botania:item/{name}\n"
        new = (f"      type: minecraft:select\n      property: minecraft:display_context\n"
               f"      cases:\n        - when: {context}\n          model:\n"
               f"            type: minecraft:model\n            path: botania:item/extracted/{material}_{model}\n"
               f"      fallback:\n        type: minecraft:model\n        path: botania:item/{name}\n")
        if new in section:
            continue
        if section.count(old) != 1:
            raise ValueError(f"unexpected original model: {name}")
        section = section.replace(old, new)
        if suffix == "helmet":
            key = f"        asset_id: botania:{material}\n"
            if section.count(key) != 1:
                raise ValueError(f"unexpected helmet asset: {name}")
            section = section.replace(key, "")
        text = text[:start] + section + text[end:]
    return text


def bake_set(assets, name, data, texture):
    side = max(texture.size)
    atlas = Image.new("RGBA", (side, side))
    atlas.paste(texture, (0, 0))
    sprite = f"item/extracted/{name}"
    atlas_path = assets / "textures" / f"{sprite}.png"
    atlas_path.parent.mkdir(parents=True, exist_ok=True)
    helmet, full = [], []
    for layer, types in SLOT_PARTS.items():
        parts = data["layers"][layer]["parts"]
        for p in parts:
            slot = types.get(p["path"].split("/")[0])
            if slot:
                for box in p["boxes"]:
                    full.append(make_element(p, box, 16, side))
                    if slot == "helmet":
                        helmet.append(make_element(p, box, 4, side))
                        if p["path"] == "head/helm":
                            # Manasteel's open back is part of the original silhouette.
                            offsets = {} if name == "manasteel" else visor_interior(helmet[-1], texture, atlas)
                            full.extend(helmet_lining(full[-1], offsets))
                            helmet.extend(helmet_lining(helmet[-1], offsets))
        folder = "humanoid" if layer == "outer" else "humanoid_leggings"
        path = assets / "textures/entity/equipment" / folder / f"{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        bake_worn(layer, parts, texture, name).save(path)
    atlas.save(atlas_path)
    for suffix, elements, display in (
        ("helmet", helmet, {"head": {"scale": [1.6]*3}}),
        ("set", full, {"fixed": {"scale": [.43]*3, "rotation": [0, 155, 0]}}),
    ):
        write_json(assets / "models/item/extracted" / f"{name}_{suffix}.json",
                   {"textures": {"armor": "botania:"+sprite, "particle": "#armor"},
                    "elements": elements, "display": display})


def bake_upstream(assets, source):
    from extract_armor_geometry import JAVA_DIR, MODELS, TEXTURE_DIR, export_model
    for name, model in MODELS.items():
        java = f"{JAVA_DIR}/{model}.java"
        texture = f"{TEXTURE_DIR}/armor_{name}.png"
        data = export_model(name, (source / java).read_bytes(), java, (source / texture).read_bytes(), texture)
        with Image.open(source / texture) as image:
            bake_set(assets, name, data, image.convert("RGBA"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("geometry", type=Path)
    parser.add_argument("base_pack", type=Path)
    parser.add_argument("overlay", type=Path, help="separate output directory for the manual test")
    args = parser.parse_args()
    assets = args.overlay / "resourcepack/assets/botania"
    config = Path("configuration/items/generated_items.yml")
    items = (args.base_pack / config).read_text()
    equipment = ["equipments:"]
    for name in SETS:
        data = json.loads((args.geometry / "models" / f"{name}.json").read_text())
        texture_file = args.geometry / "upstream/textures" / data["texture"]["file"]
        if hashlib.sha256(texture_file.read_bytes()).hexdigest() != data["texture"]["sha256"]:
            raise ValueError(f"texture hash mismatch: {texture_file}")
        texture = Image.open(texture_file).convert("RGBA")
        bake_set(assets, name, data, texture)
        items = configure_items(items, name)
        equipment.extend([f"  botania:{name}:", "    type: component",
                          f"    humanoid: botania:{name}", f"    humanoid_leggings: botania:{name}"])
    (args.overlay / config).parent.mkdir(parents=True, exist_ok=True)
    (args.overlay / config).write_text(items)
    (args.overlay / "configuration/equipment.yml").write_text("\n".join(equipment)+"\n")


if __name__ == "__main__":
    main()
