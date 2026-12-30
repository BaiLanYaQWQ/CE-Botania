#!/usr/bin/env python3
"""把上游 Patchouli 格式的植物魔法辞典转成插件能直接读的资源。

用法：
    python3 tools/gen_lexicon.py [源码目录]

默认从 build/upstream_lexicon/ 读（tools/fetch_lexicon.py 会稀疏克隆上游），
正文文本来自 build/upstream_lang/zh_cn.json。

产物：
    plugin/src/main/resources/data/lexicon/lexicon.json
    pack/resourcepack/assets/botania/{font,textures/gui/lexicon}/

"""
from __future__ import annotations

import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

from decorative_blocks import is_removed_block
from gen_reading_assets import ASSETS, glyph
from lexicon_atlas import write_fonts
import lexicon_crafting as crafting
import lexicon_stations as stations
import lexicon_structures as structures
from lexicon_sprites import SpriteLibrary

ROOT = Path(__file__).resolve().parent.parent
SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build" / "upstream_lexicon"
LANG = ROOT / "build" / "upstream_lang" / "zh_cn.json"
RECIPES = ROOT / "build" / "recipes"
MC_LANG = ROOT / "build" / "upstream_lang" / "minecraft_zh_cn.json"
OUT = ROOT / "plugin" / "src" / "main" / "resources" / "data" / "lexicon"

# Vanilla written books have 114 px of text width and fourteen 9 px lines.
BOOK_LINES = 14
LINE_PIXEL_LIMIT = 110

# 章节显示顺序（上游 sortnum 之外再兜个底）
CATEGORY_ORDER = [
    "basics", "mana", "generating_flowers", "functional_flowers",
    "tools", "devices", "baubles", "ender", "alfhomancy", "challenges", "misc",
]


def clean_patchouli(text: str) -> str:
    """把 $(...) 标记清成成书能显示的纯文本 + § 格式码。"""
    if not text:
        return ""
    # $(l:path)显示文本$() → 显示文本
    text = re.sub(r"\$\(l:[^)]*\)(.*?)\$\(\)", r"\1", text)
    # $(item)铁锭$() / $(thing)…$() → 文本本身
    text = re.sub(r"\$\((?:item|thing|bold|italic|underlined|strike|obfuscated)\)(.*?)\$\(\)",
                  r"\1", text)
    # 颜色 $(0)..$(f) → 去掉
    text = re.sub(r"\$\([0-9a-fklmnor]\)", "", text)
    # 段落 / 换行
    text = text.replace("$(p)", "\n").replace("$(br2)", "\n").replace("$(br)", "\n")
    # 列表项
    text = re.sub(r"\$\(li\)", "· ", text)
    # 剩下的 $( 开头的标记一律清掉
    text = re.sub(r"\$\([^)]*\)", "", text)
    # 清理多余空行
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()


def wrap_lines(text: str) -> list[str]:
    """Conservatively budget for the default Chinese and Latin glyph advances."""
    import unicodedata
    lines: list[str] = []
    for paragraph in text.split("\n"):
        if not paragraph:
            lines.append("")
            continue
        current = ""
        width = 0
        for ch in paragraph:
            w = 10 if unicodedata.east_asian_width(ch) in ("W", "F", "A") else 7
            if width + w > LINE_PIXEL_LIMIT:
                lines.append(current)
                current, width = ch, w
            else:
                current += ch
                width += w
        if current:
            lines.append(current)
    return lines


def split_pages(text: str) -> list[str]:
    lines = wrap_lines(text)
    return ["\n".join(lines[i:i + BOOK_LINES]) for i in range(0, len(lines), BOOK_LINES)]


MC_NAMES: dict[str, str] = {}


def item_name(node, lang: dict[str, str]) -> str:
    """{item:...} / {tag:...} / 字符串 → 中文名。"""
    if isinstance(node, (list, tuple)):
        return "／".join(dict.fromkeys(item_name(n, lang) for n in node))
    if isinstance(node, str):
        ident = node

    elif isinstance(node, dict):
        if node.get("brew"):
            return lang["botania.brew." + node["brew"].split(":")[-1]] + "精酿"
        if node.get("tag"):
            ident = "#" + str(node["tag"]).lstrip("#")
        else:
            ident = node.get("item") or node.get("block") or node.get("id") or node.get("name") or ""
            if isinstance(ident, dict):
                ident = ident.get("id", "")
    else:
        return "?"
    if not ident:
        return "?"
    if ident.startswith("#"):
        tag = ident[1:]
        pretty = {
            "botania:petals": "任意神秘花瓣",
            "botania:mana_dusts": "任意魔力粉尘",
            "botania:manasteel_ingots": "魔力钢锭",
            "botania:livingwood_logs": "任意活木",
            "botania:livingrock": "活石",
            "botania:terrasteel_ingots": "泰拉钢锭",
            "minecraft:planks": "任意木板",
            "minecraft:logs": "任意原木",
            "minecraft:wool": "任意羊毛",
            "minecraft:wool_carpets": "任意羊毛地毯",
            "minecraft:saplings": "任意树苗",
            "minecraft:sand": "任意沙子",
            "minecraft:leaves": "任意树叶",
            "minecraft:coals": "任意煤炭",
        }.get(tag)
        return pretty or lang.get("tag." + tag.replace(":", ".").replace("/", ".")) or MC_NAMES.get(
            "tag.item." + tag.replace(":", ".").replace("/", ".")) or tag
    path = ident.split(":", 1)[-1]
    ns = ident.split(":", 1)[0] if ":" in ident else "minecraft"
    if ns == "minecraft":
        for key in (f"block.minecraft.{path}", f"item.minecraft.{path}",
                    f"entity.minecraft.{path}"):
            if key in MC_NAMES:
                return MC_NAMES[key]
    for key in (f"{ns}.item.{path}", f"{ns}.block.{path}",
                f"item.{ns}.{path}", f"block.{ns}.{path}"):
        if key in lang and lang[key]:
            text = lang[key]
            if not text.startswith("botania.") and not text.startswith("item."):
                return text
    return path


def strip_ns(key: str) -> str:
    return key.split(":", 1)[-1] if ":" in key else key


STATION_PAGES = {"botania:mana_infusion", "botania:petal_apothecary", "botania:runic_altar",
                 "botania:elven_trade", "botania:brew", "botania:terrasteel", "smelting"}
STATION_ICONS = {"工作台": "minecraft:crafting_table", "花药台": "botania:apothecary_default",
                 "符文祭坛": "botania:runic_altar", "魔力池": "botania:mana_pool",
                 "精灵交易": "botania:alfheim_portal", "白雏菊": "botania:pure_daisy",
                 "植物酿造台": "botania:brewery", "熔炉": "minecraft:furnace", "泰拉凝聚板": "botania:terra_plate"}


class RecipeBook:
    def __init__(self, lang):
        self.lang = lang
        self.sprite = SpriteLibrary(ASSETS)
        self.workbench = crafting.load_recipes(ROOT)
        self.stations = stations.load_station_recipes(ROOT)
        self.diagrams = {}

    def name_of(self, recipe):
        node = stations.outputs(recipe)[0] if stations.supports(recipe) else recipe["result"]
        return item_name(node, self.lang)

    def recipe_pages(self, recipe, heading=""):
        rid = recipe["id"]
        station = stations.supports(recipe)
        if rid not in self.diagrams:
            char = {"botania:mana_ring": "\ue100", "botania:apothecary_default": "\ue101"}.get(rid)
            char = char or chr(0xe103 + len(self.diagrams))
            draw = stations.render if station else crafting.render
            self.diagrams[rid] = (char, draw(recipe, ASSETS, self.sprite))
        name = lambda n: item_name(n, self.lang)
        if station:
            label = stations.STATION_LABELS[recipe["type"]]
            counts = Counter()
            for node in stations.ingredients(recipe):
                counts[name(node)] += node.get("count", 1) if isinstance(node, dict) else 1
            lines = [f"{key} ×{count}" for key, count in counts.items()]
            lines.extend(f"{label}：{name(node)}" for label, node in stations.extras(recipe))
            if recipe.get("mana"):
                lines.append(f"魔力：{recipe['mana']:,}")
            if recipe["type"] == "botania:brew":
                lines.append("→ " + self.name_of(recipe))
            else:
                for output in stations.outputs(recipe):
                    count = output.get("count", 1) if isinstance(output, dict) else 1
                    lines.append(f"→ {name(output)} ×{count}")
        else:
            label = "工作台" if recipe["shaped"] else "无序合成"
            lines = crafting.legend(recipe, name)
        if not recipe["_server"]:
            lines.insert(0, "需浮空花扩展" if recipe.get("optional") else "上游参考")
        title = heading or self.name_of(recipe)
        if len(wrap_lines(title)) > 1:
            lines.insert(0, title)
            title = label
        # Keep the full materials list available on continuation pages.
        lines = wrap_lines("\n".join(lines))
        first = {"type": "recipe", "id": rid, "glyph": self.diagrams[rid][0], "title": title,
                 "text": "\n".join(lines[:4])}
        return [first] + [{"type": "text", "text": "\n".join(lines[i:i+BOOK_LINES])}
                          for i in range(4, len(lines), BOOK_LINES)]

    def catalog(self):
        groups = defaultdict(lambda: defaultdict(list))
        for recipe in [*self.workbench.values(), *self.stations.values()]:
            if not recipe["_server"]:
                continue
            if stations.supports(recipe):
                station = stations.STATION_LABELS[recipe["type"]]
                result = stations.outputs(recipe)[0]
                icon = result if isinstance(result, str) else result.get("item") or result.get("block") or result["name"]
            else:
                station, icon = "工作台", recipe["result"]
            if icon.startswith("botania:apothecary_") and icon != crafting.NORMAL_APOTHECARY:
                continue
            groups[station][icon].append(recipe)
        catalog = []
        for station, symbol in STATION_ICONS.items():
            by_result = groups.pop(station, {})
            entries = []
            for icon, variants in sorted(by_result.items()):
                variants.sort(key=lambda r: r["id"])
                pages = [p for r in variants for p in self.recipe_pages(r)]
                entries.append({"id": icon.replace(":", "_").replace("/", "_"), "title": self.name_of(variants[0]),
                                "icon": icon, "pages": pages})
            # Each native index has at most 100 pages, with five clickable rows per page.
            for start in range(0, len(entries), 240):
                part = start // 240 + 1
                title = station if len(entries) <= 240 else f"{station} · {part}"
                catalog.append({"id": f"recipes_{symbol.split(':')[1]}_{part}", "name": title,
                                "icon": symbol, "entries": entries[start:start+240]})
        if groups:
            raise ValueError(f"Missing recipe index stations: {list(groups)}")
        return catalog


def convert_page(page: dict, lang: dict[str, str], book) -> list[dict]:
    """Convert a Patchouli page into one or more in-game pages."""
    text_key = page.get("text", "")
    if text_key == "botania.page.decorativeBlocks10":
        return [{"type": "text", "text": text} for text in split_pages(
            "四颗同种石英能合成一个对应的石英块。将石英块投入下方装有炼金催化器的魔力池，可以拆回石英。"
        )]
    if text_key == "botania.page.gIntroPotted":
        return [{"type": "text", "text": "16 色神秘花盆栽可用于装饰。"}]
    if page.get("heading") == "botania.page.shinyFlowers5":
        page = {**page, "text": ""}
    if text_key == "botania.page.shinyFlowers0":
        return [{"type": "text", "text": text} for text in split_pages(
            "用两份荧石粉和一朵神秘花，可合成同色荧光花。荧光花保留原有颜色，浮空花只提供功能花。"
        )]
    if text_key == "botania.page.shinyFlowers3":
        return [{"type": "text", "text": text} for text in split_pages(
            "安装浮空花扩展后，在工作台自上而下放入功能花、草地之种和泥土。放置后可移走下方支撑，花仍会浮动并发挥原有作用。"
        )]
    if text_key == "botania.page.marimorphosis0":
        return [{"type": "text", "text": text} for text in split_pages(
            "异构花消耗魔力，将附近的石头或深板岩随机转化为原版花岗岩、闪长岩或安山岩。"
        )]
    if text_key in {"botania.page.marimorphosis05", "botania.page.marimorphosis1",
                    "botania.page.marimorphosis3"}:
        return []
    kind = page.get("type", "text")

    if kind == "multiblock" and page.get("multiblock_id") in structures.PAGES:
        return [structures.page(key, char) for key, char in structures.PAGES[page["multiblock_id"]]]

    if kind == "text":
        if page.get("text") == "botania.page.terrasteel2":
            return [structures.page("terra_operation")]
        if page.get("text") == "botania.page.aIntro5":
            return [structures.page("portal_activation"), structures.page("portal_compatibility")]
        raw = lang.get(page.get("text", ""), "")
        text = clean_patchouli(raw)
        if not text:
            return []
        return [{"type": "text", "text": chunk} for chunk in split_pages(text)]

    if kind == "image" and page.get("images"):
        caption = clean_patchouli(lang.get(page.get("text", ""), ""))
        title = clean_patchouli(lang.get(page.get("title", ""), ""))
        lines = wrap_lines("\n".join(filter(None, (title, caption))))
        pictures = [{"type": "image", "glyph": glyph(Path(image).stem), "text": ""}
                    for image in page["images"]]
        # The artwork occupies the first nine lines. Continue a long caption on normal pages.
        pictures[0]["text"] = "\n".join(lines[:5])
        return pictures + [{"type": "text", "text": "\n".join(lines[i:i + BOOK_LINES])}
                           for i in range(5, len(lines), BOOK_LINES)]

    if kind in ("lore_page", "botania:lore_page"):
        chunks = []
        for key in ("text", "title"):
            value = lang.get(page.get(key, ""), "")
            if value:
                chunks.append(clean_patchouli(value))
        text = "\n".join(chunks)
        return [{"type": "text", "text": c} for c in split_pages(text)] if text else []

    if kind in ("crafting", "botania:crafting_multi"):
        recipes = crafting.page_recipes(page, book.workbench)
        if not recipes:
            return []
    elif kind in STATION_PAGES:
        recipes = stations.page_recipes(page, book.stations)
        if recipes:
            recipes = [recipe for recipe in recipes if not any(
                is_removed_block(node if isinstance(node, str) else node.get("item") or node.get("block"))
                for node in stations.outputs(recipe)
            )]
            if not recipes:
                return []
    else:
        recipes = None
    if recipes is not None:
        if not recipes:
            raise ValueError(f"Empty recipe page: {page}")
        translated = lambda key: clean_patchouli(lang.get(page.get(key), ""))
        heading = translated("title") or translated("heading")
        notes = list(filter(None, (translated("text"), translated("flavor"))))
        result = []
        for r in recipes:
            result.extend(book.recipe_pages(r, heading))
        if notes:
            # Patchouli captions belong to the whole group; print them once.
            caption = "\n".join(notes)
            tail = result[-1]
            if tail["type"] == "recipe" and len(wrap_lines(tail["text"] + "\n" + caption)) <= 4:
                tail["text"] += "\n" + caption
            elif caption not in (heading, book.name_of(recipes[-1])):
                result.extend({"type": "text", "text": chunk} for chunk in split_pages(caption))
        return result

    if kind == "patchouli:empty":
        return []

    # 插图 / 进度这类：保留说明文字
    label = {"image": "插图", "quest": "进度"}.get(kind, kind)
    title = lang.get(page.get("title", ""), "")
    body = clean_patchouli(lang.get(page.get("text", ""), ""))
    text = (clean_patchouli(title) + "\n" if title else "") + body
    if not text.strip():
        text = f"[{label}]"
    return [{"type": "text", "text": c} for c in split_pages(text)]


def main() -> int:
    if not SRC.is_dir():
        print(f"找不到上游辞典目录：{SRC}（先跑 tools/fetch_lexicon.py）", file=sys.stderr)
        return 2
    if MC_LANG.is_file():
        MC_NAMES.update(json.loads(MC_LANG.read_text(encoding="utf-8")))
    lang = json.loads(LANG.read_text(encoding="utf-8")) if LANG.is_file() else {}
    if not lang:
        print(f"警告：语言文件缺失 {LANG}，词条正文会是空的", file=sys.stderr)

    book = RecipeBook(lang)
    base = SRC / "en_us"
    entries_dir = base / "entries"
    categories_dir = base / "categories"

    # 章节
    categories: dict[str, dict] = {}
    for path in sorted(categories_dir.glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        cid = strip_ns(for_category_id(path.stem))
        categories[cid] = {
            "id": cid,
            "name": clean_patchouli(lang.get(data.get("name", ""), path.stem)),
            "icon": data.get("icon", "botania:lexicon"),
            "sortnum": data.get("sortnum", 100),
            "entries": [],
        }

    # 词条
    total_pages = 0
    for path in sorted(entries_dir.rglob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        if is_removed_block(data.get("icon", "")):
            continue
        raw_category = strip_ns(data.get("category", ""))
        category = categories.get(raw_category)
        if category is None:
            continue
        title = clean_patchouli(lang.get(data.get("name", ""), path.stem))
        pages: list[dict] = []
        for page in data.get("pages", []):
            pages.extend(convert_page(page, lang, book))
        if not pages:
            continue
        entry_id = path.relative_to(entries_dir).with_suffix("").as_posix().replace("/", "_")
        if entry_id == "basics_apothecary":
            pages[0]["recipePage"] = next(i for i, p in enumerate(pages, 1) if p["type"] == "recipe")
        category["entries"].append({
            "id": entry_id,
            "title": title or entry_id,
            "icon": data.get("icon", "botania:lexicon"),
            # 上游用 sortnum 排顺序，priority 的排最前
            "_priority": 0 if data.get("priority") else 1,
            "_sortnum": data.get("sortnum", 100),
            "pages": pages,
        })
        total_pages += len(pages)

    # 词条排序：priority 优先，其次 sortnum
    for category in categories.values():
        category["entries"].sort(key=lambda e: (e.pop("_priority"), e.pop("_sortnum"), e["id"]))

    ordered = []
    for cid in CATEGORY_ORDER:
        if cid in categories:
            ordered.append(categories.pop(cid))
    ordered.extend(sorted(categories.values(), key=lambda c: (c["sortnum"], c["id"])))

    OUT.mkdir(parents=True, exist_ok=True)
    catalog = book.catalog()
    visible = ordered + catalog
    icon_ids = sorted({"minecraft:crafting_table"} | {c["icon"] for c in visible}
                      | {e["icon"] for c in visible for e in c["entries"]})
    icons = {icon: chr(0xe000 + i) for i, icon in enumerate(icon_ids)}
    for c in visible:
        c["iconGlyph"] = icons[c["icon"]]
        for e in c["entries"]:
            e["iconGlyph"] = icons[e["icon"]]
    illustrations = {page["glyph"] for category in ordered for entry in category["entries"]
                     for page in entry["pages"] if page["type"] == "image"}
    write_fonts(ASSETS, list(book.diagrams.values()), [(icons[k], book.sprite(k)) for k in icon_ids],
                structures.render(book.sprite, ASSETS), illustrations)
    payload = {"categories": ordered, "catalog": catalog, "catalogIcon": icons["minecraft:crafting_table"]}
    print(f"配方图 {len(book.diagrams)} 张，目录图标 {len(icons)} 个")
    (OUT / "lexicon.json").write_text(
        json.dumps(payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    entries_count = sum(len(c["entries"]) for c in ordered)
    print(f"章节 {len(ordered)} 个 / 词条 {entries_count} 个 / 页面 {total_pages} 页")
    for c in ordered:
        print(f"  {c['id']:22s} {len(c['entries']):3d} 词条  {c['name']}")
    print(f"输出 -> {OUT / 'lexicon.json'}")
    return 0


def for_category_id(stem: str) -> str:
    return stem


if __name__ == "__main__":
    raise SystemExit(main())
