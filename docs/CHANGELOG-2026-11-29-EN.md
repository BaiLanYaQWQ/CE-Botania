# Changelog · 2026-11-29

[README](../README_EN.md) · [中文](更新日志-2026-11-29.md) · [2026-11-30](CHANGELOG-2026-11-30-EN.md) · [2026-11-28](CHANGELOG-2026-11-28-EN.md)

## 1.0.6 · November 29, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.6)

- The plugin now ships as `CE-Botania-1.0.6.jar`. When upgrading, remove the previous Chinese-named JAR from `plugins/`.
- Mana Pools select infusion recipes using the catalyst underneath, for both held and dropped items. Alfheim trades require two Manasteel Ingots or Blocks per Elementium Ingot or Block and accept split stacks.
- The Runic Altar accepts exactly the mana its recipe needs and returns input runes after Survival crafting. Player heads need 22,500 mana and a named name tag or a signed book containing skin data. The Rune of Earth requires a red or brown mushroom.
- The Thermalily consumes a nearby lava source, burns for 600 ticks, then cools down. Early lava resets the cooldown. The Rafflowsia can consume one special flower every 40 ticks, with mana determined by its feeding history.
- Craft Floral Fertilizer from bone meal and any four dyes. Use it on the ground to grow Mystical Flowers or Shimmering Mushrooms. Only mushrooms grow in ultrawarm dimensions.
- The Flower Pouch collects all 16 colors of regular and tall Mystical Flowers, with one stack per color and height. Use the pouch to open it or sneak-use a chest to unload it. The Vitreous Pickaxe can now be crafted from two glass blocks, a Manasteel Ingot and two Livingwood Twigs.
- The Botanical Brewery makes 20 brews in multi-use vials and flasks. The necklace slot accepts the Tainted Blood Pendant with 15 infusions and brew-specific mana upkeep.
- The Cirrus and Nimbus Amulets grant one and two extra jumps respectively in the necklace slot. Each air jump resets fall distance and adds 0.3 exhaustion, even with no mana available.
- Landing restores the jump allowance. Changing amulets in midair preserves the number used. After an air jump, wearing Cirrus or Nimbus on landing multiplies the fall buffer of any of the three travel sashes by 2 or 3 respectively.
- Added the Snowflake Pendant to the necklace slot. It freezes exposed water sources, leaves snow on suitable ground and lets the wearer walk across powder snow. Sneaking pauses ice and snow formation. Frosted ice melts naturally.
- Empty bauble slots now use the Lexica’s belt, ring and necklace silhouettes. Occupied slots show the equipped items.
- The Vitreous Pickaxe has 125 durability, 4.8 mining speed, wood-tier harvesting and glass-specific Silk Touch drops. It supports torch placement and mana repair.
- The Livingwood and Crystal Bows now draw, shoot and display their pull stages. The Crystal Bow reaches full draw in 10 ticks, materializes ordinary arrows and supports spectral and tipped ammunition. Players’ old paper bows upgrade in their inventory.

## 1.0.5 · November 29, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.5)

- The Globetrotter’s and Planestrider’s Sashes now fit the belt slot. The Globetrotter’s Sash adds 0.085 forward speed per qualifying tick, 0.3 jump velocity and 4 blocks of safe fall distance.
- The Planestrider’s Sash starts at zero and builds its next forward boost by 0.00035 per qualifying tick, up to 0.25. Coasting and moving through the air preserve the boost. Coming to rest while powered clears it. The boost stays with the sash when swapping belts.
- All three travel sashes consume 1 mana every 10 ticks of sustained forward movement. Running out of mana disables acceleration and the jump and step bonuses, while preserving the equipped sash’s fall buffer.

## 1.0.4 · November 29, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.4)

- Added dedicated belt and necklace slots alongside both ring slots. Upgrading preserves each equipped ring’s position, custom name and stored mana.
- The Sojourner’s Sash boosts forward movement, jumping and step height when powered. Sustained forward movement costs 1 mana every 10 ticks. Wearing it grants 2 extra blocks of safe fall distance even with no mana. The Tectonic Girdle grants ordinary and explosion knockback resistance without consuming mana.
- Both the Pyroclast and Crimson Pendants extinguish the wearer each tick. The wearer still takes direct fire and lava damage with the Pyroclast Pendant. The Crimson Pendant also grants immunity to fire-tagged damage, including lava.

## 1.0.3 · November 29, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.3)

- The Elementium Pickaxe now has 720 durability, 20 enchantability and diamond-tier harvesting. Its base mining speed is 6.2 on pickaxe blocks and 1 on other blocks. Existing picks keep their wear, enchantments and custom names.
- Right-clicking a block with a Manasteel or Elementium Pickaxe tries torches in inventory order. A block held in the offhand takes precedence over a main-hand pickaxe. Successful placement has a five-tick cooldown.
- The Elementium Pickaxe filters the resulting drops. Cobblestone, gravel and sand are always discarded. Sneaking keeps semi-disposable drops such as granite, tuff and Silk Touch stone. Ores and their valuable drops are retained.

## 1.0.2 · November 29, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.2)

- The Ring of Correction now works in either ring slot. While mining, it swaps the held tool with a higher-priority effective tool in place, preserving stack counts, durability, enchantments and custom data.
- Each equipped Great Fairy Ring adds 25 percentage points to the retaliating pixie chance, stacking with Elementium armour and a main-hand Elementium Sword up to 100%. Unequipping the ring leaves the equipment bonuses intact.

## November 29 changes included in 1.0.7

[Released November 30](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.7)

- The Elementium Axe can roll Looting and collect heads according to the victim and Looting level. The Elementium Shovel excavates matching falling blocks up to 12 blocks above and below the target. Holding the Elementium Shears shears one nearby entity every five ticks. All three tools can use mana to prevent wear and repair inventory damage.
- The Botanical Brewery can infuse Incense Sticks with 16 brews at ten times the base mana cost. Light a loaded Incense Plate with flint and steel, a fire charge or a burning projectile. It refreshes effects within 32 blocks on each axis. Waterlogging extinguishes a burning stick.
- Combine vials and flasks of the same brew in a crafting grid. The first bottle fills in slot order. Donor bottles retain any excess doses or return their original empty vessel.
- Each Alfheim portal tracks materials inserted in separate batches. Fixed incorrect block checks above removed supports.
