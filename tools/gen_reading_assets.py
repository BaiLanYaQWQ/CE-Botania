"""Resource-pack geometry for the GUI mana gauge and bitmap glyphs for book illustrations."""
import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "pack/resourcepack/assets/botania"
# Append new pictures to keep code points stable for existing books.
PICTURES = ("apothecary", "flowers", "pure_daisy", "baubles", "trinkets", "craft_crate",
            "metamorphic_stones_0", "metamorphic_stones_1", "spreader",
            *(f"azulejos_{i}" for i in range(4)), *(f"banner_{i}" for i in range(4)))


def glyph(name):
    return chr(0xE000 + PICTURES.index(name))


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def generate(assets):
    palette = assets / "textures/item/mana_bar/palette.png"
    palette.parent.mkdir(parents=True, exist_ok=True)
    image = Image.new("RGB", (16, 16))
    image.paste((255, 255, 255), (8, 0, 16, 16))
    image.save(palette)
    for width in range(14):
        track = {"from": [2, 1, 9], "to": [15, 3, 9], "faces": {
            "south": {"uv": [1, 1, 7, 15], "texture": "#palette"}}}
        elements = [track]
        if width:
            elements.append({"from": [2, 2, 9.1], "to": [2 + width, 3, 9.1], "faces": {
                "south": {"uv": [9, 1, 15, 15], "texture": "#palette", "tintindex": 0}}})
        write_json(assets / f"models/item/mana_bar/{width}.json", {
            "gui_light": "front", "textures": {"palette": "botania:item/mana_bar/palette"},
            "elements": elements})


if __name__ == "__main__":
    generate(ASSETS)
