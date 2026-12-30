"""Pack illustrated book pages and inline index icons into vanilla bitmap fonts."""
from pathlib import Path
from PIL import Image

from gen_reading_assets import PICTURES, glyph, write_json


def sheets(assets: Path, name, pictures, cell, height, ascent):
    providers = []
    columns = 16 if name == "icons" else 4
    per_sheet = columns * 8
    output = assets / "textures/gui/lexicon"
    output.mkdir(parents=True, exist_ok=True)
    for start in range(0, len(pictures), per_sheet):
        batch = pictures[start:start + per_sheet]
        rows = (len(batch) + columns - 1) // columns
        atlas = Image.new("RGBA", (columns * cell[0], rows * cell[1]))
        chars = [["\0"] * columns for _ in range(rows)]
        for i, (char, image) in enumerate(batch):
            row, col = divmod(i, columns)
            if image.width > cell[0] or image.height > cell[1] or image.getbbox() is None:
                raise ValueError(f"Invalid bitmap for {name} U+{ord(char):04X}: {image.size}")
            atlas.alpha_composite(image, (col * cell[0], row * cell[1]))
            chars[row][col] = char
        filename = f"{name}_{start // per_sheet:02}.png"
        atlas.save(output / filename)
        providers.append({"type": "bitmap", "file": f"botania:gui/lexicon/{filename}",
                          "height": height, "ascent": ascent, "chars": ["".join(r) for r in chars]})
    # The sheet directory belongs to this generator. Drop sheets beyond the new last page.
    used = {p["file"].rsplit("/", 1)[-1] for p in providers}
    for old in output.glob(f"{name}_*.png"):
        if old.name not in used:
            old.unlink()
    return providers


def write_fonts(assets, diagrams, icons, structures, illustrations):
    pictures = [{"type": "bitmap", "file": f"botania:gui/entries/{name}.png",
                 "height": 96, "ascent": 7, "chars": [glyph(name)]}
                for name in PICTURES if glyph(name) in illustrations]
    pictures.extend(sheets(assets, "recipes", diagrams, (108, 70), 70, 7))
    pictures.extend(sheets(assets, "structures", structures, (108, 70), 70, 7))
    write_json(assets / "font/lexicon.json", {"providers": pictures})
    write_json(assets / "font/lexicon_index.json",
               {"providers": sheets(assets, "icons", icons, (16, 16), 13, 8)})
