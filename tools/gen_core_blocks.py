#!/usr/bin/env python3
"""生成核心玩法方块的 CraftEngine 配置。

用法：python3 tools/gen_core_blocks.py [--check]
产物：pack/configuration/blocks/core_blocks.yml
      pack/resourcepack/assets/botania/models/block/alfheim_gate_x.json

发射器和花药台复用原树叶载体，由控制器显示。魔力池和符文祭坛用无碰撞载体，外观和玩家碰撞交给家具。
"""
from __future__ import annotations

import argparse
from decorative_blocks import is_removed_block
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "pack" / "configuration" / "blocks" / "core_blocks.yml"
MODELS = ROOT / "pack" / "resourcepack" / "assets" / "botania" / "models" / "block"

CARRIERS = [
    f"minecraft:{wood}_leaves[distance={distance},persistent=true,waterlogged=false]"
    for wood in ("oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
                 "mangrove", "cherry", "pale_oak")
    for distance in range(2, 7)
]

SPREADER_DIRECTIONS = ("north", "east", "south", "west", "up", "down")

CORE = [
    ("mana_pool", "mana_pool"),
    ("mana_spreader", "mana_spreader"),
    ("elven_spreader", "mana_spreader"),
    ("gaia_spreader", "mana_spreader"),
    ("redstone_spreader", "mana_spreader"),
    *((f"apothecary_{variant}", "petal_apothecary")
      for variant in ("default", "default_water", "desert", "forest", "fungal",
                      "mesa", "mountain", "plains", "swamp", "taiga",
                      "livingrock", "mossy", "deepslate")),
    ("runic_altar", "runic_altar"),
    *((block, "mana_pool") for block in ("diluted_pool", "fabulous_pool", "creative_pool")),
]


def display_state(carrier: str, renderer: str | None, indent: int) -> list[str]:
    lines = [
        f'state: "{carrier}"',
        "model: botania:block/empty",
        "transparent: true",
        "entity_culling: false",
    ]
    if renderer:
        lines.extend([
            "entity_renderer:",
            "  type: item_display",
            f"  item: botania:render/{renderer}",
            "  display_transform: none",
        ])
    return [" " * indent + line for line in lines]


def block_yaml(block: str, behavior: str, carriers: list[str]) -> list[str]:
    lines = [
        f"  botania:{block}:",
        "    behavior:",
        f"      type: botania:{behavior}",
    ]
    if behavior == "mana_spreader":
        lines.extend([
            "    states:",
            "      properties:",
            "        facing:",
            "          type: direction",
            "          default: north",
            "      appearances:",
        ])
        # 保持六向状态与旧世界映射一致，实际瞄准角由方块实体保存。
        for direction, carrier in zip(SPREADER_DIRECTIONS, carriers, strict=True):
            lines.append(f"        {direction}:")
            lines.extend(display_state(carrier, None, 10))
        lines.append("      variants:")
        for direction in SPREADER_DIRECTIONS:
            lines.extend([f"        'facing={direction}':", f"          appearance: {direction}"])
    else:
        lines.append("    state:")
        if behavior in ("mana_pool", "runic_altar"):
            lines.extend(["      auto_state:", "        type: sugar_cane", "        id: transparent",
                          "      transparent: true", "      entity_culling: false"])
        else:
            lines.extend(display_state(carriers[0], None, 6))

    lines.extend(["    settings:", "      support_shape: cobweb"])
    if block == "apothecary_default":
        lines.append("      name: '<lang:botania.block.apothecary_default>'")
    wood = behavior == "mana_spreader"
    sound = "wood" if wood else "stone"
    item = "apothecary_default" if block == "apothecary_default_water" else block
    lines.append("      sounds:")
    for event in ("break", "step", "place", "hit", "fall"):
        lines.append(f"        {event}: minecraft:block.{sound}.{event}")
    # Botania 1.21.1 的活木、梦境木、花药台和活石均无最低采掘等级。
    hardness, resistance = {"mana_spreader": (2.0, 2.0), "petal_apothecary": (3.5, 3.5),
                            "mana_pool": (2.0, 10.0), "runic_altar": (2.0, 10.0)}[behavior]
    if not wood:
        lines.extend(["      correct_tools:", "        - '#minecraft:pickaxes'", "      respect_tool_component: true"])
    lines.extend([
        f"      require_correct_tools: {'false' if wood else 'true'}",
        "      tags:", f"        - minecraft:mineable/{'axe' if wood else 'pickaxe'}",
        f"      hardness: {hardness}",
        f"      resistance: {resistance}",
        "      can_occlude: false",
        "      is_suffocating: false",
        "      is_view_blocking: false",
        "      fluid_state: false",
        "      friction: 0.6",
        f"      item: botania:{item}",
        "    loot:",
        "      pools:",
        "        - rolls: 1",
        "          entries:",
        "            - type: item",
        f"              item: botania:{item}",
    ])
    return lines


def machine_furniture() -> list[str]:
    # Each entry is (side, center x, bottom y, center z) in model pixels relative
    # to the block's bottom center. Leave no gap a player (width 9.6 px) can enter.
    # Exact shapes for items, mobs and projectiles are provided by MachineShapes.
    lines = ["", "  # 随机器加载的临时家具。交互、掉落和存档只由原方块持有。",
             "  botania:machine_body:", "    settings:", "      hit_times: 1", "    variants:"]

    def variant(name, boxes, model=False):
        lines.append(f"      {name}:")
        if model:
            lines.extend(["        elements:", "          - type: item_display",
                          f"            item: botania:render/{name}", "            position: '0,0.5,0'"])
        else:
            lines.append("        elements: []")
        lines.append("        hitboxes:")
        for side, x, y, z in boxes:
            lines.append("          - {type: shulker, scale: %g, position: '%g,%g,%g', peek: 0, "
                         "interactive: true, interaction_entity: true, blocks_building: false, "
                         "can_be_hit_by_projectile: false}" % (side/16, x/16, y/16, z/16))

    for name, height, wall in (("mana_pool", 8, 2), ("fabulous_pool", 8, 2),
                               ("diluted_pool", 6, 1), ("creative_pool", 10, 2)):
        edge = 8 - wall / 2
        rim = [(wall, x, height - wall, z) for x in (-edge, 0, edge)
               for z in (-edge, 0, edge) if x or z]
        for suffix in ("", "_full"):
            variant(name + suffix, [(wall, 0, 0, 0)] + rim, model=True)

    def corners(offset, y):
        return [(6, x, y, z) for x in (-offset, offset) for z in (-offset, offset)]

    variant("runic_altar", corners(3, 0) + corners(5, 6), model=True)
    for drum in ("drum_wild", "drum_canopy", "drum_gathering"):
        variant(drum, [(10, 0, y, 0) for y in (1, 5)])
    variant("forest_eye", [(8, 0, 4, 0)])
    variant("spawner_claw", [(2, x, 0, z) for x in (-5, 0, 5) for z in (-5, 0, 5)])
    variant("animated_torch", corners(5, 0))
    variant("hourglass", [(8, 0, y, 0) for y in (0, 5, 10.4)])
    variant("brewery", [(4, 0, y, 0) for y in (.8, 4, 8, 11.2)])
    for axis in ("x", "z"):
        variant("avatar_" + axis, [(6, off if axis == "z" else 0, y, off if axis == "x" else 0)
                                   for y in (0, 6, 11) for off in (-1.5, 1.5)])
    return lines


def alfheim_gate_x_json() -> str:
    gate = json.loads((MODELS / "alfheim_gate.json").read_text(encoding="utf-8"))
    # 将基准薄面绕方块中心旋转 90 度，北面转到东面。
    element, = gate["elements"]
    min_x, min_y, min_z = element["from"]
    max_x, max_y, max_z = element["to"]
    element["from"] = [16 - max_z, min_y, min_x]
    element["to"] = [16 - min_z, max_y, max_x]
    faces = element["faces"]
    element["faces"] = {"east": faces["north"], "west": faces["south"]}
    # 基准模型把坐标与简单面定义放在单行，这里沿用相同格式。
    model = json.dumps(gate, indent=2)
    for fields, indent in (({"from": element["from"], "to": element["to"]}, 6),
                           (element["faces"], 8)):
        for key, value in fields.items():
            expanded = json.dumps(value, indent=2).replace("\n", "\n" + " " * indent)
            model = model.replace(f'"{key}": {expanded}', f'"{key}": {json.dumps(value)}')
    return model + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="生成核心玩法方块及精灵门模型")
    parser.add_argument("--check", action="store_true", help="检查配置是否与生成结果一致")
    args = parser.parse_args()
    lines = [
        "# 核心玩法方块（tools/gen_core_blocks.py 生成，改脚本重跑，勿手改）。",
        "# 魔力池、符文祭坛使用无碰撞载体，由配套家具显示。",
        "",
        "blocks:",
    ]
    cursor = 0
    for block, behavior in CORE:
        need = len(SPREADER_DIRECTIONS) if behavior == "mana_spreader" else 1
        if cursor + need > len(CARRIERS):
            raise SystemExit(f"透明载体不够：需要 {cursor + need} 个")
        if not is_removed_block(f"botania:{block}"):
            lines.extend(block_yaml(block, behavior, CARRIERS[cursor:cursor + need]))
            if behavior == "mana_spreader" and block != "mana_spreader":
                lines.append("")
        # Preserve the visual carriers of the surviving machines.
        cursor += need
    lines.extend(["", "# 以下四种发射器和花药台家具仅供旧存档迁移。", "furniture:"])
    for name, behavior in CORE:
        if behavior != "mana_spreader":
            continue
        lines.extend([f"  botania:{name}:", "    settings:", f"      item: botania:{name}",
                      "      hit_times: 1", "      sounds:", "        place: minecraft:block.wood.place",
                      "        break: minecraft:block.wood.break", "    behaviors:", "      - type: botania:mana_spreader",
                      "    variants:"])
        for anchor, offset, drop in (("ground", "0,0.125,0", "0,0.5,0"),
                                      ("wall", "0,-0.375,0.5", "0,0,0.5"),
                                      ("ceiling", "0,-0.875,0", "0,-0.5,0")):
            lines.extend([f"      {anchor}:", "        elements: []", "        hitboxes:",
                          "          - type: shulker", "            scale: 0.75",
                          f"            position: '{offset}'", "            direction: up", "            peek: 0",
                          "            interactive: true", "            interaction_entity: true",
                          "            blocks_building: true", "            can_use_item_on: false",
                          "            can_be_hit_by_projectile: false", "            invisible: true",
                          f"        loot_spawn_offset: '{drop}'"])
        lines.extend(["    loot:", "      pools:", "        - rolls: 1", "          entries:",
                      "            - type: furniture_item", f"              item: botania:{name}"])
    lines.extend(["  botania:apothecary_default:", "    settings:", "      item: botania:apothecary_default",
                  "      hit_times: 1", "      sounds:", "        place: minecraft:block.stone.place",
                  "        break: minecraft:block.stone.break", "    behaviors:",
                  "      - type: botania:petal_apothecary", "    variants:"])
    # The basin is 12/16 wide and 16/16 high. CE's peek is sinusoidal, 39 gives 0.998 blocks.
    for variant, suffix in (("ground", ""), ("water", "_water")):
        lines.extend([f"      {variant}:", "        elements:", "          - type: item_display",
                      f"            item: botania:render/apothecary_default{suffix}",
                      "            position: '0,0.5,0'", "        hitboxes:", "          - type: shulker",
                      "            position: '0,0,0'", "            direction: up", "            scale: 0.75", "            peek: 39",
                      "            interactive: true", "            interaction_entity: true",
                      "            blocks_building: true", "            can_use_item_on: false",
                      "            can_be_hit_by_projectile: false", "            invisible: true",
                      "        loot_spawn_offset: '0,0.5,0'"])
    lines.extend(["    loot:", "      pools:", "        - rolls: 1", "          entries:",
                  "            - type: furniture_item", "              item: botania:apothecary_default"])
    lines.extend(machine_furniture())
    outputs = {
        OUT: "\n".join(lines) + "\n",
        MODELS / "alfheim_gate_x.json": alfheim_gate_x_json(),
    }
    different = []
    for path, content in outputs.items():
        expected = content.encode("utf-8")
        if not args.check:
            path.write_bytes(expected)
        elif not path.is_file() or path.read_bytes() != expected:
            different.append(path)
    if args.check:
        for path in different:
            print(f"生成结果不一致：{path.relative_to(ROOT)}", file=sys.stderr)
        return 1 if different else 0
    print(f"核心方块 {sum(not is_removed_block(f'botania:{block}') for block, _ in CORE)} 个")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
