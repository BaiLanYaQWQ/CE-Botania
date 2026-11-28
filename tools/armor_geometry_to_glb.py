#!/usr/bin/env python3
"""Convert exported Botania armor quads to self-contained glTF 2.0 files.

Usage: python3 tools/armor_geometry_to_glb.py [--preview]
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import struct
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "build" / "armor-geometry"
TRIANGLES = ((0, 1, 2), (0, 2, 3))


@dataclass
class Surface:
    component: str
    texture: Path
    positions: list[tuple[float, float, float]]
    uvs: list[tuple[float, float]]
    normal: tuple[float, float, float]


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def subtract(a, b):
    return tuple(x - y for x, y in zip(a, b))


def cross(a, b):
    x, y, z = a
    u, v, w = b
    return y * w - z * v, z * u - x * w, x * v - y * u


def unit(vector):
    length = math.sqrt(dot(vector, vector))
    return tuple(value / length for value in vector) if length else vector


def normal(positions):
    a, b, c = positions[:3]
    return unit(cross(subtract(b, a), subtract(c, a)))


class Glb:
    def __init__(self, title):
        self.data = bytearray()
        self.doc = {
            "asset": {"version": "2.0", "generator": Path(__file__).name},
            "scene": 0,
            "scenes": [{"name": title, "nodes": []}],
            "nodes": [], "meshes": [], "materials": [], "textures": [], "images": [],
            "samplers": [{"magFilter": 9728, "minFilter": 9728, "wrapS": 33071, "wrapT": 33071}],
            "bufferViews": [], "accessors": [],
        }

    def append(self, kind, item):
        index = len(self.doc[kind])
        self.doc[kind].append(item)
        return index

    def view(self, data, target=None):
        self.data.extend(bytes(-len(self.data) % 4))
        item = {"buffer": 0, "byteOffset": len(self.data), "byteLength": len(data)}
        if target is not None:
            item["target"] = target
        self.data.extend(data)
        return self.append("bufferViews", item)

    def accessor(self, rows, fmt, gl_type, target, bounds=False):
        size = len(rows[0])
        data = b"".join(struct.pack(f"<{size}{fmt}", *row) for row in rows)
        entry = {
            "bufferView": self.view(data, target), "count": len(rows),
            "componentType": gl_type, "type": {1: "SCALAR", 2: "VEC2", 3: "VEC3"}[size],
        }
        if bounds:
            # Calculate bounds from encoded float32 positions.
            columns = list(zip(*struct.iter_unpack(f"<{size}{fmt}", data)))
            entry.update(min=[min(col) for col in columns], max=[max(col) for col in columns])
        return self.append("accessors", entry)

    def material(self, path):
        image = self.append("images", {
            "name": path.stem, "mimeType": "image/png", "bufferView": self.view(path.read_bytes()),
        })
        texture = self.append("textures", {"name": path.stem, "sampler": 0, "source": image})
        return self.append("materials", {
            "name": path.stem, "alphaMode": "MASK", "alphaCutoff": 0.1,
            "pbrMetallicRoughness": {
                "baseColorTexture": {"index": texture}, "metallicFactor": 0, "roughnessFactor": 1,
            },
        })

    def primitive(self, surfaces, material):
        positions, uvs, normals, indices = [], [], [], []
        for surface in surfaces:
            start = len(positions)
            positions.extend(surface.positions)
            uvs.extend(surface.uvs)
            normals.extend([surface.normal] * 4)
            indices.extend((start + corner,) for tri in TRIANGLES for corner in tri)
        return {
            "attributes": {
                "POSITION": self.accessor(positions, "f", 5126, 34962, bounds=True),
                "NORMAL": self.accessor(normals, "f", 5126, 34962),
                "TEXCOORD_0": self.accessor(uvs, "f", 5126, 34962),
            },
            "indices": self.accessor(indices, "I", 5125, 34963),
            "material": material,
        }

    def write(self, path):
        self.doc["buffers"] = [{"byteLength": len(self.data)}]
        document = json.dumps(self.doc, ensure_ascii=False, separators=(",", ":")).encode()
        document += b" " * (-len(document) % 4)
        self.data.extend(bytes(-len(self.data) % 4))
        header = struct.pack("<4sII", b"glTF", 2, 28 + len(document) + len(self.data))
        path.write_bytes(header + struct.pack("<I4s", len(document), b"JSON") + document
                         + struct.pack("<I4s", len(self.data), b"BIN\x00") + self.data)


def write_model(path, surfaces):
    glb = Glb(path.stem)
    layers = {}
    for surface in surfaces:
        layers.setdefault(surface.component, {}).setdefault(surface.texture, []).append(surface)
    mesh_by_path = {}
    materials = {}
    for component, groups in layers.items():
        primitives = []
        for texture, group in groups.items():
            if texture not in materials:
                materials[texture] = glb.material(texture)
            primitives.append(glb.primitive(group, materials[texture]))
        mesh_by_path[component] = glb.append("meshes", {"name": component, "primitives": primitives})

    nodes = {}
    for component in mesh_by_path:
        parent = glb.doc["scenes"][0]["nodes"]
        prefix = ""
        for name in component.split("/"):
            prefix = f"{prefix}/{name}" if prefix else name
            if prefix not in nodes:
                entry = {"name": name, "children": []}
                if prefix in mesh_by_path:
                    entry["mesh"] = mesh_by_path[prefix]
                nodes[prefix] = glb.append("nodes", entry)
                parent.append(nodes[prefix])
            parent = glb.doc["nodes"][nodes[prefix]]["children"]
    for entry in glb.doc["nodes"]:
        if not entry["children"]:
            del entry["children"]
    glb.write(path)


def read_surfaces(model, textures_dir):
    provenance = model["texture"]
    texture = textures_dir / Path(provenance["file"]).name
    if hashlib.sha256(texture.read_bytes()).hexdigest() != provenance["sha256"]:
        raise ValueError(f"Texture does not match exported geometry: {texture}")
    for layer, slots in SLOT_PARTS.items():
        for part in model["layers"][layer]["parts"]:
            name = part["path"]
            slot = slots.get(name.split("/")[0])
            if slot is None:
                continue
            for box in part["boxes"]:
                # Minecraft y points down and north faces the viewer. Turn
                # about X to make glTF +Y up and +Z the front, preserving winding.
                positions = [(x / 16, -y / 16, -z / 16) for x, y, z in box["vertices_transformed"]]
                for face in box["faces"]:
                    corners = [positions[index] for index in face["indices"]]
                    x, y, z = face["normal_transformed"]
                    direction = unit((x, -y, -z))
                    if dot(normal(corners), direction) < -1e-6:
                        raise ValueError(f"Inward-facing quad in {slot}/{layer}/{name}")
                    yield Surface(f"{slot}/{layer}/{name}", texture, corners, face["uv"], direction)


SLOT_PARTS = {
    "outer": {
        "head": "helmet", "hat": "helmet",
        "body": "chestplate", "left_arm": "chestplate", "right_arm": "chestplate",
        "left_leg": "boots", "right_leg": "boots",
    },
    "inner": {"body": "leggings", "left_leg": "leggings", "right_leg": "leggings"},
}


def rasterize(image, depth, offset, points, uvs, texture, shade):
    a, b, c = points
    ab, ac = subtract(b, a), subtract(c, a)
    area = ab[0] * ac[1] - ab[1] * ac[0]
    if abs(area) < 1e-10:
        return

    ox, oy = offset
    min_x = max(0, math.floor(min(p[0] for p in points)))
    min_y = max(0, math.floor(min(p[1] for p in points)))
    max_x = min(len(depth[0]), math.ceil(max(p[0] for p in points)))
    max_y = min(len(depth), math.ceil(max(p[1] for p in points)))
    texels = texture.load()
    tw, th = texture.size
    auv, buv, cuv = uvs
    for y in range(min_y, max_y):
        for x in range(min_x, max_x):
            dx, dy = x + 0.5 - a[0], y + 0.5 - a[1]
            w1 = (dx * ac[1] - dy * ac[0]) / area
            w2 = (ab[0] * dy - ab[1] * dx) / area
            w0 = 1 - w1 - w2
            if min(w0, w1, w2) < -1e-9:
                continue
            z = w0 * a[2] + w1 * b[2] + w2 * c[2]
            if z <= depth[y][x]:
                continue
            u = int(tw * (w0 * auv[0] + w1 * buv[0] + w2 * cuv[0]))
            v = int(th * (w0 * auv[1] + w1 * buv[1] + w2 * cuv[1]))
            red, green, blue, alpha = texels[max(0, min(tw - 1, u)), max(0, min(th - 1, v))]
            if alpha >= 26:
                image[ox + x, oy + y] = (round(red * shade), round(green * shade), round(blue * shade))
                depth[y][x] = z


def render_view(canvas, offset, surfaces, textures, eye, center, scale, size):
    camera = unit(eye)
    right = unit(cross((0, 1, 0), camera))
    up = cross(camera, right)
    width, height = size
    depth = [[float("-inf")] * width for _ in range(height)]
    light = unit(tuple(0.75 * a + 0.55 * b - 0.35 * c for a, b, c in zip(camera, up, right)))

    for surface in surfaces:
        face_normal = surface.normal
        if dot(face_normal, camera) <= 0:
            continue
        shade = 0.66 + 0.34 * max(0, dot(face_normal, light))
        local = [subtract(position, center) for position in surface.positions]
        screen = [(width / 2 + scale * dot(p, right), height / 2 - scale * dot(p, up), dot(p, camera))
                  for p in local]
        for indices in TRIANGLES:
            rasterize(
                canvas, depth, offset, [screen[i] for i in indices], [surface.uvs[i] for i in indices],
                textures[surface.texture], shade,
            )


def write_preview(path, models):
    from PIL import Image, ImageDraw, ImageFont

    views = (
        ("Front", (0, 0, 1)), ("Front three-quarter", (0.65, 0.35, 1)),
        ("Side", (1, 0, 0)), ("Back three-quarter", (-0.65, 0.35, -1)),
    )
    width, height = 242, 292
    header, left = 62, 124
    image = Image.new("RGB", (left + width * len(views), header + height * len(models)), "#111923")
    draw = ImageDraw.Draw(image)
    font = ImageFont.load_default(size=15)
    draw.text((20, 12), "Botania armor geometry · original texture atlases", fill="#edf2f7",
              font=ImageFont.load_default(size=20))
    for col, (label, _) in enumerate(views):
        draw.text((left + width * col + width / 2, 47), label, fill="#a8b8c7", anchor="mm", font=font)
    points = [point for surfaces in models.values() for surface in surfaces for point in surface.positions]
    mins = [min(axis) for axis in zip(*points)]
    maxs = [max(axis) for axis in zip(*points)]
    center = tuple((lo + hi) / 2 for lo, hi in zip(mins, maxs))
    scale = min((height - 37) / (maxs[1] - mins[1]), (width - 25) / (maxs[0] - mins[0]))
    for row, (name, surfaces) in enumerate(models.items()):
        textures = {p: Image.open(p).convert("RGBA") for p in {s.texture for s in surfaces}}
        y = header + height * row
        draw.text((20, y + height / 2), name.capitalize(), fill="#edf2f7", anchor="lm", font=font)
        for col, (_, eye) in enumerate(views):
            x = left + width * col
            draw.rectangle((x + 1, y + 1, x + width - 2, y + height - 2), fill="#1b2734")
            render_view(image.load(), (x, y), surfaces, textures, eye, center, scale, (width, height))
    image.save(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--models-dir", type=Path, default=BUILD / "models")
    parser.add_argument("--textures-dir", type=Path, default=BUILD / "upstream" / "textures")
    parser.add_argument("--output-dir", type=Path, default=BUILD / "glb")
    parser.add_argument("--preview", action="store_true", help="Also render a multi-angle PNG using Pillow")
    args = parser.parse_args()
    names = ("manasteel", "elementium", "terrasteel", "manaweave")
    args.output_dir.mkdir(parents=True, exist_ok=True)
    models = {}
    for name in names:
        source = args.models_dir / f"{name}.json"
        surfaces = list(read_surfaces(json.loads(source.read_text(encoding="utf-8")), args.textures_dir))
        if not surfaces:
            raise ValueError(f"No visible armor faces in {source}")
        models[name] = surfaces
        path = args.output_dir / f"{name}.glb"
        write_model(path, surfaces)
        print(f"{path}: {len(surfaces)} quads")
    if args.preview:
        path = args.output_dir / "multi-angle-preview.png"
        write_preview(path, models)
        print(path)


if __name__ == "__main__":
    main()
