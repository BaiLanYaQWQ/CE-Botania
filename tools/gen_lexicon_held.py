"""Bake BotaniaBookModel's open first-person pose using the official 64x32 UV layout."""
from pathlib import Path
from math import pi, sin

from PIL import Image
from armor_geometry_test_pack import make_element, write_json
from extract_armor_geometry import bake_box, compose, pose_matrix


def generate(assets):
    # RenderLexicon clamps the opening timer at 10 ticks. Sample setupAnim at
    # time zero with the two flipping leaves at their resting offsets (0.1, 0.9).
    angle = 1.25 * 10 / 12
    page_x = sin(angle)
    parts = (
        ((0, 0), (-6, -5, -.005, 6, 10, .005), (0, 0, -1), pi + angle),
        ((16, 0), (0, -5, -.005, 6, 10, .005), (0, 0, 1), -angle),
        ((12, 0), (-1, -5, .005, 2, 10, .005), (0, 0, 0), pi / 2),
        ((0, 10), (0, -4, -.99, 5, 8, 1), (page_x, 0, 0), angle),
        ((12, 10), (0, -4, -.01, 5, 8, 1), (page_x, 0, 0), -angle),
        ((24, 10), (0, -4, 0, 5, 8, .005), (page_x, 0, 0), angle * .8),
        ((24, 10), (0, -4, 0, 5, 8, .005), (page_x, 0, 0), -angle * .8),
    )
    # The Java book opens towards +X. Point that axis towards the camera (+Z),
    # before applying the separate hand transforms, so both hands see the pages.
    facing_reader = pose_matrix((0, 0, -1.5), (0, -pi / 2, 0))
    elements = []
    for uv, box, offset, rotation in parts:
        matrix = compose(facing_reader, pose_matrix(offset, (0, rotation, 0)))
        mesh = bake_box(box, uv, False, None, (0, 0, 0), matrix, (64, 32))
        elements.append(make_element({"matrix_transformed": matrix, "path": "book"}, mesh, 8, 64))
    for name in ("lexicon", "lexicon_elven"):
        sprite = f"item/held/{name}"
        tex_path = assets / f"textures/{sprite}.png"
        tex_path.parent.mkdir(parents=True, exist_ok=True)
        source = Image.open(assets / f"textures/item/{name}_3d.png").convert("RGBA")
        atlas = Image.new("RGBA", (source.width, source.width))
        atlas.paste(source)
        atlas.save(tex_path)
        model = {"textures": {"armor": "botania:" + sprite, "particle": "#armor"}}
        if name == "lexicon":
            # Pages face +Z in the baked mesh. Pitch them towards +Y so the
            # spine rises 30 degrees away from the player in either hand.
            hand = {"rotation": [-60, 0, 180], "translation": [-2, 3, -4], "scale": [1.12]*3}
            model.update(elements=elements, display={k: hand for k in
                         ("firstperson_righthand", "firstperson_lefthand")})
        else:
            model["parent"] = "botania:item/held/lexicon"
        write_json(assets / f"models/{sprite}.json", model)


if __name__ == "__main__":
    generate(Path(__file__).resolve().parents[1] / "pack/resourcepack/assets/botania")
