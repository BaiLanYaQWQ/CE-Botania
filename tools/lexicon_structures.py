"""Render the server's multiblock building guides for the written book."""

from PIL import Image, ImageDraw

BLOCKS = {
    "W": "botania:livingwood_log",
    "G": "botania:glimmering_livingwood_log",
    "C": "botania:alfheim_portal",
    "P": "botania:natura_pylon",
    "M": "botania:mana_pool",
    "T": "botania:terra_plate",
    "R": "botania:livingrock",
    "L": "minecraft:lapis_block",
}

LETTER_PIXELS = {
    "W": ("10001", "10001", "10101", "10101", "01010"),
    "G": ("011", "100", "101", "101", "011"),
    "C": ("011", "100", "100", "100", "011"),
    "P": ("110", "101", "110", "100", "100"),
    "M": ("10001", "11011", "10101", "10001", "10001"),
    "T": ("111", "010", "010", "010", "010"),
    "R": ("110", "101", "110", "101", "101"),
    "L": ("100", "100", "100", "100", "111"),
}

BLOCK_FACES = {
    "W": "livingwood_log",
    "G": "glimmering_livingwood_log",
    "R": "livingrock",
}

# Dots mark empty cells; a dash marks a frame corner that can be omitted.
FRAME = ("-WGW-", "W...W", "G...G", "W...W", "-WCW-")
TERRA_UPPER = ("...", ".T.", "...")
TERRA_BASE = ("RLR", "LRL", "RLR")


def render(sprite, assets):
    """Show side textures for the frame and unobtrusive badges for the legend."""
    faces = {}
    for symbol, texture in BLOCK_FACES.items():
        with Image.open(assets / f"textures/block/{texture}.png") as source:
            faces[symbol] = source.convert("RGBA").crop((0, 0, source.width, source.width))
    dark = (72, 51, 35, 255)
    paper = (246, 229, 190, 255)

    def canvas():
        image = Image.new("RGBA", (106, 70))
        pen = ImageDraw.Draw(image)
        pen.rounded_rectangle((0, 0, 105, 69), radius=4, fill=paper, outline=dark)
        return image, pen

    def grid(image, pen, rows, x, y, size):
        for dy, row in enumerate(rows):
            for dx, symbol in enumerate(row):
                if symbol == " ":
                    continue
                left, top = x + dx * size, y + dy * size
                bounds = (left, top, left + size - 1, top + size - 1)
                if symbol not in BLOCKS:
                    pen.rectangle(bounds, outline=(225, 205, 167))
                    pen.text((left + size // 2, top + size // 2), symbol,
                             anchor="mm", fill=(158, 133, 99))
                    continue
                pen.rectangle(bounds, fill=(230, 210, 171), outline=(141, 112, 78))
                icon = faces[symbol] if symbol in faces else sprite(BLOCKS[symbol])
                icon = icon.resize((size - 2, size - 2), Image.Resampling.NEAREST)
                image.alpha_composite(icon, (left + 1, top + 1))
                pixels = LETTER_PIXELS[symbol]
                badge_x = left + size - len(pixels[0]) - 2
                badge_y = top + size - 7
                pen.rectangle((badge_x, badge_y, left + size - 1, badge_y + 6), fill=dark)
                for pixel_y, row in enumerate(pixels, badge_y + 1):
                    for pixel_x, pixel in enumerate(row, badge_x + 1):
                        if pixel == "1":
                            pen.point((pixel_x, pixel_y), fill=paper)

    frame, pen = canvas()
    grid(frame, pen, FRAME, 21, 3, 13)
    for row, height in enumerate(range(4, -1, -1)):
        pen.text((16, 9 + 13 * row), str(height), anchor="rm", fill=dark)

    # Place the pools three blocks from the core to clear both sides of the frame.
    power, pen = canvas()
    grid(power, pen, ("P     P", "M  C  M"), 4, 21, 14)
    pen.text((11, 60), "-3", anchor="mm", fill=dark)
    pen.text((53, 60), "0", anchor="mm", fill=dark)
    pen.text((95, 60), "+3", anchor="mm", fill=dark)

    plate, pen = canvas()
    for x, name, rows in ((5, "Y+1", TERRA_UPPER), (55, "Y", TERRA_BASE)):
        pen.text((x + 22, 10), name, anchor="mm", fill=dark)
        grid(plate, pen, rows, x, 18, 15)
    return (("\ue020", frame), ("\ue021", power), ("\ue022", plate))


PAGES = {
    "botania:alfheim_portal": (("portal_frame", "\ue020"), ("portal_power", "\ue021")),
    "botania:terra_plate": (("terra_plate", "\ue022"), ("terra_compatibility", None)),
}


def page(key, glyph=None):
    result = {"type": "structure" if glyph else "text",
              "translation": "botania.lexicon.structure." + key, "text": ZH[key]}
    if glyph:
        result["glyph"] = glyph
    return result


ZH = {
    "portal_frame": "正视图，沿 X 或 Z 轴\nW 活木原木 ×8\nG 微光活木原木 ×3\nC 底层中央放核心\n. 通道空  - 四角可省",
    "portal_power": "供能示例，与门同平面\nP 自然水晶 M 魔力池\nC 核心，左右各三格\n水晶紧贴池子正上方\n至少两组，位置可调整",
    "portal_activation": "以核心为原点，每个魔力池的 X、Y、Z 偏移均须在 ±5 格内。池子合计储有 200,000 魔力后，用森林法杖右击核心开启。",
    "portal_compatibility": "上游要求 3 块微光活木原木，并以自然水晶位置算范围。本服门框所用 11 块原木可以全用普通活木，原木朝向不限；供能范围从魔力池算，也接受其他水晶。",
    "terra_operation": "给魔力池和泰拉凝聚板各装一个火花，让池子给板供魔。等板储满 500,000 魔力，将魔力钢锭、魔力钻石和魔力珍珠各一份丢在板上。右击凝聚板，获得 1 枚泰拉钢锭。",
    "terra_compatibility": "本服底座使用普通活石及原版青金石块。上游也允许用微光石替代活石。",
    "terra_plate": "两层俯视，朝向不限\nT 泰拉凝聚板居中\nR 活石 ×5（角和中心）\nL 青金石块 ×4（边中）\n. 无需放置",
}
