#!/usr/bin/env python3
"""Compare the CE acceptance registry with both packs and the actual hosted client ZIP."""
from __future__ import annotations

import argparse
import csv
from collections import Counter
import hashlib
import io
import json
from pathlib import Path
import re
import zipfile

import yaml
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "plugin/src/main/java/net/bailanya/cebotania"
LIBS = ROOT / "plugin/build/libs"
PREFIX = "assets/botania/"
PYLONS = {"gaia_pylon", "natura_pylon", "mana_pylon"}
POOLS = {"mana_pool", "diluted_pool", "fabulous_pool", "creative_pool"}
MACHINE_MODELS = POOLS | {"runic_altar"}
MACHINE_COLLISIONS = {"hourglass", "avatar", "animated_torch", "brewery", "drum_wild",
                      "drum_canopy", "drum_gathering", "forest_eye", "spawner_claw"}
GLASS = {"elf_glass", "mana_glass", "bifrost", "bifrost_perm"}
# A CE behavior is not sufficient evidence of gameplay. Cross-check flower dispatch
# and explicitly review blocks driven by event listeners, controllers and recipes.
GAPS = {
    "teru_teru_bozu": "天气交互与表情切换",
    "mana_fluxfield": "魔力与外部能量的转换",
    "mana_bomb": "魔力爆炸与引爆判定",
    "piston_relay": "绑定和传递活塞移动",
    "tiny_potato": "交互、持物与动作",
    "cocoon": "孵化及投喂",
    "fel_pumpkin": "召唤结构和生成判定",
    "starfield": "星空效果及交互",
    "cacophonium_block": "记录和播放声音",
    "light_launcher": "光束发射",
}
for group, detail in [
    ("corporea_index corporea_funnel corporea_interceptor corporea_retainer corporea_crystal_cube",
     "多媒体网络请求、查找及对应装置行为"),
    ("red_string_comparator red_string_container red_string_dispenser red_string_fertilizer red_string_interceptor red_string_relay",
     "红线绑定与远程代理"),
    ("light_relay detector_light_relay fork_light_relay toggle_light_relay", "光路绑定和中继"),
    ("abstruse_platform infrangible_platform spectral_platform", "伪装及按条件通行"),
]:
    GAPS.update(dict.fromkeys(group.split(), detail))

PARTIAL = {
    "bellows": "BellowsBehavior、ManaPoolModifiers 处理朝向与池侧加速，缺风囊动作与完整交互",
    "brewery": "BreweryController 已接酿造和灌注，托盘为静态模型，不显示材料动画",
    "gaia_head": "GaiaEncounter 有奖励物品，外观使用盖亚头像贴图",
    "bergamute": "muteNearby 播放低音量音效，没有拦截原音",
    "spectranthemum": "teleportItems 找附近容器，缺上游目标绑定",
    "loonium": "spawnDungeonMob 有刷怪，缺上游战利品流程",
    "marimorphosis": "轻量版改用原版石材",
    "bubbell": "BubbleFields 分批排水与恢复，未使用上游临时空气方块",
    "shimmerrock": "基础材质，变色效果需客户端确认",
}
BASIC = set("""blaze_block corporea_block dragonstone_block elementium_block mana_diamond_block manasteel_block
terrasteel_block livingrock livingrock_bricks polished_livingrock livingwood dreamwood livingwood_log dreamwood_log
livingwood_planks dreamwood_planks stripped_livingwood stripped_dreamwood stripped_livingwood_log stripped_dreamwood_log
framed_dreamwood framed_livingwood pattern_framed_dreamwood pattern_framed_livingwood
bifrost_perm mana_glass elf_glass root""".split())
INTERNAL = {"fake_air": "预留空方块，气泡铃实际用临时空气",
            "alfheim_portal_block": "精灵门开启后的门面",
            "apothecary_default_water": "花药台装水状态",
            "gaia_wall_head": "墙上头颅变体，未见放置切换"}


def classify(name, config, implementations):
    behavior = config.get("behavior", {}).get("type", "")
    base = name.removesuffix("_chibi")
    if name in INTERNAL:
        return "内部状态", INTERNAL[name]
    if name in PARTIAL or base in PARTIAL:
        return "部分实现", PARTIAL.get(name, PARTIAL.get(base))
    if name in GAPS:
        return "缺玩法", "未发现专属实现，待补" + GAPS[name]
    if name in {"drum_wild", "drum_canopy", "drum_gathering", "forest_eye", "ender_eye_block", "spawner_claw"}:
        if behavior != "botania:" + name:
            raise ValueError("Missing device behavior " + name)
        if name.startswith("drum_"):
            return "已接入", "DrumController 真实魔力脉冲、消音柑与范围动作"
        return "已接入", {
            "forest_eye": "ForestEyeController 三种动物计数模式与比较器",
            "ender_eye_block": "EnderOverseerController 64 格视线与红石",
            "spawner_claw": "LifeImbuerController 刷怪笼与耗魔、ImbuedMobs 延缓消失",
        }[name]
    if name in {"pump", "mana_flame", "prism", "spark_changer", "enchanter", "tiny_planet_block"}:
        if behavior != "botania:" + name:
            raise ValueError("Missing device behavior " + name)
        return "已接入", {
            "pump": "ManaPumpController 与 ManaPoolMinecart 双向输送、红石和比较器",
            "mana_flame": "ManaFlameController 颜色、含水、粒子及闪光透镜放置",
            "prism": "ManaPrismController 透镜槽与魔力束透镜运行时",
            "spark_changer": "SparkChangerController 红石上升沿交换火花升级件",
            "enchanter": "ManaEnchanterController 多方块、附魔书与分阶段附魔",
            "tiny_planet_block": "TinyPlanetBlockController 偏转附近魔力脉冲",
        }[name]
    if behavior == "botania:cell_block":
        return "已接入", "CellController 与启命英分代演算，保存归属，精准采集掉落"
    if behavior == "botania:flower":
        if name not in implementations:
            raise ValueError("Unreviewed flower " + name)
        return "已接入", "FlowerController → " + implementations[name]
    if name.endswith("_double_flower") and behavior == "double_high_block":
        return "已接入", "CE double_high_block 双格、GroundPlantSupport 土壤校验、下半格单次掉落"
    if behavior in {"botania:hourglass", "botania:avatar", "botania:animated_torch", "botania:bifrost"}:
        return "已接入", {
            "hourglass": "HourglassController 四种材料、翻转、红石、漏斗和法杖锁定",
            "avatar": "AvatarController 六种法杖、脉冲接收、红石停机和 AvatarEffects",
            "animated_torch": "AnimatedTorchController 三种模式，沙漏或魔力脉冲触发",
            "bifrost": "BifrostBehavior 化身桥面按段过期，不清理既有建筑",
        }[name]
    if behavior == "botania:ground_plant":
        if name.endswith("_motif"):
            return "基础方块", "装饰植物，GroundPlantBehavior"
        if name.endswith("_double_flower"):
            return "部分实现", "地面与花瓣掉落已接入，双格生长和上半段渲染未接入"
        return "已接入", "GroundPlantBehavior、FloralFertilizer、PetalDropListener"
    if behavior:
        return "已接入", behavior
    if name in PYLONS:
        return "已接入", "PylonAnimation、PylonEnchant、GaiaArenaRules"
    if name in {"alchemy_catalyst", "conjuration_catalyst"}:
        return "已接入", "ManaPoolController.catalyst 按池底方块匹配灌注配方"
    if name == "enchanted_soil" or name.endswith("_grass"):
        return "已接入", "PastureSeeds、GroundPlantBehavior" + ("、FlowerController 加速" if name == "enchanted_soil" else "")
    if name.startswith("glimmering_"):
        return "基础方块", "木材光照已配置，横放另查"
    if name.startswith("potted_"):
        return "基础方块", "原版花盆载体和植物显示实体"
    if name in BASIC or name.endswith(("_quartz", "_petal_block")):
        return "基础方块", "方块、材料或结构用途，未要求独立控制器"
    raise ValueError("Review new block " + name)


def implementations():
    source = (JAVA / "flower/FlowerType.java").read_text()
    result = {name: action for name, action in re.findall(r'(?:func|gen)\("([a-z_]+)", [^\n]+?"([a-z_]+)"\);', source)}
    mini = source.split("for (String base : new String[]{", 1)[1].split("}", 1)[0]
    for name in re.findall(r'"([a-z_]+)"', mini):
        result[name + "_chibi"] = result[name] + "_chibi"
    return result


class ClientPack:
    def __init__(self, archive):
        self.archive = archive
        self.files = set(archive.namelist())
        self.textures = {}
        self.models = set()
        self.vanilla = set()

    def read(self, subpath):
        return json.loads(self.archive.read(PREFIX + subpath + ".json"))

    def texture(self, ref, issues, solid=False):
        if not ref.startswith("botania:"):
            self.vanilla.add(ref)
            return
        path = PREFIX + "textures/" + ref[8:] + ".png"
        if path not in self.files:
            issues.add("缺贴图 " + ref)
            return
        if path not in self.textures:
            with Image.open(io.BytesIO(self.archive.read(path))) as image:
                alpha = image.convert("RGBA").getchannel("A")
                self.textures[path] = alpha.getextrema()
            if path + ".mcmeta" in self.files:
                json.loads(self.archive.read(path + ".mcmeta"))
        low, high = self.textures[path]
        if high == 0:
            issues.add("全透明贴图 " + ref)
        elif solid and low < 255:
            issues.add("实心载体含透明像素 " + ref)

    def model(self, ref, issues, solid=False):
        current, textures, seen, elements = ref, {}, set(), None
        while current and current.startswith("botania:"):
            if current in seen:
                issues.add("父模型循环 " + current)
                return
            seen.add(current)
            self.models.add(current)
            try:
                model = self.read("models/" + current[8:])
            except KeyError:
                issues.add("缺模型 " + current)
                return
            if "loader" in model:
                issues.add("仍依赖模组加载器 " + current)
            if elements is None:
                elements = model.get("elements")
            textures = {**model.get("textures", {}), **textures}
            current = model.get("parent")
        if current and current.startswith("minecraft:builtin"):
            issues.add("依赖客户端特殊渲染 " + current)
        if not elements and current in (None, "minecraft:block/block", "minecraft:item/handheld_root"):
            issues.add("无几何 " + ref)
        refs = set()
        if elements:
            for box in elements:
                if any(a > b for a, b in zip(box["from"], box["to"])):
                    issues.add("反向几何 " + ref)
                for face in box.get("faces", {}).values():
                    refs.add(face["texture"])
                    if any(v < 0 or v > 16 for v in face.get("uv", ())):
                        issues.add("UV 越界 " + ref)
        else:
            refs.update("#" + key for key in textures if key != "particle")
        if current in {"minecraft:block/cube_all", "minecraft:item/generated"}:
            slot = "all" if current.endswith("cube_all") else "layer0"
            refs.add("#" + slot)
            if textures.get(slot, "").startswith("botania:model/"):
                issues.add("实体图集直接平铺 " + ref)
        if "particle" in textures:
            refs.add("#particle")
        for slot in refs:
            checked = set()
            resolved = slot
            while resolved.startswith("#"):
                if resolved in checked or resolved[1:] not in textures:
                    issues.add("贴图变量未解析 " + ref + " " + slot)
                    break
                checked.add(resolved)
                resolved = textures[resolved[1:]]
            else:
                self.texture(resolved, issues, solid and slot != "#particle")

    def check_carrier(self, carrier, rendered, issues):
        key, _, properties = carrier.removeprefix("minecraft:").partition("[")
        path = "assets/minecraft/blockstates/" + key + ".json"
        if path not in self.files:
            issues.add("无实心载体资源 " + key)
            return
        variants = json.loads(self.archive.read(path)).get("variants", {})
        target = set(properties.rstrip("]").split(","))
        found = next((v for k, v in variants.items() if set(k.split(",")) == target), None)
        if not found:
            issues.add("实心载体状态未映射 " + key)
        elif not any(v.get("model") in rendered for v in (found if isinstance(found, list) else [found])):
            issues.add("实心载体和注册模型不一致 " + key)

    def inspect(self, name, config, states):
        issues, held, rendered = set(), set(), set()

        def item(item_id, group):
            try:
                raw = self.read("items/" + item_id.removeprefix("botania:"))["model"]
                group.add(raw["model"])
            except KeyError:
                issues.add("缺物品模型 " + item_id)

        if name != "apothecary_default_water":
            item(name, held)
        appearances = [config["state"]] if "state" in config else list(config.get("states", {}).get("appearances", {}).values())
        solid = False
        for state in appearances:
            renderer = state.get("entity_renderer", {})
            if renderer and name not in PYLONS:
                item(renderer["item"], rendered)
            if not state.get("transparent") and state.get("model"):
                rendered.add(state["model"])
                if state.get("auto_state") == "solid":
                    solid = True
            if name == "mana_flame" and state.get("transparent") and state.get("model") == "botania:block/empty":
                # 魔力闪光由控制器生成彩色粒子，透明载体本身不显示几何体。
                continue
            if (state.get("transparent") and not renderer and not name.endswith("_spreader")
                    and name not in MACHINE_MODELS | {"hourglass", "animated_torch", "apothecary_default", "apothecary_default_water"}):
                issues.add("透明载体无显示物")
        if name in {"hourglass", "animated_torch"} or name.endswith("_spreader"):
            item("render/" + name, rendered)
        if name in {"apothecary_default", "apothecary_default_water"}:
            item("render/apothecary_default", rendered)
            item("render/apothecary_default_water", rendered)
        if name.endswith("_spreader") or name == "endoflame":
            try:
                glyphs = self.read("font/mana_burst")["providers"]
                glyph = glyphs[0]
                if (glyph["file"] != "botania:particle/wisp.png" or glyph["chars"] != ["\ue000"]
                        or glyph["height"] != 8 or glyph["ascent"] != 7):
                    issues.add("脉冲光点字体不符")
                self.texture("botania:particle/wisp", issues)
                for i in range(4):
                    glyph = glyphs[i + 1]
                    ref = f"botania:particle/sparkle_{i}"
                    if glyph["file"] != ref + ".png" or glyph["chars"] != [chr(0xe001 + i)]:
                        issues.add("产魔花星光字体不符")
                    self.texture(ref, issues)
            except (KeyError, IndexError):
                issues.add("缺脉冲光点字体")
        if name in {"mana_detector", "ender_eye_block"}:
            item("render/" + name + "_powered", rendered)
        if name == "crafty_crate":
            for pattern in ("1_1", "1_2", "1_3", "2_1", "2_2", "2_3", "3_1", "3_2", "donut"):
                item("render/crafty_crate_" + pattern, rendered)
        if name == "hourglass":
            for material in ("sand", "red_sand", "soul_sand", "mana_powder"):
                item("render/hourglass_" + material, rendered)
        if name == "avatar":
            for rod in ("dirt", "divining", "fire", "missile", "rainbow", "tornado"):
                item("render/avatar_" + rod, rendered)
                item(rod + "_rod", rendered)
        if name in PYLONS:
            for suffix in ("_ring", "_crystal"):
                item("render/" + name + suffix, rendered)
        if name in MACHINE_MODELS:
            item("render/" + name, rendered)
            if name in POOLS:
                item("render/" + name + "_full", rendered)
        if name.startswith("floating_"):
            rendered.update(held)
        if solid:
            for state in states:
                self.check_carrier(state, rendered, issues)
        if not rendered and name != "mana_flame":
            issues.add("无放置模型")
        if name in GLASS and not all("azalea_leaves" in state for state in states):
            issues.add("非透明玻璃载体")
        for model in rendered | held:
            self.model(model, issues, solid and model in rendered)
        return rendered, held, issues


def read_pack(path, group):
    contents = {}
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            if not name.startswith("configuration/") or not name.endswith(".yml"):
                continue
            if group == "blocks" and not name.startswith("configuration/blocks/"):
                continue
            for key, config in yaml.safe_load(archive.read(name)).get(group, {}).items():
                if key in contents:
                    raise ValueError("Duplicate ID " + key)
                contents[key] = config
    return contents


RESTING_POSES = {
    "brewery": "六个托盘固定，不显示原料动画",
    "bellows": "四向静态，未压缩风囊",
    "teru_teru_bozu": "静态晴天表情",
    "gaia_head": "物品动态纹理外壳，未映射玩家皮肤",
    "gaia_wall_head": "固定墙面方向，未映射玩家皮肤",
    "corporea_index": "双层环和核心，未渲染星光动画",
    **dict.fromkeys(("light_relay", "fork_light_relay", "toggle_light_relay", "detector_light_relay"),
                    "交叉图面，未朝向摄像机旋转"),
}


def missing_variants(name, states):
    source = ROOT / "pack/resourcepack/assets/botania/blockstates" / (name + ".json")
    if not source.exists() or name in {"alfheim_portal", "mana_detector", "ender_eye_block", "crafty_crate"}:
        return ""
    # The portal uses a separate block, detector and crate variants use transient overlays.
    variants = json.loads(source.read_text()).get("variants", {})
    if len(states) >= len(variants):
        return ""
    return {"axis": "只有默认轴向，未实现横放", "half": "高花缺上半截",
            "facing": "只有默认朝向", "pattern": "缺合成图案切换",
            "powered": "缺通电切换"}.get(next(iter(variants)).split("=")[0], "需核实状态映射")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("run", type=Path, help="acceptance directory containing cebotania-blocks.json")
    cli.add_argument("--client", type=Path, default=ROOT / "Server/plugins/CraftEngine/cache/hosted/default/resource_pack.zip")
    cli.add_argument("--carriers", type=Path, help="Matching CraftEngine cache/visual_block_states.json")
    cli.add_argument("--output", type=Path, default=ROOT / "docs/方块功能与模型排查.csv")
    args = cli.parse_args()
    blocks = read_pack(LIBS / "CE-Botania-pack.zip", "blocks")
    core_furniture = read_pack(LIBS / "CE-Botania-pack.zip", "furniture")
    ids = {"botania:" + prefix + "_spreader" for prefix in ("mana", "redstone", "elven", "gaia")}
    ids.add("botania:apothecary_default")
    bodies = core_furniture.pop("botania:machine_body")["variants"]
    models = MACHINE_MODELS | {pool + "_full" for pool in POOLS}
    expected = models | (MACHINE_COLLISIONS - {"avatar"}) | {"avatar_x", "avatar_z"}
    if set(bodies) != expected:
        raise ValueError(f"Unexpected machine variants {bodies.keys() ^ expected}")
    for name, body in bodies.items():
        if [e.get("item") for e in body["elements"]] != (["botania:render/" + name] if name in models else []):
            raise ValueError("Machine model " + name)
        if not body["hitboxes"] or not all(box["type"] == "shulker" and box.get("interaction_entity")
                                           and box.get("interactive") for box in body["hitboxes"]):
            raise ValueError("Machine collider " + name)
    if set(core_furniture) != ids:
        raise ValueError(f"Unexpected core furniture {core_furniture.keys() ^ ids}")
    table = core_furniture["botania:apothecary_default"]["variants"]
    for variant, suffix in (("ground", ""), ("water", "_water")):
        if table[variant]["elements"][0]["item"] != "botania:render/apothecary_default" + suffix:
            raise ValueError("Apothecary variant " + variant)
    with zipfile.ZipFile(LIBS / "CE-Botania-pack.zip") as core:
        items = yaml.safe_load(core.read("configuration/items/generated_block_items.yml"))["items"]
        for key in ids:
            item = items[key]["behavior"]
            if item.get("type") != "block_item" or item.get("block") != key:
                raise ValueError("方块放置行为错误 " + key)
    furniture = read_pack(LIBS / "CE-Botania-floating-furniture.zip", "furniture") if (args.run / "floating.sha256").exists() else {}
    registry = json.loads((args.run / "cebotania-blocks.json").read_text())
    if registry.keys() != blocks.keys():
        raise ValueError(f"Mismatch between registry and CE ZIP: {registry.keys() ^ blocks.keys()}")
    for filename in ["pack.sha256"] + (["floating.sha256"] if furniture else []):
        checksum, name = (args.run / filename).read_text().split()
        if hashlib.sha256((LIBS / name).read_bytes()).hexdigest() != checksum:
            raise ValueError(f"{name} has changed since acceptance")
    lang = json.loads((ROOT / "tools/content_lang/zh_cn.json").read_text())
    # A clean server allocates auto_state slots differently. For the hosted pack
    # use its own cache, only for auto_state entries, never obsolete explicit mappings.
    cache = args.carriers or args.client.resolve().parent.parent.parent / "visual_block_states.json"
    mapping = json.loads(cache.read_text()) if cache.is_file() else {}
    lang.update({"block.botania." + name: label for name, label in {
        "apothecary_default_water": "装水的花药台", "alfheim_portal_block": "精灵门门面",
        "fake_air": "临时空气", "gaia_wall_head": "墙上的盖亚守护者头颅",
    }.items()})
    logic = implementations()
    rows = []
    with zipfile.ZipFile(args.client) as archive:
        pack = ClientPack(archive)
        for key, config in sorted({**blocks, **furniture}.items()):
            name = key.removeprefix("botania:")
            base = name.removeprefix("floating_")
            floating = key in furniture
            kind, evidence = classify(base, blocks["botania:" + base], logic)
            if floating:
                evidence = "FloatingFlowers → " + evidence.replace("FlowerController → ", "")
            states = registry.get(key, [])
            appearances = {None: config["state"]} if "state" in config else config.get("states", {}).get("appearances", {})
            if mapping and appearances:
                remap = []
                for appearance, state in appearances.items():
                    auto = state.get("auto_state")
                    if auto == "solid":
                        remap.append(mapping[key if appearance is None else f"{key}[appearance={appearance}]"])
                    elif isinstance(auto, dict):
                        remap.append(mapping[auto["type"] + "[id=" + auto["id"] + "]"])
                    else:
                        remap.append(state["state"])
                if len(remap) != len(states):
                    raise ValueError("Review state count " + key)
                states = remap
            rendered, held, issues = pack.inspect(name, config, states)
            if name == "fake_air":
                issues = {x for x in issues if not x.startswith("无几何")}
            variant = missing_variants(name, states) if not floating else ""
            note = RESTING_POSES.get(name, "")
            result = "资源异常" if issues else ("缺变体" if variant else ("静态替代" if note else "静态通过"))
            if name == "fake_air":
                note = "保留的透明内部方块，不需要可见模型"
            if name in MACHINE_MODELS | MACHINE_COLLISIONS:
                if not states or any(not state.startswith(("minecraft:sugar_cane", "minecraft:glow_lichen")) for state in states):
                    issues.add("家具载体会阻碍玩家")
                    result = "资源异常"
                evidence += "，CE 家具" + ("模型和碰撞" if name in MACHINE_MODELS else "碰撞")
            if name == "apothecary_default":
                evidence = "ApothecaryController → 方块实体维护水量与外观"
            elif name == "apothecary_default_water":
                evidence = "兼容旧装水花药台，掉落普通花药台"
            elif key in core_furniture:
                evidence = "SpreaderController → 六向方块与自由瞄准模型"
            rows.append([key, lang.get("block.botania." + name, name), "家具" if floating else ("迁移" if name == "apothecary_default_water" else "方块"),
                         len(states), kind, evidence, result, " / ".join(sorted(issues)), variant, note,
                         " / ".join(sorted(rendered)), " / ".join(sorted(held)), " / ".join(sorted(set(states)))])
        print("Models", len(pack.models), "textures", len(pack.textures), "vanilla references", len(pack.vanilla))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("w", encoding="utf-8-sig", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["注册 ID", "名称", "类型", "状态数", "功能", "依据与限制", "模型", "资源问题", "缺失状态", "显示限制", "放置模型", "物品模型", "客户端载体"])
        writer.writerows(rows)
    print("Rows", len(rows), "states", sum(r[3] for r in rows), Counter((r[2], r[4]) for r in rows))
    print("Models:", Counter(row[6] for row in rows))
    print("State gaps:", Counter(row[8] for row in rows if row[8]))
    for row in rows:
        if row[7]:
            print(row[0], row[7])


if __name__ == "__main__":
    main()
