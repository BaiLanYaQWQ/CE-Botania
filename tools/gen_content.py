#!/usr/bin/env python3
"""把 Botania 上游清单生成为 CraftEngine 的物品 / 方块 / 语言配置。

用法：
    python3 tools/gen_content.py [--check]

输入：仓库中的方块状态、模型、物品标签及 tools/content_lang 中的语言快照
输出：pack/configuration/items/generated_items.yml
      pack/configuration/blocks/generated_blocks.yml
      pack/configuration/blocks/generated_stairs_*.yml、generated_slabs.yml
      pack/configuration/langs/zh_cn.yml、en_us.yml

约定：
  * 命名空间固定 botania，id 与上游一致，便于对照上游代码与配方。
  * 纯物品走 `model: minecraft:model path: botania:item/<id>`，保留上游图标。
  * 方块走 `blocks:` 段，楼梯与台阶根据原版状态配置物理行为和外观。
    核心玩法方块由 core_blocks.yml 提供。
  * 语言文件用 botania.item.<id> / botania.block.<id> 作为键。
"""
from __future__ import annotations

import argparse
import itertools
import json
import re
import sys
from pathlib import Path

from decorative_blocks import is_removed_block
from gen_connections import CONNECTION_TAGS, connection_kind, connection_render_models, connection_states
from gen_steps import display_rotation, STEP_TAGS, slab_loot, step_kind, step_output_paths, step_render_models, step_states
from gen_walls import WALL_TAG, is_wall, wall_render_models, wall_states

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "pack" / "resourcepack" / "assets" / "botania"
MODELS_DIR = ASSETS / "models"
CFG = ROOT / "pack" / "configuration"
LANG_DIR = ROOT / "tools" / "content_lang"

# 精灵门薄片是 CraftEngine 的渲染物品，由专门的配置注册。
RENDER_ONLY_ITEM_MODELS = {"alfheim_gate"}

# 上游物品名特殊字符清理：把 "Botania" 前缀之类剥掉不影响，保留原文。
NAMESPACE = "botania"

EXTRA_RENDER_MODELS = {
    "pump_head": ("pump_head", "pump"),
    "ender_eye_block_powered": ("ender_eye_block_powered", "ender_eye_block"),
    "mana_detector_powered": ("mana_detector_powered", "mana_detector"),
    **{f"crafty_crate_{key}": (f"crafty_crate_{key}", "crafty_crate")
       for key in ("1_1", "1_2", "1_3", "2_1", "2_2", "2_3", "3_1", "3_2", "donut")},
    "apothecary_default_water": ("apothecary_default_water", "apothecary_default"),
    **{f"{pool}_full": (f"{pool}_full", pool)
       for pool in ("mana_pool", "diluted_pool", "fabulous_pool", "creative_pool")},
    "alfheim_portal": ("alfheim_portal", "alfheim_portal"),
    "alfheim_portal_activated": ("alfheim_portal_activated", "alfheim_portal"),
    "alfheim_portal_block": ("alfheim_portal_activated", "alfheim_portal"),
    "alfheim_gate": ("alfheim_gate", "alfheim_portal"),
    "alfheim_gate_x": ("alfheim_gate_x", "alfheim_portal"),
}

DIRECTIONS = ("east", "north", "south", "west")
PYLON_LEAF_DISTANCE = {"mana_pylon": 1, "natura_pylon": 2, "gaia_pylon": 3}


def tripwire(*, attached: bool = True, powered: bool = False,
             directions: tuple[str, ...] = DIRECTIONS) -> str:
    flags = {"attached": attached, "disarmed": True}
    flags.update((direction, direction in directions) for direction in DIRECTIONS)
    flags["powered"] = powered
    state = ",".join(f"{key}={str(value).lower()}" for key, value in flags.items())
    return f"minecraft:tripwire[{state}]"


def load_lang(name: str) -> dict[str, str]:
    return json.loads((LANG_DIR / f"{name}.json").read_text(encoding="utf-8"))


def clean_name(raw: str) -> str:
    # 上游名称可能带颜色代码或格式说明，去掉 & 开头两位的样式码
    return re.sub(r"[&\u00a7].", "", raw).strip()


def yaml_str(s: str) -> str:
    if s == "":
        return "''"
    if re.fullmatch(r"[A-Za-z0-9_./\-]+", s):
        return s
    return "'" + s.replace("'", "''") + "'"


class Index:
    def __init__(self) -> None:
        self.item_models = sorted(path.stem for path in (MODELS_DIR / "item").glob("*.json")
                                  if path.stem not in RENDER_ONLY_ITEM_MODELS
                                  and not is_removed_block(f"{NAMESPACE}:{path.stem}"))
        self.blockstates = {
            path.stem: json.loads(path.read_text(encoding="utf-8"))
            for path in sorted((ASSETS / "blockstates").glob("*.json"))
            if not is_removed_block(f"{NAMESPACE}:{path.stem}")
        }
        self.item_set = set(self.item_models)
        self.block_set = set(self.blockstates)

    def default_model(self, block: str) -> str | None:
        """取方块的默认外观模型路径（不带 botania: 前缀）。"""
        d = self.blockstates.get(block)
        if not d:
            return None
        if "variants" in d:
            variants = d["variants"]
            # 优先空键，其次 normal，再次第一个
            for key in ("", "normal"):
                if key in variants:
                    return self._model_of(variants[key])
            return self._model_of(next(iter(variants.values())))
        if "multipart" in d:
            for part in d["multipart"]:
                m = self._model_of(part.get("apply"))
                if m:
                    return m
        return None

    @staticmethod
    def _model_of(v) -> str | None:
        if isinstance(v, list):
            for item in v:
                m = Index._model_of(item)
                if m:
                    return m
            return None
        if isinstance(v, dict):
            return v.get("model")
        return None



# 满方块常见的原版父模型；命中就按"整块"处理
FULL_PARENTS = ("minecraft:block/cube", "minecraft:block/block")


def resolve_model(path: str, depth: int = 0):
    """递归解析模型 parent 链，返回 (elements, vanilla_parent)。"""
    if depth > 12 or not path:
        return None, None
    ns, _, rel = path.partition(":")
    if ":" not in path:
        return None, f"minecraft:{path}"
    if ns == "minecraft":
        return None, path
    f = MODELS_DIR / (rel + ".json")
    if not f.is_file():
        return None, None
    try:
        d = json.loads(f.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return None, None
    if "elements" in d:
        return d["elements"], None
    parent = d.get("parent")
    if not parent:
        return None, None
    return resolve_model(parent, depth + 1)


def _chain_has_cross(path: str, depth: int = 0) -> bool:
    """沿 parent 链找 shapes/cross —— 花类模型的父模型都是它。"""
    if depth > 12 or not path:
        return False
    rel = path.replace("botania:", "")
    tail = rel.split("/")[-1]
    if tail in ("cross", "tinted_cross"):
        return True
    f = MODELS_DIR / (rel + ".json")
    if not f.is_file():
        return False
    try:
        d = json.loads(f.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return False
    return _chain_has_cross(d.get("parent", ""), depth + 1)


def geometry_of(idx: Index, name: str) -> str:
    """返回 full / cross / partial。"""
    model = idx.default_model(name)
    if not model:
        return "partial"
    if _chain_has_cross(model):
        return "cross"
    elements, vanilla = resolve_model(model)
    if vanilla:
        return "full" if vanilla.startswith(FULL_PARENTS) else "partial"
    if elements is None:
        return "partial"
    if len(elements) != 1:
        return "partial"
    e = elements[0]
    if e.get("from") == [0, 0, 0] and e.get("to") == [16, 16, 16] and not e.get("rotation"):
        return "full"
    # The prism is 16 high but only 8 wide. A solid carrier also hides its neighbours.
    return "partial"


def is_cross_model(model: str | None, idx: Index) -> bool:
    """花这类十字模型：条目 parent 指向 shapes/cross 或本身叫 cross。"""
    if not model:
        return False
    name = model.split("/")[-1]
    if name == "cross":
        return True
    p = MODELS_DIR / f"{model.split(':', 1)[-1]}.json"
    if not p.is_file():
        return False
    try:
        d = json.loads(p.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return False
    parent = d.get("parent", "")
    return parent.endswith("shapes/cross") or parent.endswith("block/cross")


# 核心玩法方块由 gen_core_blocks.py 生成，这里读取覆盖名单以避免重复注册。
CORE_OVERRIDES_FILE = CFG / "blocks" / "_core_overrides.txt"
FLOWER_IDS_FILE = CFG / "blocks" / "_flower_ids.txt"


def flower_ids() -> set[str]:
    """要有方块实体的花（插件里挂 botania:flower 行为）。"""
    if not FLOWER_IDS_FILE.is_file():
        return set()
    out = set()
    for line in FLOWER_IDS_FILE.read_text(encoding="utf-8").splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            # 清单里写的是带命名空间的 id（便于人读），生成器里比对的是裸名字
            out.add(line.split(":", 1)[-1])
    return out


def core_overrides() -> set[str]:
    if not CORE_OVERRIDES_FILE.is_file():
        return set()
    out = set()
    for line in CORE_OVERRIDES_FILE.read_text(encoding="utf-8").splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            # 清单里写的是带命名空间的 id（便于人读），生成器里比对的是裸名字
            out.add(line.split(":", 1)[-1])
    return out


TAGS_FILE = ROOT / "plugin" / "src" / "main" / "resources" / "data" / "tags.json"


def item_tags() -> dict[str, list[str]]:
    """tag -> 成员 反过来：每个物品挂上它所属的标签。

    配方里大量用 `#botania:livingwood_logs` 这种引用，物品没挂 tag 就匹配不上。
    """
    if not TAGS_FILE.is_file():
        return {}
    raw = json.loads(TAGS_FILE.read_text(encoding="utf-8"))

    def expand(tag: str, depth: int = 0) -> list[str]:
        """把标签递归展开成实际物品：上游有 botania:petals -> botania:petals/white 这种嵌套。"""
        if depth > 8:
            return []
        out: list[str] = []
        for member in raw.get(tag, []):
            if not isinstance(member, str):
                continue
            name = member[1:] if member.startswith("#") else member
            if name in raw:                      # 子标签：继续往下钻
                out.extend(expand(name, depth + 1))
            else:
                out.append(member)
        return out

    reverse: dict[str, list[str]] = {}
    for tag in raw:
        for item in expand(tag):
            if isinstance(item, str) and not item.startswith("#"):
                reverse.setdefault(item, []).append(tag)
    return reverse


def mana_ring_model(name: str) -> list[str]:
    base = f"botania:item/{name}"
    lines = ["      type: minecraft:select", "      property: minecraft:display_context",
             "      cases:", "        - when: gui", "          model:",
             "            type: minecraft:composite", "            models:",
             "              - type: minecraft:model", f"                path: {base}",
             "              - type: minecraft:range_dispatch",
             "                property: minecraft:custom_model_data", "                index: 1",
             "                fallback:", "                  type: minecraft:model",
             "                  path: botania:item/mana_bar/0", "                entries:"]
    for width in range(1, 14):
        lines.extend([f"                  - threshold: {width}", "                    model:",
                      "                      type: minecraft:model",
                      f"                      path: botania:item/mana_bar/{width}",
                      "                      tints:", "                        - type: minecraft:custom_model_data",
                      "                          index: 0", "                          default: 16711680"])
    return lines + ["      fallback:", "        type: minecraft:model", f"        path: {base}"]


BOW_DRAW = {"livingwood_bow": (13, 18), "crystal_bow": (3.5, 6.5, 8, 9)}


def brew_model(name: str) -> list[str]:
    def tinted(path: str, indent: str) -> list[str]:
        return [indent + line for line in ["type: minecraft:model", f"path: botania:item/{path}",
                "tints:", "  - type: minecraft:constant", "    value: 16777215",
                "  - type: minecraft:custom_model_data", "    index: 0", f"    default: {0x989898}"]]

    lines = ["      type: minecraft:range_dispatch", "      property: minecraft:custom_model_data",
             "      index: 0", "      fallback:", *tinted(name, "        "), "      entries:"]
    for stage in range(1, 4 if name == "brew_vial" else 6):
        lines.extend([f"        - threshold: {stage}", "          model:", *tinted(f"{name}_{stage}", "            ")])
    return lines


def bow_model(name: str) -> list[str]:
    base = f"botania:item/{name}"
    lines = ["      type: minecraft:condition", "      property: minecraft:using_item",
             "      on_false:", "        type: minecraft:model", f"        path: {base}",
             "      on_true:", "        type: minecraft:range_dispatch", "        property: minecraft:use_duration",
             "        fallback:", "          type: minecraft:model", f"          path: {base}_pulling_1",
             "        entries:"]
    for stage, threshold in enumerate(BOW_DRAW[name], 2):
        lines.extend([f"          - threshold: {threshold}", "            model:",
                      "              type: minecraft:model", f"              path: {base}_pulling_{stage}"])
    return lines


def gen_items(idx: Index, en: dict[str, str], zh: dict[str, str], skip: set[str]) -> tuple[str, dict, dict]:
    lines: list[str] = [
        "# 纯物品（tools/gen_content.py 生成，勿手改）。",
        "# 图标直接引用上游 models/item/*.json，保留原版分层与手持模型。",
        "items:",
    ]
    en_out: dict[str, str] = {}
    zh_out: dict[str, str] = {}
    tags = item_tags()
    for name in idx.item_models:
        if SKIP_FLOWER(name):
            continue
        if name.endswith("_active"):
            continue  # 激活态是渲染中间产物，不作为独立物品
        if name in idx.block_set:
            continue  # 方块物品由方块段生成
        if name in skip:
            continue
        key_en = en.get(f"item.botania.{name}") or en.get(f"block.botania.{name}") or name
        key_zh = zh.get(f"item.botania.{name}") or zh.get(f"block.botania.{name}") or key_en
        en_out[f"{NAMESPACE}.item.{name}"] = clean_name(key_en)
        zh_out[f"{NAMESPACE}.item.{name}"] = clean_name(key_zh)

        lines.append(f"  {NAMESPACE}:{name}:")
        lines.append(f"    material: {base_material(name)}")
        lines.append("    model:")
        material, _, piece = name.rpartition("_")
        if material in ARMOR_DEFENSE and piece == "helmet":
            lines.extend(["      type: minecraft:select", "      property: minecraft:display_context",
                          "      cases:", "        - when: head", "          model:",
                          "            type: minecraft:model", f"            path: botania:item/extracted/{material}_helmet",
                          "      fallback:", "        type: minecraft:model", f"        path: botania:item/{name}"])
        elif name in ("brew_vial", "brew_flask"):
            lines.extend(brew_model(name))
        elif name in BOW_DRAW:
            lines.extend(bow_model(name))
        elif name in ("mana_ring", "mana_ring_greater"):
            lines.extend(mana_ring_model(name))
        elif name in ("lexicon", "lexicon_elven"):
            lines.extend(["      type: minecraft:select", "      property: minecraft:display_context",
                          "      cases:", "        - when: [firstperson_righthand, firstperson_lefthand]",
                          "          model:", "            type: minecraft:model",
                          f"            path: botania:item/held/{name}", "      fallback:",
                          "        type: minecraft:model", f"        path: botania:item/{name}"])
        else:
            lines.append("      type: minecraft:model")
            lines.append(f"      path: {NAMESPACE}:item/{name}")
        if name in ("mana_tablet", "blood_pendant", "incense_stick"):
            default_tint = {"blood_pendant": 0xC6000E, "incense_stick": 0x989898}.get(name, 0xFFFFFF)
            lines.extend(["      tints:", "        - type: minecraft:constant", "          value: 16777215",
                          "        - type: minecraft:custom_model_data", "          index: 0",
                          f"          default: {default_tint}"])
        lines.append("    data:")
        lines.append(
            f"      item_name: '<!i><white><lang:{NAMESPACE}.item.{name}>'"
        )
        if name == "elementium_axe":
            lines.extend(["      components:", "        minecraft:weapon:",
                          "          item_damage_per_attack: 1", "          disable_blocking_for_seconds: 5.0"])
        if name in ("elementium_shears", "king_key", "flugel_eye", "infinite_fruit"):
            seconds, animation = {"flugel_eye": (2, "bow"), "infinite_fruit": (1.6, "eat")}.get(name, (3600, "bow"))
            lines.extend(["      components:", "        minecraft:consumable:",
                          f"          consume_seconds: {seconds}", f"          animation: {animation}",
                          "          sound: minecraft:intentionally_empty", "          has_consume_particles: false"])
        if name in ("blood_pendant", "incense_stick"):
            lines.extend(["      lore:", "        - '<!i><light_purple><lang:botaniamisc.notInfused>'"])
        if name in ("manasteel_pick", "elementium_pickaxe", "glass_pickaxe"):
            lines.extend(["      use_cooldown:", "        seconds: 0.25", f"        cooldown_group: botania:{name}"])
        if unstackable(name):
            lines.append("      max_stack_size: 1")
        # 泰拉工具：上游 TERRASTEEL(2300, 9, 4, 4, 26)
        if name in ("terra_sword", "terra_pick", "terra_axe"):
            lines.append("      max_damage: 2300")
            lines.append("      enchantable:")
            lines.append("        value: 26")
        if name in BOW_DRAW:
            lines.append("      max_damage: 500")
        if name == "glass_pickaxe":
            lines.extend(["      repairable:", "        items: minecraft:glass", "      attribute_modifiers:"])
            for attr, value in (("attack_damage", 1), ("attack_speed", -1)):
                lines.extend([f"        - type: minecraft:{attr}", f"          id: minecraft:base_{attr}",
                              f"          amount: {value}", "          operation: add_value", "          slot: mainhand"])
        stats = tool_stats(name)
        if stats is not None:
            # 耐久与附魔能力按上游表
            lines.append(f"      max_damage: {stats[1]}")
            lines.append("      enchantable:")
            lines.append(f"        value: {stats[2]}")
            armor_slot = ARMOR_SLOT.get(next((suffix for suffix in ARMOR_SLOT
                                              if name.endswith(suffix)), ""), None)
            armor_asset = None
            if armor_slot is not None:
                armor_asset = (name.replace("_helmet", "").replace("_chestplate", "")
                               .replace("_leggings", "").replace("_boots", ""))
                kind = name.rsplit("_", 1)[-1]
                if armor_asset in ARMOR_DEFENSE:
                    defense = ARMOR_DEFENSE[armor_asset][kind]
                    modifiers = {"armor": defense}
                    if armor_asset == "terrasteel":
                        modifiers.update(armor_toughness=3, knockback_resistance=defense / 20)
                    lines.append("      attribute_modifiers:")
                    for attribute, amount in modifiers.items():
                        lines.extend([f"        - type: minecraft:{attribute}",
                                      f"          id: botania:{armor_slot}_{attribute}",
                                      f"          amount: {amount}", "          operation: add_value",
                                      f"          slot: {armor_slot}"])
                lines.append("      equippable:")
                lines.append(f"        slot: {armor_slot}")
                if armor_asset in ARMOR_DEFENSE:
                    sound = {"terrasteel": "diamond", "manaweave": "leather"}.get(armor_asset, "iron")
                    lines.append(f"        equip_sound: minecraft:item.armor.equip_{sound}")
                if armor_asset in ARMOR_DEFENSE and kind != "helmet":
                    lines.append(f"        asset_id: botania:{armor_asset}")
        digging = tool_digging(name) if stats or name in ("terra_pick", "terra_axe") else None
        if digging:
            blocks, speed = digging
            tier = "wooden" if name == "glass_pickaxe" else "diamond"
            if name.startswith("terra_"):
                tier, speed = "netherite", 9.0
            # 先判采收等级，只有匹配对应采掘标签的方块才享受材料速度。
            lines.extend(["      tool:", "        default_mining_speed: 1.0",
                          "        damage_per_block_break: 1", "        rules:",
                          f"          - blocks: '#minecraft:incorrect_for_{tier}_tool'",
                          "            correct_for_drops: false", f"          - blocks: '{blocks}'",
                          f"            speed: {speed}", "            correct_for_drops: true"])
        if name in ("manasteel_pick", "elementium_pickaxe", "glass_pickaxe"):
            lines.extend(["    behavior:", "      type: botania:torch_pickaxe"])
        owned = set(tags.get(f"{NAMESPACE}:{name}", []))
        if digging:
            owned.add("minecraft:" + digging[0].rsplit("/", 1)[1] + "s")
        repair_set = ARMOR_REPAIR.get(name)
        if owned or repair_set or name == "livingwood_twig":
            lines.append("    settings:")
            if repair_set:
                lines.extend(["      anvil_repair_item:", "        - target:"])
                lines.extend(f"            - botania:{repair_set}_{part}" for part in ARMOR_DURA_BASE)
                lines.append("          percent: 0.25")
            if name == "livingwood_twig":
                lines.extend(["      anvil_repair_item:", "        - target:"])
                lines.extend(f"            - botania:{bow}" for bow in BOW_DRAW)
                lines.append("          percent: 0.25")
            if owned:
                lines.append("      tags:")
                for tag in sorted(owned):
                    lines.append(f"        - {tag}")
    return "\n".join(lines) + "\n\n", en_out, zh_out



def gen_render_items(names: list[str], idx: Index) -> str:
    """非满方块要建实体来渲染，这里给每个方块造一个"只用来显示"的物品。

    物品 id 是 botania:render/<方块名>，模型直接指向方块模型，
    玩家不会在背包里见到它（不进分类）。
    """
    lines = [
        "# 实体渲染用的外观物品（tools/gen_content.py 生成，勿手改）。",
        "items:",
    ]
    for name in names:
        if SKIP_FLOWER(name) or name in EXTRA_RENDER_MODELS:
            continue
        if connection_kind(name):
            for renderer, model in connection_render_models(name, idx.blockstates[name]).items():
                lines.extend(render_item(renderer, model, name))
            continue
        if is_wall(name):
            for renderer, model in wall_render_models(name, idx.blockstates[name]).items():
                lines.extend(render_item(renderer, model, name))
            continue
        if step_kind(name):
            for renderer, model in step_render_models(name, idx.blockstates[name]).items():
                lines.extend(render_item(renderer, model, name))
            continue
        model = idx.default_model(name) or ""
        if name.endswith("_double_flower"):
            lines.extend(render_item(f"render/{name}_top", f"botania:block/{name}_top", name))
        if name in PYLON_LEAF_DISTANCE:
            # Keep the CE renderer index for discovery of existing pylons in saved chunks.
            lines.extend(render_item(f"render/{name}", "botania:block/empty", name))
            for part in ("ring", "crystal"):
                lines.extend(render_item(f"render/{name}_{part}", f"botania:block/{name}_{part}", name))
            continue
        if name.startswith("potted_"):
            definition = json.loads((MODELS_DIR / (model.split(":", 1)[-1] + ".json")).read_text())
            plant = definition["textures"]["plant"]
            lines.extend(render_item(f"render/{name}", f"botania:block/potted_plant/{name}", name,
                                     plant_texture=plant))
        else:
            lines.extend(render_item(f"render/{name}", model, name))
    for machine, layers in {"hourglass": ("sand", "red_sand", "soul_sand", "mana_powder"),
                            "avatar": ("dirt", "divining", "fire", "missile", "rainbow", "tornado")}.items():
        for layer in layers:
            part = f"{machine}_{layer}"
            lines.extend(render_item(f"render/{part}", "botania:block/" + part, machine))
    for name, (model, translation) in EXTRA_RENDER_MODELS.items():
        lines.append("")
        lines.extend(render_item(f"render/{name}", f"botania:block/{model}", translation))
    return "\n".join(lines) + "\n"



def render_item(name: str, model: str, translation: str, *, plant_texture: str | None = None) -> list[str]:
    generation = []
    if plant_texture is not None:
        generation = ["      generation:", "        parent: botania:block/shapes/potted_plant",
                      "        textures:", f"          plant: {plant_texture}"]
    return [
        f"  {NAMESPACE}:{name}:",
        "    material: paper",
        "    model:",
        "      type: minecraft:model",
        f"      path: {model}",
        *generation,
        "    data:",
        f"      item_name: '<!i><white><lang:{NAMESPACE}.block.{translation}>'",
    ]


def gen_block_items(idx: Index, en: dict, zh: dict, skip: set[str]) -> str:
    """给每个方块注册配套的物品（block_item 行为）。

    `blocks:` 段里的 `settings.item` 只说明"这个方块掉落哪个物品"，
    并不会创建物品 —— 物品必须在 `items:` 段里自己定义，否则合成配方里
    引用 `botania:livingrock` 会被判成"物品不存在"。
    """
    tags = item_tags()
    lines = [
        "# 方块物品（tools/gen_content.py 生成，勿手改）。",
        "# behavior: block_item 把物品和 blocks: 段里的方块绑在一起。",
        "items:",
    ]
    names = sorted(set(idx.block_set) | set(skip))
    for name in names:
        if SKIP_FLOWER(name):
            continue
        if name not in idx.block_set:
            continue
        key_en = en.get(f"block.botania.{name}") or name
        key_zh = zh.get(f"block.botania.{name}") or key_en
        lines.append(f"  {NAMESPACE}:{name}:")
        lines.append(f"    material: {base_material(name)}")
        # 优先用上游的物品模型；没有就退回方块模型
        if name in idx.item_set:
            lines.append("    model:")
            lines.append("      type: minecraft:model")
            lines.append(f"      path: {NAMESPACE}:item/{name}")
        else:
            model = idx.default_model(name) or f"botania:block/{name}"
            lines.append("    model:")
            lines.append("      type: minecraft:model")
            lines.append(f"      path: {model}")
        lines.append("    data:")
        lines.append(f"      item_name: '<!i><white><lang:{NAMESPACE}.block.{name}>'")
        lines.append("    behavior:")
        item_behavior = ("double_high_block_item" if name.endswith("_double_flower")
                         else "botania:slab_item" if step_kind(name) == "slab" else "block_item")
        lines.append(f"      type: {item_behavior}")
        lines.append(f"      block: {NAMESPACE}:{name}")
        owned = tags.get(f"{NAMESPACE}:{name}")
        if owned:
            lines.append("    settings:")
            lines.append("      tags:")
            for tag in sorted(owned):
                lines.append(f"        - {tag}")
        del key_en, key_zh
    lines.append("")
    lines.extend(render_item("alfheim_portal_block", "botania:block/alfheim_gate", "alfheim_portal"))
    lines.extend(["    settings:", "      tags:", "        - botania:no_item"])
    return "\n".join(lines) + "\n"


# Full collision without opaque note-block face culling. These slots are separate
# from the portal, pylon and spreader leaf states. Render translucent pixels as items.
GLASS_CARRIERS = {
    "elf_glass": "azalea_leaves[distance=4",
    "mana_glass": "azalea_leaves[distance=5",
    "bifrost": "azalea_leaves[distance=6",
    "bifrost_perm": "flowering_azalea_leaves[distance=4",
}


def luminance(name: str) -> int:
    # Pinned BotaniaBlocks properties, including variants copied from the first colour.
    if name in GLASS_CARRIERS or name in {"prism", "mana_flame"} or name.endswith("_shiny_flower"):
        return 15
    if name.endswith("_mushroom"):
        return 3
    if name.startswith("glimmering_"):
        return 8 if "stripped" in name else 12
    return 0


def carrier_plan(idx: Index, flowers: set[str]) -> dict[str, str]:
    """暂不给花分配原版方块状态。

    曾经试过占用原版小花/树苗/甘蔗来让花"用方块模型渲染"，结果和 CraftEngine
    自带默认资源包（fairy_flower 等）抢状态，还把玩家种的原版花变成 Botania 花。
    现在统一回到"共享透明载体 + 实体渲染"，宁可渲染上妥协，也不劫持原版方块。
    """
    return {}


def item_display(renderer: str, indent: int, carrier: str | None = None) -> list[str]:
    if carrier == "minecraft:flower_pot":
        # 共用原版可见盆体，显示实体只补上土面以上的植物。
        lines = [f'state: "{carrier}"', "model: minecraft:block/flower_pot"]
    elif carrier:
        lines = [f'state: "{carrier}"', "model: botania:block/empty"]
    else:
        lines = ["auto_state:", "  type: sugar_cane", "  id: transparent"]
    if carrier != "minecraft:flower_pot":
        lines.append("transparent: true")
    lines.extend([
        "entity_culling: false",
        "entity_renderer:",
        "  type: item_display",
        f"  item: botania:render/{renderer}",
        "  display_transform: none",
    ])
    return [" " * indent + line for line in lines]


def portal_states(property_name: str, off: tuple[str, str, str],
                  on: tuple[str, str, str]) -> list[str]:
    lines = [
        "    states:",
        "      properties:",
        f"        {property_name}:",
        "          type: boolean",
        "          default: false",
        "      appearances:",
    ]
    for appearance, carrier, renderer in (off, on):
        lines.append(f"        {appearance}:")
        lines.extend(item_display(renderer, 10, carrier))
    lines.extend([
        "      variants:",
        f"        '{property_name}=false':",
        f"          appearance: {off[0]}",
        f"        '{property_name}=true':",
        f"          appearance: {on[0]}",
    ])
    return lines


def tall_flower(name):
    lines = ["    behavior:", "      type: double_high_block",
             "    states:", "      properties:", "        half:", "          type: double_block_half",
             "          default: lower", "      appearances:"]
    for half, renderer in (("lower", name), ("upper", name + "_top")):
        lines.append(f"        {half}:")
        lines.extend(item_display(renderer, 10))
        lines.append("            rotation: '0,180,0'")
    lines.extend(["      variants:", "        'half=lower':", "          appearance: lower",
                  "        'half=upper':", "          appearance: upper"])
    lines.extend(special_block_settings(name, "grass", 0.0, 0.0, require_correct_tools=False))
    lines.extend(block_loot(name))
    lines.extend(["              conditions:", "                - type: match_block_property",
                  "                  properties:", "                    half: lower"])
    return lines


def moving_device(name):
    # The Java controller owns moving parts. No second static hourglass or torch.
    facing = name in ("avatar", "animated_torch")
    lines = ["    behavior:", f"      type: botania:{name}", "    states:", "      properties:"]
    if facing:
        lines.extend(["        facing:", "          type: horizontal_direction", "          default: north"])
    lines.extend(["        waterlogged:", "          type: boolean", "          default: false", "      appearances:"])
    # ItemDisplay applies a half-turn to a north-facing block model.
    directions = {"north": 180, "east": 90, "south": 0, "west": 270} if facing else {"": 180}
    variants = []
    for direction, angle in directions.items():
        for wet in ("false", "true"):
            key = (f"facing={direction}," if facing else "") + "waterlogged=" + wet
            lines.append(f"        '{key}':")
            # A waterlogged, faceless lichen cannot be placed by vanilla survival players.
            carrier = ("minecraft:glow_lichen[down=false,east=false,north=false,south=false,up=false,west=false,waterlogged=true]"
                       if wet == "true" else None)
            appearance = item_display(name, 10, carrier)
            if name not in ("hourglass", "animated_torch"):
                lines.extend(appearance)
                lines.append(f"            rotation: '0,{angle},0'")
            else:
                lines.extend(appearance[:appearance.index("          entity_culling: false")])
            variants.extend([f"        '{key}':", f"          appearance: '{key}'",
                             "          settings:", "            fluid_state: " + ("water" if wet == "true" else "false")])
    lines.append("      variants:")
    lines.extend(variants)
    # 上游沙漏可用镐加速，但不要求正确工具掉落。火把瞬间破坏。
    sound, hardness, resistance, tool, required = {
        "hourglass": ("metal", 2.0, 2.0, "pickaxe", False),
        "spawner_claw": ("metal", 3.0, 3.0, "pickaxe", True),
        "forest_eye": ("metal", 5.0, 10.0, "pickaxe", True),
        "animated_torch": ("wood", 0.0, 0.0, None, False),
    }.get(name, ("wood", 2.0, 2.0, "axe", False))
    lines.extend(special_block_settings(name, sound, hardness, resistance, require_correct_tools=required))
    if tool:
        lines.extend(["      tags:", f"        - minecraft:mineable/{tool}"])
    if required:
        lines.extend(["      correct_tools:", "        - '#minecraft:pickaxes'"])
    lines.extend(block_loot(name))
    return lines


def stateful_device(name, props, *, wet=True, sound="wood", hardness=2.0, resistance=2.0,
                    facing_angles=None, keep_solid=False, label=False,
                    luminance=None, loot_item=None, render=True, no_loot=False):
    """带若干状态属性、只靠方块实体驱动的设备。

    props 为 (属性名, 类型, 默认值, 取值列表) 的序列，顺序决定状态键的书写顺序。
    """
    lines = ["    behavior:", f"      type: botania:{name}", "    states:", "      properties:"]
    for prop, kind, default, _ in props:
        lines.extend([f"        {prop}:", f"          type: {kind}", f"          default: {default}"])
    lines.append("      appearances:")
    names = [p[0] for p in props]
    for combo in itertools.product(*(p[3] for p in props)):
        values = dict(zip(names, combo))
        key = ",".join(f"{prop}={str(value).lower() if isinstance(value, bool) else value}"
                       for prop, value in zip(names, combo))
        lines.append(f"        '{key}':")
        if keep_solid:
            lines.extend(["          auto_state: solid", f"          model: botania:block/{name}"])
            continue
        water = wet and values.get("waterlogged") is True
        carrier = ("minecraft:glow_lichen[down=false,east=false,north=false,south=false,up=false,west=false,waterlogged=true]"
                   if water else None)
        if not render:
            if carrier:
                lines.extend([f'          state: "{carrier}"', "          model: botania:block/empty",
                              "          transparent: true"])
            else:
                lines.extend(["          auto_state:", "            type: sugar_cane",
                              "            id: transparent", "          model: botania:block/empty",
                              "          transparent: true"])
            continue
        appearance = item_display(name, 10, carrier)
        facing = values.get("facing")
        if facing_angles is not None and facing in facing_angles:
            angle = facing_angles[facing]
        else:
            angle = 180
        appearance.append(f"            rotation: '0,{angle},0'")
        lines.extend(appearance)
    lines.append("      variants:")
    for combo in itertools.product(*(p[3] for p in props)):
        values = dict(zip(names, combo))
        key = ",".join(f"{prop}={str(value).lower() if isinstance(value, bool) else value}"
                       for prop, value in zip(names, combo))
        lines.extend([f"        '{key}':", f"          appearance: '{key}'"])
        if wet and values.get("waterlogged") is True:
            lines.extend(["          settings:", "            fluid_state: water"])
    needs_pick = name in {"tiny_planet_block", "spark_changer", "pump"}
    settings = special_block_settings(name, sound, hardness, resistance,
                                      require_correct_tools=needs_pick, label=label)
    if needs_pick or name == "prism":
        settings.extend(["      tags:", "        - minecraft:mineable/pickaxe"])
    if needs_pick:
        settings.extend(["      correct_tools:", "        - '#minecraft:pickaxes'", "      respect_tool_component: true"])
    if luminance is not None:
        settings.insert(2, f"      luminance: {luminance}")
    lines.extend(settings)
    if loot_item is None:
        if no_loot:
            lines.append("    loot: {}")
        else:
            lines.extend(block_loot(name))
    else:
        lines.extend([
            "    loot:", "      pools:", "        - rolls: 1", "          entries:",
            f"            - type: item", f"              item: {loot_item}",
        ])
    return lines


def special_block_settings(name: str, sound: str, hardness: float, resistance: float,
                           *, fluid_state: bool = True, label: bool = False,
                           require_correct_tools: bool | None = None,
                           events: tuple[str, ...] = ("break", "step", "place", "hit", "fall")) -> list[str]:
    lines = ["    settings:", "      support_shape: cobweb"]
    if label:
        lines.append(f"      name: '<lang:botania.block.{name}>'")
    lines.append("      sounds:")
    lines.extend(f"        {event}: minecraft:block.{sound}.{event}" for event in events)
    lines.extend([
        f"      hardness: {hardness}",
        f"      resistance: {resistance}",
    ])
    if require_correct_tools is not None:
        lines.append(f"      require_correct_tools: {str(require_correct_tools).lower()}")
    lines.extend([
        "      can_occlude: false",
        "      is_suffocating: false",
        "      is_view_blocking: false",
    ])
    if fluid_state:
        lines.append("      fluid_state: false")
    lines.append(f"      item: botania:{name}")
    return lines


def block_loot(name: str) -> list[str]:
    return [
        "    loot:",
        "      pools:",
        "        - rolls: 1",
        "          entries:",
        "            - type: item",
        f"              item: {NAMESPACE}:{name}",
    ]


def gen_blocks(idx: Index, en: dict[str, str], zh: dict[str, str], skip: set[str]) -> tuple[dict[str, str], dict, dict]:
    flowers = flower_ids()
    plant_carriers = carrier_plan(idx, flowers)
    lines: list[str] = [
        "# 方块（tools/gen_content.py 生成，勿手改）。",
        "# 整块方块走 solid + 方块模型；小模型方块走透明载体 + 实体渲染",
        "# （用音符盒当载体的话，客户端会按整块剔除它下方方块的顶面）。",
        "blocks:",
    ]
    block_files = {"blocks/generated_blocks.yml": lines}
    step_paths = step_output_paths(idx.block_set)
    wall_names = sorted(name for name in idx.block_set if is_wall(name))
    wall_paths = {name: f"blocks/generated_walls_{i // 3 + 1}.yml" for i, name in enumerate(wall_names)}
    en_out: dict[str, str] = {}
    zh_out: dict[str, str] = {}
    block_tags = item_tags()
    for name in sorted(idx.block_set):
        if SKIP_FLOWER(name):
            continue
        if name in skip:
            # 核心方块的配置由 gen_core_blocks.py 生成，仍需生成物品名，
            # 否则方块物品会显示成翻译键原文 botania.block.xxx
            key_en = en.get(f"block.botania.{name}") or name
            key_zh = zh.get(f"block.botania.{name}") or key_en
            en_out[f"{NAMESPACE}.block.{name}"] = clean_name(key_en)
            zh_out[f"{NAMESPACE}.block.{name}"] = clean_name(key_zh)
            continue
        geometry = geometry_of(idx, name)
        steps = step_kind(name)
        connections = connection_kind(name)
        wall = is_wall(name)
        model = "botania:block/crafty_crate" if name == "crafty_crate" else idx.default_model(name)
        if not model:
            continue
        model = model.replace("botania:", "")
        key_en = en.get(f"block.botania.{name}") or name
        key_zh = zh.get(f"block.botania.{name}") or key_en
        en_out[f"{NAMESPACE}.block.{name}"] = clean_name(key_en)
        zh_out[f"{NAMESPACE}.block.{name}"] = clean_name(key_zh)

        if connections:
            lines = block_files.setdefault("blocks/generated_connections.yml", [
                "# 玻璃板、栅栏与栅栏门（tools/gen_content.py、tools/gen_connections.py 生成）。",
                "blocks:",
            ])
        elif wall:
            lines = block_files.setdefault(wall_paths[name], [
                "# 石墙（tools/gen_content.py、tools/gen_walls.py 生成，勿手改）。",
                "blocks:",
            ])
        elif steps:
            lines = block_files.setdefault(step_paths[name], [
                "# 楼梯与台阶（tools/gen_content.py、tools/gen_steps.py 生成，勿手改）。",
                "blocks:",
            ])
        else:
            lines = block_files["blocks/generated_blocks.yml"]
        lines.append(f"  {NAMESPACE}:{name}:")
        if name.endswith("_double_flower"):
            lines.extend(tall_flower(name))
            continue
        if name == "cell_block":
            lines.extend(["    behavior:", "      type: botania:cell_block", "    state:",
                          "      auto_state: solid", "      model: botania:block/cell_block",
                          "    settings:", "      push_reaction: destroy", "      sounds:"])
            for action in ("break", "step", "place", "hit", "fall"):
                lines.append(f"        {action}: minecraft:block.wool.{action}")
            lines.extend(["      hardness: 0.0", "      resistance: 0.0", "      require_correct_tools: false",
                          "      item: botania:cell_block"])
            lines.extend(block_loot(name))
            lines.extend(["              conditions:", "                - type: enchantment",
                          "                  predicate: minecraft:silk_touch>=1"])
            continue
        if name in ("hourglass", "avatar", "animated_torch", "drum_wild", "drum_canopy",
                    "drum_gathering", "forest_eye", "spawner_claw"):
            lines.extend(moving_device(name))
            continue
        if name == "tiny_planet_block":
            lines.extend(stateful_device(name, [
                ("waterlogged", "boolean", "false", [False, True]),
            ], sound="deepslate", hardness=20.0, resistance=100.0))
            continue
        if name == "spark_changer":
            lines.extend(stateful_device(name, [
                ("waterlogged", "boolean", "false", [False, True]),
                ("powered", "boolean", "true", [False, True]),
            ], sound="stone", hardness=2.0, resistance=10.0))
            continue
        if name == "prism":
            lines.extend(stateful_device(name, [
                ("waterlogged", "boolean", "false", [False, True]),
                ("powered", "boolean", "false", [False, True]),
                ("has_lens", "boolean", "false", [False, True]),
            ], sound="glass", hardness=0.3, resistance=0.3, luminance=15))
            continue
        if name == "pump":
            lines.extend(stateful_device(name, [
                ("waterlogged", "boolean", "false", [False, True]),
                ("facing", "horizontal_direction", "south", ["north", "east", "south", "west"]),
                ("powered", "boolean", "false", [False, True]),
                ("active", "boolean", "false", [False, True]),
            ], sound="stone", hardness=2.0, resistance=10.0,
                facing_angles={"north": 180, "east": 90, "south": 0, "west": 270}))
            continue
        if name == "mana_flame":
            lines.extend(stateful_device(name, [
                ("waterlogged", "boolean", "false", [False, True]),
            ], sound="wool", hardness=0.0, resistance=0.0, luminance=15,
                render=False, no_loot=True))
            continue
        if name == "enchanter":
            lines.extend(stateful_device(name, [
                ("facing", "axis", "x", ["x", "y", "z"]),
            ], wet=False, keep_solid=True, sound="stone", hardness=3.0, resistance=5.0,
                luminance=15, loot_item="minecraft:lapis_block"))
            continue
        if name == "alfheim_portal":
            lines.extend(["    behavior:", "      type: botania:alfheim_portal"])
            # 核心是完整方块，树叶载体提供整格碰撞并保留实体渲染。
            closed_carrier = "minecraft:azalea_leaves[distance=2,persistent=true,waterlogged=false]"
            open_carrier = "minecraft:azalea_leaves[distance=3,persistent=true,waterlogged=false]"
            lines.extend(portal_states(
                "open",
                ("closed", closed_carrier, name),
                ("open", open_carrier, "alfheim_portal_activated"),
            ))
            lines.extend(special_block_settings(name, "stone", 1.5, 3.0, fluid_state=False))
            lines.extend(block_loot(name))
            lines.append("")
            continue
        if name == "terra_plate":
            lines.extend(["    behavior:", "      type: botania:terra_plate", "    state:"])
            # 下半关闭的活板门与上游凝聚板的 16×3×16 碰撞相同。
            plate_carrier = "minecraft:iron_trapdoor[facing=north,half=bottom,open=false,powered=true,waterlogged=false]"
            lines.extend(item_display(name, 6, plate_carrier))
            lines.extend(special_block_settings(name, "metal", 3.0, 10.0, label=True))
            lines.append("")
            continue
        if name == "incense_plate":
            lines.extend(["    behavior:", "      type: botania:incense_plate", "    states:", "      properties:",
                          "        facing:", "          type: horizontal_direction", "          default: south",
                          "        waterlogged:", "          type: boolean", "          default: false", "      appearances:"])
            variants = []
            for facing, model in idx.blockstates[name]["variants"].items():
                for wet in ("false", "true"):
                    variant = f"{facing},waterlogged={wet}"
                    variants.append(variant)
                    lines.append(f"        '{variant}':")
                    carrier = f"minecraft:iron_trapdoor[{facing},half=bottom,open=false,powered=true,waterlogged={wet}]"
                    lines.extend(item_display(name, 10, carrier))
                    lines.append(f"            rotation: {display_rotation(model)}")
            lines.append("      variants:")
            for variant in variants:
                lines.extend([f"        '{variant}':", f"          appearance: '{variant}'"])
                if variant.endswith("=true"):
                    lines.extend(["          settings:", "            fluid_state: water"])
            lines.extend(special_block_settings(name, "wood", 2.0, 2.0, require_correct_tools=False))
            lines.extend(block_loot(name))
            continue
        if name == "bellows":
            lines.extend([
                "    behavior:",
                "      type: botania:bellows",
                "    states:",
                "      properties:",
                "        facing:",
                "          type: horizontal_direction",
                "          default: south",
                "      appearances:",
            ])
            rotations = {"north": 0, "east": 270, "south": 180, "west": 90}
            for facing, angle in rotations.items():
                lines.append(f"        {facing}:")
                lines.extend(item_display(name, 10))
                lines.append(f"            rotation: '0,{angle},0'")
            lines.append("      variants:")
            for facing in rotations:
                lines.extend([f"        'facing={facing}':", f"          appearance: {facing}"])
            lines.extend(special_block_settings(name, "stone", 1.5, 3.0, require_correct_tools=False))
            lines.extend(block_loot(name))
            continue
        if name in ("brewery", "bifrost", "ender_eye_block", "mana_detector", "mana_distributor", "mana_void",
                    "turntable", "open_crate", "crafty_crate"):
            lines.extend(["    behavior:", f"      type: botania:{name}"])
        elif name == "pure_daisy":
            # 纯洁雏菊自己有方块实体（净化相邻方块），不走普通产魔花那套
            lines.append("    behavior:")
            lines.append("      type: botania:pure_daisy")
        elif name in flowers:
            lines.append("    behavior:")
            lines.append("      type: botania:flower")
        elif geometry == "cross":
            # 野花（神秘花、发光花、蘑菇…）：只做"能不能站住"的判定，不建方块实体
            lines.append("    behavior:")
            lines.append("      type: botania:ground_plant")
        if not steps and not connections and not wall:
            lines.append("    state:")
        if connections:
            lines.extend(connection_states(name, connections, idx.blockstates[name]))
        elif wall:
            lines.extend(wall_states(name, idx.blockstates[name]))
        elif steps:
            lines.extend(step_states(name, steps, idx.blockstates[name]))
        elif geometry == "cross" and name in plant_carriers:
            # 有专属 0 碰撞载体：直接盖方块模型，材质完整、能穿过去、不遮挡
            lines.append(f"      state: \"{plant_carriers[name]}\"")
            lines.append(f"      model: {NAMESPACE}:{model}")
        elif name in GLASS_CARRIERS:
            carrier = f"minecraft:{GLASS_CARRIERS[name]},persistent=true,waterlogged=false]"
            lines.extend(item_display(name, 6, carrier))
        elif geometry == "full":
            lines.append("      auto_state: solid")
            lines.append(f"      model: {NAMESPACE}:{model}")
        else:
            carrier = None
            if name.startswith("potted_"):
                carrier = "minecraft:flower_pot"
            elif name in PYLON_LEAF_DISTANCE:
                distance = PYLON_LEAF_DISTANCE[name]
                carrier = f"minecraft:flowering_azalea_leaves[distance={distance},persistent=true,waterlogged=false]"
            lines.extend(item_display(name, 6, carrier))
            lines.append("        scale: 1.0")
            lines.append("        translation: '0,0,0'")
            lines.append("        rotation: '0,180,0'")
        tool_tags = []
        lines.append("    settings:")
        if light := luminance(name):
            lines.append(f"      luminance: {light}")
        if not steps and not connections and not wall:
            lines.append("      support_shape: cobweb")
        if geometry == "cross" or name in flowers:
            # 和原版花一样：一碰就碎、不需要工具、音效用草方块那套
            lines.append("      sounds:")
            for event in ("break", "step", "place", "hit", "fall"):
                lines.append(f"        {event}: minecraft:block.grass.{event}")
            lines.append("      hardness: 0.0")
            lines.append("      resistance: 0.0")
            lines.append("      require_correct_tools: false")
        else:
            kind = tool_kind(name)
            # 音效按材质走：不设的话 CE 会沿用载体方块（音符盒/玻璃）的声音，
            # 挖石头听起来像敲玻璃，甚至没声。
            sound_group = "wood" if kind == "axe" or name in ("open_crate", "crafty_crate", "turntable") else "stone"
            if name == "enchanted_soil":
                sound_group = "grass"
            elif name in GLASS_CARRIERS or name == "prism":
                sound_group = "glass"
            lines.append("      sounds:")
            for event, suffix in (("break", "break"), ("step", "step"),
                                  ("place", "place"), ("hit", "hit"), ("fall", "fall")):
                if sound_group == "glass" and event != "break":
                    # Vanilla GLASS uses the stone sound group except when broken.
                    lines.append(f"        {event}: minecraft:block.stone.{suffix}")
                else:
                    lines.append(f"        {event}: minecraft:block.{sound_group}.{suffix}")
            if name == "enchanted_soil":
                lines.extend(["      hardness: 0.6", "      resistance: 0.6", "      require_correct_tools: false"])
                tool_tags = ["minecraft:mineable/shovel"]
            elif name == "brewery":
                lines.extend(["      hardness: 2.0", "      resistance: 10.0", "      require_correct_tools: true",
                              "      correct_tools:", "        - '#minecraft:pickaxes'"])
                tool_tags = ["minecraft:mineable/pickaxe"]
            elif kind == "pickaxe":
                # 和石头一样：要镐子，空手打不下来
                lines.append("      hardness: 1.5")
                lines.append("      resistance: 6.0")
                lines.append("      require_correct_tools: true")
                lines.append("      correct_tools:")
                lines.append("        - '#minecraft:pickaxes'")
                tool_tags = ["minecraft:mineable/pickaxe", "minecraft:needs_stone_tool"]
            elif kind == "axe":
                # 和木头一样：空手也能掉，但斧子更快
                lines.append("      hardness: 2.0")
                lines.append("      resistance: 3.0")
                lines.append("      require_correct_tools: false")
                tool_tags = ["minecraft:mineable/axe"]
            else:
                lines.append("      hardness: 1.5")
                lines.append("      resistance: 3.0")
                lines.append("      require_correct_tools: false")
                tool_tags = []
        if connections or wall or name in GLASS_CARRIERS:
            lines.extend(["      can_occlude: false", "      is_suffocating: false", "      is_view_blocking: false"])
        elif geometry != "full" and not steps:
            lines.append("      can_occlude: false")
            lines.append("      is_suffocating: false")
            lines.append("      is_view_blocking: false")
            lines.append("      fluid_state: false")
        owned = list(block_tags.get(f"{NAMESPACE}:{name}", []))
        if steps:
            owned.append(STEP_TAGS[steps])
        if connections:
            owned.extend(CONNECTION_TAGS[connections])
        if wall:
            owned.append(WALL_TAG)
        # 工具标签 + 物品标签合并写一个 tags 段（写两个会后者覆盖前者）
        all_tags = sorted(set(tool_tags if geometry != "cross" and name not in flowers else [])
                          | set(owned))
        if all_tags:
            lines.append("      tags:")
            for tag in all_tags:
                lines.append(f"        - {tag}")
        lines.append(f"      item: {NAMESPACE}:{name}")
        if wild_flower(name) or name == "bifrost":
            # 临时彩虹桥无掉落。野花不掉方块：原版是打掉直接掉花瓣（插件里的 PetalDropListener 负责）
            lines.append("    loot: {}")
        elif name == "enchanted_soil":
            lines.extend([
                "    loot:", "      pools:", "        - rolls: 1", "          entries:",
                "            - type: item", "              item: minecraft:dirt",
            ])
        elif steps == "slab":
            lines.extend(slab_loot(name))
        else:
            lines.extend(block_loot(name))

    lines = block_files["blocks/generated_blocks.yml"]
    lines.extend(["", "  botania:alfheim_portal_block:"])
    lines.extend(portal_states(
        "along_x",
        ("along_z", tripwire(attached=False, directions=("east",)), "alfheim_gate"),
        ("along_x", tripwire(attached=False, directions=("north",)), "alfheim_gate_x"),
    ))
    lines.extend(special_block_settings("alfheim_portal_block", "glass", 0.0, 0.0,
                                        events=("break", "place", "hit")))
    return {path: "\n".join(data) + "\n\n" for path, data in block_files.items()}, en_out, zh_out



# 0 碰撞 + 不遮挡的原版方块状态池。
# 花用它们做载体，就能"用方块模型渲染"（材质完整）同时保留"能穿过去"的手感。
# 每个状态只能绑一个模型，所以一个花一个格子，不够的才退回共享甘蔗 + 实体渲染。
PLANT_CARRIERS: list[str] = [
    # 原版小花（16）
    "minecraft:dandelion", "minecraft:poppy", "minecraft:blue_orchid",
    "minecraft:allium", "minecraft:azure_bluet", "minecraft:red_tulip",
    "minecraft:orange_tulip", "minecraft:white_tulip", "minecraft:pink_tulip",
    "minecraft:oxeye_daisy", "minecraft:cornflower", "minecraft:lily_of_the_valley",
    "minecraft:wither_rose", "minecraft:torchflower",
    "minecraft:closed_eyeblossom", "minecraft:open_eyeblossom",
    # 树苗（8）
    "minecraft:oak_sapling", "minecraft:spruce_sapling", "minecraft:birch_sapling",
    "minecraft:jungle_sapling", "minecraft:acacia_sapling",
    "minecraft:dark_oak_sapling", "minecraft:cherry_sapling",
    "minecraft:pale_oak_sapling",
    # 短草 / 蕨 / 灌木（4）
    "minecraft:short_grass", "minecraft:fern",
    "minecraft:dead_bush", "minecraft:torch",
    # 甘蔗（16 个 age）
] + [f"minecraft:sugar_cane[age={i}]" for i in range(16)] + [
    # 海泡菜（8）
] + [f"minecraft:sea_pickle[pickles={p},waterlogged=false]" for p in (1, 2, 3, 4)] + [
    # 小麦（8 个 age）
] + [f"minecraft:wheat[age={i}]" for i in range(8)] + [
    # 甜菜（4 个 age）
] + [f"minecraft:beetroots[age={i}]" for i in range(4)]


# 不可堆叠的东西：法杖、饰品类。上游这些物品的 maxStackSize 都是 1。
UNSTACKABLE_HINTS = (
    "wand", "twig_wand", "rod", "ring", "pendant", "belt", "charm", "cloak",
    "halo", "talisman", "monocle", "lexicon", "tablet",
    "slingshot", "astrolabe", "sextant", "clip", "cacophonium", "dice",
    "obedience_stick", "incense_stick", "flower_bag", "bauble_box",
    "spark_changer", "temperance_stone", "diva_charm", "black_hole_talisman",
    "third_eye", "flight_tiara", "tiny_planet", "monocle", "crafting_halo", "auto_crafting_halo",
    "laputa_shard", "goddess_charm", "keep_ivy", "itemfinder",
    "astrolabe", "sextant", "clip", "open_bucket", "slime_bottle",
    "ender_dagger", "crystal_bow",
    "livingwood_bow", "mana_gun", "star_sword", "thunder_sword",
    "terra_sword", "mana_mirror", "infinite_fruit", "king_key", "flugel_eye",
    "pool_minecart",
)


def unstackable(name: str) -> bool:
    return any(hint in name for hint in UNSTACKABLE_HINTS)


TOOL_HINTS = ("sword", "pick", "axe", "shovel", "hoe", "shears", "bow", "helmet",
              "chestplate", "leggings", "boots", "rod", "wand", "lens", "ring",
              "pendant", "belt", "charm", "cloak", "halo", "talisman", "flask",
              "vial", "brew", "spark", "divining", "sextant", "astrolabe", "slingshot",
              "dice", "monocle", "clip", "twig_wand", "cacophonium", "horn_", "drum_")

MATERIAL_HINTS = ("petal", "rune", "dust", "ingot", "quartz", "diamond", "pearl",
                  "seed", "nugget", "cloth", "pattern", "dye", "mana_powder",
                  "manaweave", "spark_upgrade", "will", "lotus", "mantle")

FLOWER_HINTS = ("mystical_flower", "shiny_flower", "double_flower", "mushroom",
                "floating_flower", "floating_", "_chibi")


# 物品的"底层材质"：工具/护甲直接用原版同类物品当底，
# 这样挖掘速度、攻击力、护甲值、耐久全都是原版的正确行为，只需要换外观和名字。
MATERIAL_MAP = {
    "_pick": "iron_pickaxe",
    "_pickaxe": "iron_pickaxe",
    "_sword": "iron_sword",
    "_axe": "iron_axe",
    "_shovel": "iron_shovel",
    "_hoe": "iron_hoe",
    "_shears": "shears",
    "_helmet": "iron_helmet",
    "_chestplate": "iron_chestplate",
    "_leggings": "iron_leggings",
    "_boots": "iron_boots",
}


# 上游 BotaniaAPIImpl.java 里的真实数值：
#   ManasteelTier(300, 6.2F, 2, 3, 20)  —— 耐久/挖掘速度/攻击加成/挖掘等级/附魔能力
#   铁的是      (250, 6.0F, 2, 2, 14)，所以魔钢是"耐久更高、挖掘快一点、钻石级挖掘等级"
TOOL_STATS = {
    "_pick": ("iron_pickaxe", 300),
    "_pickaxe": ("iron_pickaxe", 300),
    "_sword": ("iron_sword", 300),
    "_axe": ("iron_axe", 300),
    "_shovel": ("iron_shovel", 300),
    "_hoe": ("iron_hoe", 300),
    "_shears": ("shears", 238),
}

# 上游 ManasteelTier / ElementiumTier / TerrasteelTier 的耐久与附魔能力
MATERIAL_STATS = {
    "manasteel": {"tool": 300, "enchant": 20, "armor_enchant": 18},
    "elementium": {"tool": 720, "enchant": 20, "armor_enchant": 18},
    "terrasteel": {"tool": 2300, "enchant": 26, "armor_enchant": 26},
    "manaweave": {"tool": 0, "enchant": 0, "armor_enchant": 18},
}
# 上游 BotaniaAPIImpl.ArmorMaterial 的耐久倍率。
ARMOR_DURA_BASE = {"helmet": 11, "chestplate": 16, "leggings": 15, "boots": 13}
ARMOR_MULT = {"manasteel": 16, "elementium": 18, "terrasteel": 34, "manaweave": 5}

ARMOR_DEFENSE = {material: dict(zip(ARMOR_DURA_BASE, values)) for material, values in (
    ("manasteel", (2, 6, 5, 2)), ("elementium", (2, 6, 5, 2)),
    ("terrasteel", (3, 8, 6, 3)), ("manaweave", (1, 3, 2, 1)),
)}
ARMOR_REPAIR = {"manasteel_ingot": "manasteel", "elementium_ingot": "elementium",
                "terrasteel_ingot": "terrasteel", "manaweave_cloth": "manaweave"}


def armor_material(name: str):
    for material in MATERIAL_STATS:
        if name.startswith(material + "_"):
            return material
    return None


def tool_stats(name: str):
    """返回 (底层材质, 耐久上限, 附魔能力)。"""
    if name == "elementium_shears":
        return "shears", 238, 20
    if name == "glass_pickaxe":
        return "iron_pickaxe", 125, 10
    material = armor_material(name)
    if material is None:
        return None
    stats = MATERIAL_STATS[material]
    for suffix, (base_material_name, _) in TOOL_STATS.items():
        if name.endswith(suffix):
            return base_material_name, stats["tool"], stats["enchant"]
    kind = name.removeprefix(material + "_")
    if kind in ARMOR_DURA_BASE:
        return "iron_" + kind, ARMOR_DURA_BASE[kind] * ARMOR_MULT[material], stats["armor_enchant"]
    return None


# 各类工具的"能挖什么"和速度（上游 ManasteelTier: efficiency 6.2）
DIGGING = {
    "_pick": ("#minecraft:mineable/pickaxe", 6.2),
    "_pickaxe": ("#minecraft:mineable/pickaxe", 6.2),
    "_axe": ("#minecraft:mineable/axe", 6.2),
    "_shovel": ("#minecraft:mineable/shovel", 6.2),
    "_hoe": ("#minecraft:mineable/hoe", 6.2),
}


ARMOR_SLOT = {
    "_helmet": "head",
    "_chestplate": "chest",
    "_leggings": "legs",
    "_boots": "feet",
}


def tool_digging(name: str):
    if name == "glass_pickaxe":
        return "#minecraft:mineable/pickaxe", 4.8
    for suffix, value in DIGGING.items():
        if name.endswith(suffix):
            return value
    return None


def base_material(name: str) -> str:
    if name in BOW_DRAW:
        return "bow"
    # These vanilla item tags control piglin neutrality and powder-snow collision.
    if name == "manaweave_boots":
        return "leather_boots"
    if name in {f"terrasteel_{part}" for part in ARMOR_DURA_BASE}:
        return "golden_" + name.removeprefix("terrasteel_")
    for suffix, material in MATERIAL_MAP.items():
        if name.endswith(suffix):
            return material
    return "paper"


# 采集工具归类：和原版同类方块一致
WOOD_HINTS = ("wood", "log", "plank", "stripped", "twig", "frame")
STONE_HINTS = ("rock", "stone", "brick", "quartz", "pavement", "azulejo",
               "metamorphic", "shimmer", "slate", "deepslate", "prismarine")


def tool_kind(name: str) -> str:
    """返回 pickaxe / axe / none。"""
    if any(hint in name for hint in WOOD_HINTS):
        return "axe"
    if any(hint in name for hint in STONE_HINTS):
        return "pickaxe"
    return "none"


def wild_flower(name: str) -> bool:
    """野外自然长的花：打掉掉花瓣，而不是掉方块自己。"""
    return (name.endswith("_mystical_flower") or name.endswith("_shiny_flower")
            or name.endswith("_double_flower") or name.endswith("_mushroom"))


def is_flower(name: str, flowers: set[str]) -> bool:
    if name in flowers:
        return True
    return any(hint in name for hint in FLOWER_HINTS) and name not in ("flower_bag",)


def gen_categories(idx: Index, flowers: set[str], skip: set[str]) -> str:
    """把物品按功能分组，让 /ce 的浏览菜单能看见它们（CE 的浏览器只列分类里的物品）。"""
    groups: dict[str, list[str]] = {
        "flowers": [], "tools": [], "materials": [], "blocks": [], "misc": [],
    }
    for name in idx.item_models:
        if SKIP_FLOWER(name):
            continue
        if name.endswith("_active") or name in skip:
            continue
        full = f"{NAMESPACE}:{name}"
        if is_flower(name, flowers):
            groups["flowers"].append(full)
        elif name in idx.block_set:
            groups["blocks"].append(full)
        elif any(hint in name for hint in TOOL_HINTS):
            groups["tools"].append(full)
        elif any(hint in name for hint in MATERIAL_HINTS):
            groups["materials"].append(full)
        elif not name.startswith("cosmetic_"):
            groups["misc"].append(full)
    for name in sorted(idx.block_set):
        if SKIP_FLOWER(name):
            continue
        if name in skip:
            continue
        full = f"{NAMESPACE}:{name}"
        if is_flower(name, flowers):
            groups["flowers"].append(full)
        elif full not in groups["blocks"]:
            groups["blocks"].append(full)

    titles = {
        "flowers": ("花与植物", 10, "botania:white_mystical_flower"),
        "tools": ("工具与饰品", 20, "botania:manasteel_pick"),
        "materials": ("材料与符文", 30, "botania:manasteel_ingot"),
        "blocks": ("方块", 40, "botania:livingwood"),
        "misc": ("其他", 50, "botania:lexicon"),
    }
    lines = [
        "# 物品浏览分类（tools/gen_content.py 生成，勿手改）。",
        "# CE 的 /ce 菜单只列这里登记过的物品。",
        "categories:",
    ]
    for key, items in groups.items():
        if not items:
            continue
        zh, priority, icon = titles[key]
        lines.append(f"  {NAMESPACE}:{key}:")
        lines.append(f"    name: '<!i><white><lang:{NAMESPACE}.category.{key}>'")
        lines.append(f"    icon: {icon}")
        lines.append(f"    priority: {priority}")
        lines.append("    list:")
        for item in sorted(set(items)):
            lines.append(f"      - {item}")
    return "\n".join(lines) + "\n"


def category_lang() -> dict[str, str]:
    return {
        "botania.category.flowers": "花与植物",
        "botania.category.tools": "工具与饰品",
        "botania.category.materials": "材料与符文",
        "botania.category.blocks": "方块",
        "botania.category.misc": "其他",
    }


def gen_lang(en_out: dict[str, str], zh_out: dict[str, str]) -> tuple[str, str]:
    def build(title: str, data: dict[str, str]) -> str:
        body = [
            f"# {title}（tools/gen_content.py 生成，勿手改）",
            "lang:",
            f"  {title}:",
        ]
        for k in sorted(data):
            body.append(f"    {k}: {yaml_str(data[k])}")
        return "\n".join(body) + "\n"

    return (
        build("zh_cn", {**zh_out, "botania.hud.flight_dash": "冲刺冷却"}),
        build("en_us", {**en_out, "botania.hud.flight_dash": "Dash Cooldown"}),
    )


def write_block_items(idx: Index, block_entries: list[str], en: dict, zh: dict) -> None:
    """方块物品在 blocks 段里用 settings.item 绑定，CE 会一并注册为物品。"""


# 这些方块改由 furniture 配置接管（家具渲染 + bbmodel 模型），生成器跳过
FURNITURE_OVERRIDE: set[str] = set()   # 暂时不用家具方案，方块走石墙载体


def skip(name: str) -> bool:
    return SKIP_FLOWER(name)


def SKIP_FLOWER(name: str) -> bool:
    if name in FURNITURE_OVERRIDE:
        return True
    # 浮空花依赖上游自定义模型加载器。轻量版只用原始模型生成辞典参考图。
    return "floating_" in name


def main() -> int:
    parser = argparse.ArgumentParser(description="从仓库中的资源生成 CraftEngine 配置")
    parser.add_argument("--check", action="store_true", help="检查配置是否与生成结果一致")
    args = parser.parse_args()
    idx = Index()
    if not idx.item_models or not idx.block_set:
        parser.error("资源包中找不到物品模型或方块状态")
    en = load_lang("en_us")
    zh = load_lang("zh_cn")
    skip = core_overrides()

    flowers = flower_ids()
    items_txt, en1, zh1 = gen_items(idx, en, zh, skip)
    block_outputs, en2, zh2 = gen_blocks(idx, en, zh, skip)
    # 核心方块（被 _core_overrides 跳过的那批）也要外观物品：它们同样走实体渲染
    carrier_names = set(carrier_plan(idx, flowers))
    render_names = [n for n in sorted(idx.block_set)
                    if step_kind(n) or connection_kind(n) or is_wall(n) or n in GLASS_CARRIERS
                    or (geometry_of(idx, n) != "full" and n not in carrier_names)]
    render_txt = gen_render_items(render_names, idx)
    block_items_txt = gen_block_items(idx, en, zh, skip)
    categories_txt = gen_categories(idx, flowers, skip)
    zh1.update(category_lang())
    en1.update(category_lang())
    zh_txt, en_txt = gen_lang({**en1, **en2}, {**zh1, **zh2})

    outputs = {
        "items/generated_render.yml": render_txt,
        "items/generated_block_items.yml": block_items_txt,
        "items/generated_items.yml": items_txt,
        **block_outputs,
        "categories.yml": categories_txt,
        "langs/zh_cn.yml": zh_txt,
        "langs/en_us.yml": en_txt,
    }
    obsolete = [path for pattern in ("generated_stairs_*.yml", "generated_walls_*.yml", "generated_slabs.yml",
                                     "generated_connections.yml")
                for path in (CFG / "blocks").glob(pattern)
                if path.relative_to(CFG).as_posix() not in outputs]
    if args.check:
        different = [CFG / name for name, content in outputs.items()
                     if not (CFG / name).is_file() or (CFG / name).read_bytes() != content.encode("utf-8")]
        for path in different:
            print(f"生成结果不一致：{path.relative_to(ROOT)}", file=sys.stderr)
        for path in obsolete:
            print(f"存在过期配置：{path.relative_to(ROOT)}", file=sys.stderr)
        return 1 if different or obsolete else 0

    for name, content in outputs.items():
        path = CFG / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(content.encode("utf-8"))
    for path in obsolete:
        path.unlink()

    print(f"物品 {items_txt.count(chr(10) + '  botania:')} 条")
    print(f"方块 {sum(content.count(chr(10) + '  botania:') for content in block_outputs.values())} 条")
    print(f"语言键 {len(zh1) + len(zh2)} 条")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
