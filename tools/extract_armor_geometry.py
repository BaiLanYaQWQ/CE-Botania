#!/usr/bin/env python3
"""Export Botania's four Minecraft 1.20.x armor models in their baked rest pose."""

import argparse
import hashlib
import json
import math
from pathlib import Path
import re
import struct
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
GEOMETRY_DIR = ROOT / "build/armor-geometry"
COMMIT = "4d2897f1a0036190aa1408a270bfe6c8083339d9"
REPOSITORY = "https://github.com/VazkiiMods/Botania"
RAW_URL = f"https://raw.githubusercontent.com/VazkiiMods/Botania/{COMMIT}/"
JAVA_DIR = "Xplat/src/main/java/vazkii/botania/client/model/armor"
TEXTURE_DIR = "Xplat/src/main/resources/assets/botania/textures/model"
MODELS = {
    "manasteel": "ManasteelArmorModel",
    "elementium": "ElementiumArmorModel",
    "terrasteel": "TerrasteelArmorModel",
    "manaweave": "ManaweaveRobeModel",
}
SOURCE_SHA256 = {
    "ManasteelArmorModel.java": "1e32d76d93bb86c343335a7e0870620b1bc99c0cb29a1a36e7684ac65f1d726c",
    "ElementiumArmorModel.java": "16f48eb9a650bf75fd12ca9172ce96cf4f3ec4d54eb2fb35fca0c5b6ff766125",
    "TerrasteelArmorModel.java": "7236f3bc3e6335a2e55dec927e59faa5d421c2f8d06b1af407d12cf7f6ff5109",
    "ManaweaveRobeModel.java": "90828c745d2d8ee3a2ada3f0e51948bf6d9d5351bd644c4be6b5227c4a810f85",
    "armor_manasteel.png": "17f5669c64f6c914ecb4e42522b0a4c522b3e360ad363acf0251d3b7c3dac3c1",
    "armor_elementium.png": "048f8c462723c2f431fdd0afe5dafc94e0813ccb7e6de3cb0b52dfae39c7fda8",
    "armor_terrasteel.png": "4d1be05054846dc6cd77aae248d27b07fa44015df2b7983d2dfd33e81f337d61",
    "armor_manaweave.png": "84bd8d9baa07f90dd6164fe1acce4d5373b0a236091b8cde1342cfaa1de4f380",
}
LAYER_METHODS = {"inner": "createInsideMesh", "outer": "createOutsideMesh"}
SLOTS = {
    "inner": {"legs": ["body", "left_leg", "right_leg"]},
    "outer": {
        "head": ["head", "hat"],
        "chest": ["body", "right_arm", "left_arm"],
        "feet": ["right_leg", "left_leg"],
    },
}
ZERO_VECTOR = (0.0, 0.0, 0.0)
IDENTITY = (
    (1, 0, 0, 0),
    (0, 1, 0, 0),
    (0, 0, 1, 0),
    (0, 0, 0, 1),
)

CHILD = re.compile(
    r'(?:var (\w+)\s*=\s*)?(\w+)\.addOrReplaceChild\(\s*"(\w+)"\s*,\s*'
    r'CubeListBuilder\.create\(\)(.*?)\s*,\s*(PartPose\..+)\)',
    re.DOTALL,
)
BUILDER_CALL = re.compile(r"\s*\.(\w+)\(([^()]*)\)")
DEFORMATION = re.compile(r"var (\w+)\s*=\s*new CubeDeformation\(([^()]*)\)")


def float32(value):
    """Preserve single-precision Java literals and cuboid bound arithmetic."""
    return struct.unpack(">f", struct.pack(">f", value))[0]


def number(expression):
    expression = expression.strip()
    if expression.startswith("-"):
        return -number(expression[1:])
    if "/" in expression:
        dividend, divisor = expression.split("/", 1)
        return float32(number(dividend) / number(divisor))
    if expression == "Mth.PI":
        return float32(math.pi)
    if not re.fullmatch(r"(?:\d+(?:\.\d*)?|\.\d+)[Ff]?", expression):
        raise ValueError(f"unsupported numeric expression {expression!r}")
    return float32(float(expression.rstrip("Ff")))


def split_args(arguments):
    return [arg.strip() for arg in arguments.split(",")] if arguments.strip() else []


def parse_pose(source):
    if source == "PartPose.ZERO":
        return ZERO_VECTOR, ZERO_VECTOR
    call = re.fullmatch(r"PartPose\.(\w+)\(([^()]*)\)", source, re.DOTALL)
    if call:
        operation, arguments = call.groups()
        values = tuple(number(arg) for arg in split_args(arguments))
        if operation == "offset" and len(values) == 3:
            return values, ZERO_VECTOR
        if operation == "rotation" and len(values) == 3:
            return ZERO_VECTOR, values
        if operation == "offsetAndRotation" and len(values) == 6:
            return values[:3], values[3:]
    raise ValueError(f"unsupported pose {source!r}")


def pose_matrix(offset, rotation):
    # ModelPart.translateAndRotate uses translation followed by rotationZYX.
    sx, sy, sz = [math.sin(angle) for angle in rotation]
    cx, cy, cz = [math.cos(angle) for angle in rotation]
    tx, ty, tz = offset
    return (
        (cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx, tx),
        (sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx, ty),
        (-sy, cy * sx, cy * cx, tz),
        (0, 0, 0, 1),
    )


def compose(parent, local):
    return tuple(tuple(sum(a * b for a, b in zip(row, column))
                       for column in zip(*local)) for row in parent)


def transform(matrix, point, homogeneous):
    return [sum(a * b for a, b in zip(row, (*point, homogeneous)))
            for row in matrix[:3]]


def bake_box(values, texture_offset, mirror, deformation_name, deformation, matrix, atlas):
    position, size = values[:3], values[3:]
    ax, ay, az = [float32(p - d) for p, d in zip(position, deformation)]
    bx, by, bz = [float32(float32(p + s) + d)
                  for p, s, d in zip(position, size, deformation)]
    if mirror:
        ax, bx = bx, ax
    local = [
        [ax, ay, az], [bx, ay, az], [bx, by, az], [ax, by, az],
        [ax, ay, bz], [bx, ay, bz], [bx, by, bz], [ax, by, bz],
    ]

    # Minecraft 1.20.1 ModelPart.Cube emits these six polygons in this order.
    # UV edges come from undeformed dimensions. The up polygon reverses V.
    u0, v0 = texture_offset
    dx, dy, dz = size
    u1 = float32(u0 + dz)
    u2 = float32(u1 + dx)
    u3 = float32(u2 + dx)
    u4 = float32(u2 + dz)
    u5 = float32(u4 + dx)
    v1 = float32(v0 + dz)
    v2 = float32(v1 + dy)
    polygons = (
        ("down", [5, 4, 0, 1], (u1, v0, u2, v1), (0, -1, 0)),
        ("up", [2, 3, 7, 6], (u2, v1, u3, v0), (0, 1, 0)),
        ("west", [0, 4, 7, 3], (u0, v1, u1, v2), (-1, 0, 0)),
        ("north", [1, 0, 3, 2], (u1, v1, u2, v2), (0, 0, -1)),
        ("east", [5, 1, 2, 6], (u2, v1, u4, v2), (1, 0, 0)),
        ("south", [4, 5, 6, 7], (u4, v1, u5, v2), (0, 0, 1)),
    )
    width, height = atlas
    faces = []
    for direction, indices, (left, top, right, bottom), normal in polygons:
        uv = [[right, top], [left, top], [left, bottom], [right, bottom]]
        if mirror:
            indices.reverse()
            uv.reverse()
            normal = (-normal[0], normal[1], normal[2])
        faces.append({
            "direction": direction,
            "indices": indices,
            "uv_pixels": uv,
            "uv": [[float32(u / width), float32(v / height)] for u, v in uv],
            "normal_local": normal,
            "normal_transformed": transform(matrix, normal, 0),
        })
    return {
        "origin": position,
        "size": size,
        "zero_size_axes": [axis for axis, length in zip("xyz", size) if length == 0],
        "deformation_explicit": deformation_name is not None,
        "deformation_source": deformation_name,
        "deformation": deformation,
        "mirror": mirror,
        "texture_offset": texture_offset,
        "vertices_local": local,
        "vertices_transformed": [transform(matrix, point, 1) for point in local],
        "faces": faces,
    }


def parse_builder(source, deformations, matrix, atlas):
    uv = (0, 0)
    mirror = False
    boxes = []
    remaining = source.strip()
    while remaining:
        call = BUILDER_CALL.match(remaining)
        if call is None:
            raise ValueError(f"unsupported cube builder chain {remaining!r}")
        operation, arguments = call.groups()
        args = split_args(arguments)
        if operation == "texOffs" and len(args) == 2:
            uv = tuple(int(arg) for arg in args)
        elif operation == "mirror" and args in ([], ["true"], ["false"]):
            mirror = args != ["false"]
        elif operation == "addBox" and len(args) in (6, 7):
            values = [number(arg) for arg in args[:6]]
            deformation_name = args[6] if len(args) == 7 else None
            if deformation_name is not None and deformation_name not in deformations:
                raise ValueError(f"undefined deformation {deformation_name!r}")
            deformation = deformations.get(deformation_name, ZERO_VECTOR)
            boxes.append(bake_box(values, uv, mirror, deformation_name, deformation, matrix, atlas))
        else:
            raise ValueError(f"unsupported cube builder call {call.group(0)!r}")
        remaining = remaining[call.end():].lstrip()
    return boxes


def parse_layer(source, method, layer, atlas):
    matches = re.findall(rf"public static MeshDefinition {method}\(\)\s*\{{([^{{}}]*)\}}", source)
    if len(matches) != 1:
        raise ValueError(f"expected one {method} definition")
    statements = [statement.strip() for statement in matches[0].split(";") if statement.strip()]
    if statements[-1:] != ["return mesh"]:
        raise ValueError(f"unsupported final statement in {method}")
    bindings = {"root": ("", IDENTITY)}
    deformations = {"CubeDeformation.NONE": ZERO_VECTOR}
    parts = {}
    for statement in statements[:-1]:
        if statement in ("var mesh = new MeshDefinition()", "var root = mesh.getRoot()"):
            continue
        deformation = DEFORMATION.fullmatch(statement)
        if deformation:
            name, arguments = deformation.groups()
            values = tuple(number(arg) for arg in split_args(arguments))
            if len(values) not in (1, 3):
                raise ValueError(f"unsupported deformation {statement!r}")
            deformations[name] = values * 3 if len(values) == 1 else values
            continue
        child = CHILD.fullmatch(statement)
        if child is None:
            raise ValueError(f"unsupported mesh statement {statement!r}")
        alias, parent_alias, name, builder, pose = child.groups()
        if parent_alias not in bindings:
            raise ValueError(f"unknown parent {parent_alias!r}")
        parent, parent_matrix = bindings[parent_alias]
        path = f"{parent}/{name}" if parent else name
        if path in parts:
            raise ValueError(f"duplicate part {path!r}")
        offset, rotation = parse_pose(pose)
        local = pose_matrix(offset, rotation)
        matrix = compose(parent_matrix, local)
        parts[path] = {
            "name": name,
            "path": path,
            "parent": parent or None,
            "pose_source": pose.strip(),
            "pivot": offset,
            "rotation_radians": rotation,
            "matrix_local": local,
            "matrix_transformed": matrix,
            "boxes": parse_builder(builder, deformations, matrix, atlas),
        }
        if alias:
            bindings[alias] = (path, matrix)
    return {
        "method": method,
        "equipment_slots": SLOTS[layer],
        "parts": list(parts.values()),
    }


def png_size(data):
    if data[:16] != b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR":
        raise ValueError("expected an original PNG atlas")
    return struct.unpack(">II", data[16:24])


def digest(data):
    return hashlib.sha256(data).hexdigest()


def export_model(set_name, java_data, java_path, png_data, texture_path):
    for source_path, data in ((java_path, java_data), (texture_path, png_data)):
        filename = Path(source_path).name
        actual = digest(data)
        if actual != SOURCE_SHA256[filename]:
            raise ValueError(f"{filename} SHA-256 {actual} does not match Botania commit {COMMIT}")
    atlas = png_size(png_data)
    if atlas != (64, 128):
        raise ValueError(f"unexpected Minecraft layer atlas size {atlas}")
    source = re.sub(r"/\*.*?\*/|//[^\n]*", "", java_data.decode("utf-8"), flags=re.DOTALL)
    return {
        "format_version": 1,
        "armor": set_name,
        "source": {
            "repository": REPOSITORY,
            "branch": "1.20.x",
            "commit": COMMIT,
            "java": java_path,
            "sha256": digest(java_data),
            "minecraft": "1.20.1",
        },
        "coordinates": {
            "unit": "model_pixel",
            "pixels_per_block": 16,
            "axes": "+X model left, +Y down, +Z back",
            "pose": "static baked PartPose",
            "matrices": "row-major, multiplying column vectors",
            "rotation": "Rz @ Ry @ Rx",
            "uv_origin": "top_left",
            "quad_triangle_corners": [[0, 1, 2], [0, 2, 3]],
        },
        "texture": {
            "file": Path(texture_path).name,
            "upstream_path": texture_path,
            "sha256": digest(png_data),
            "width": atlas[0],
            "height": atlas[1],
        },
        "layers": {layer: parse_layer(source, method, layer, atlas)
                   for layer, method in LAYER_METHODS.items()},
    }


def inputs(args, model, texture):
    java_path = f"{JAVA_DIR}/{model}.java"
    texture_path = f"{TEXTURE_DIR}/{texture}"
    if args.fetch:
        with urlopen(RAW_URL + java_path, timeout=30) as response:
            java_data = response.read()
        with urlopen(RAW_URL + texture_path, timeout=30) as response:
            png_data = response.read()
    else:
        java_data = (args.models_dir / f"{model}.java").read_bytes()
        png_data = (args.textures_dir / texture).read_bytes()
    return java_data, java_path, png_data, texture_path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--models-dir", type=Path, default=GEOMETRY_DIR / "upstream/java",
                        help="directory with the pinned official Java files")
    parser.add_argument("--textures-dir", type=Path, default=GEOMETRY_DIR / "upstream/textures",
                        help="directory with the pinned original armor_*.png atlases")
    parser.add_argument("--fetch", action="store_true",
                        help="download and save the pinned Java and PNG files in the input directories")
    parser.add_argument("--output-dir", type=Path, default=GEOMETRY_DIR / "models")
    args = parser.parse_args()

    outputs = {}
    source_files = {}
    for set_name, model in MODELS.items():
        texture = f"armor_{set_name}.png"
        try:
            java_data, java_path, png_data, texture_path = inputs(args, model, texture)
            data = export_model(set_name, java_data, java_path, png_data, texture_path)
        except (OSError, KeyError, ValueError, struct.error) as error:
            parser.exit(1, f"{set_name}: {error}\n")
        outputs[set_name] = json.dumps(data, ensure_ascii=False, indent=2, allow_nan=False) + "\n"
        source_files[args.models_dir / f"{model}.java"] = java_data
        source_files[args.textures_dir / texture] = png_data
    if args.fetch:
        for path, verified_data in source_files.items():
            if path.exists() and path.read_bytes() != verified_data:
                parser.exit(1, f"{path}: existing file differs from the pinned official input\n")
        for path, verified_data in source_files.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            try:
                with path.open("xb") as file:
                    file.write(verified_data)
            except FileExistsError:
                if path.read_bytes() != verified_data:
                    parser.exit(1, f"{path}: existing file differs from the pinned official input\n")
    args.output_dir.mkdir(parents=True, exist_ok=True)
    for set_name, encoded in outputs.items():
        target = args.output_dir / f"{set_name}.json"
        target.write_text(encoded, encoding="utf-8", newline="\n")
        print(f"{digest(encoded.encode('utf-8'))}  {target}")


if __name__ == "__main__":
    main()
