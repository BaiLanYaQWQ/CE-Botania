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
GLASS = {"elf_glass", "mana_glass", "bifrost", "bifrost_perm"}
# A CE behavior is not sufficient evidence of gameplay. Cross-check flower dispatch
# and explicitly review blocks driven by event listeners, controllers and recipes.
GAPS = {
    "teru_teru_bozu": "天气交互与表情切换",
    "mana_detector": "检测魔力脉冲并输出红石信号",
    "mana_distributor": "将魔力分配给相邻魔力池",
    "mana_fluxfield": "魔力与外部能量的转换",
    "pump": "魔力池矿车与魔力池间的搬运",
    "mana_bomb": "魔力爆炸与引爆判定",
    "mana_flame": "魔力闪光的生成、着色及光照",
    "prism": "透镜作用与脉冲变换",
    "spark_changer": "红石控制火花升级交换",
    "turntable": "旋转上方方块与朝向控制",
    "piston_relay": "绑定和传递活塞移动",
    "enchanter": "魔力附魔多方块与附魔书流程",
    "open_crate": "容器输入与向下抛物",
    "crafty_crate": "配方排列与自动合成",
    "spawner_claw": "刷怪笼控制",
    "tiny_planet_block": "偏转魔力脉冲",
    "tiny_potato": "交互、持物与动作",
    "cocoon": "孵化及投喂",
    "fel_pumpkin": "召唤结构和生成判定",
    "starfield": "星空效果及交互",
    "cell_block": "与生命游戏花的状态联动",
    "forest_eye": "检测与红石信号",
    "ender_eye_block": "感知与信号输出",
    "cacophonium_block": "记录和播放声音",
    "light_launcher": "光束发射",
    "manastar": "读取并显示魔力池收支",
    "dandelifeon": "生命游戏和细胞产魔",
    "narslimmus": "吞食史莱姆产魔",
    "shulk_me_not": "潜影贝产魔",
}
for group, detail in [
    ("corporea_index corporea_funnel corporea_interceptor corporea_retainer corporea_crystal_cube",
     "多媒体网络请求、查找及对应装置行为"),
    ("red_string_comparator red_string_container red_string_dispenser red_string_fertilizer red_string_interceptor red_string_relay",
     "红线绑定与远程代理"),
    ("light_relay detector_light_relay fork_light_relay toggle_light_relay", "光路绑定和中继"),
    ("drum_canopy drum_wild drum_gathering", "脉冲触发与范围动作"),
    ("abstruse_platform infrangible_platform spectral_platform", "伪装及按条件通行"),
]:
    GAPS.update(dict.fromkeys(group.split(), detail))

PARTIAL = {
    "bellows": "BellowsBehavior、ManaPoolModifiers 处理朝向与池侧加速，缺风囊动作与完整交互",
    "brewery": "BreweryController 已接酿造和灌注，托盘为静态模型，不显示材料动画",
    "mana_void": "ManaPoolModifiers 处理池底溢出，未见独立接收脉冲",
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
            if state.get("transparent") and not renderer and name not in {"mana_pool", "hourglass", "animated_torch"}:
                issues.add("透明载体无显示物")
        if name in {"hourglass", "animated_torch"}:
            item("render/" + name, rendered)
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
        if name == "mana_pool":
            for suffix in ("", "_full"):
                item("render/mana_pool" + suffix, rendered)
        if name.startswith("floating_"):
            rendered.update(held)
        if solid:
            for state in states:
                self.check_carrier(state, rendered, issues)
        if not rendered:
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
    "mana_flame": "静态微光贴图，未实现彩色粒子",
    **dict.fromkeys(("light_relay", "fork_light_relay", "toggle_light_relay", "detector_light_relay"),
                    "交叉图面，未朝向摄像机旋转"),
}


def missing_variants(name, states):
    source = ROOT / "pack/resourcepack/assets/botania/blockstates" / (name + ".json")
    if not source.exists() or name == "alfheim_portal":
        return ""
    # The portal maps two axes through its separate portal block.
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
            appearances = [config["state"]] if "state" in config else list(config.get("states", {}).get("appearances", {}).values())
            if mapping and appearances:
                remap = []
                for state in appearances:
                    auto = state.get("auto_state")
                    if auto == "solid":
                        remap.append(mapping[key])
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
            rows.append([key, lang.get("block.botania." + name, name), "家具" if floating else "方块",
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
