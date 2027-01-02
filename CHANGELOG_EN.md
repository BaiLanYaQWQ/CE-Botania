# Changelog

[中文](CHANGELOG.md)

## CE-Botania 1.0.9-r2 · January 2, 2027

[Full changelog](docs/CHANGELOG-2027-01-02-EN.md) · [GitHub Release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.9-r2)

- Generating flowers try to bind to the nearest spreader within six blocks and transfer mana each tick up to its remaining capacity. Sneak-right-click a flower and then a spreader with the Wand of the Forest to rebind. Flower descriptions, Spectrolus colors and Manastar trends remain available.

## 1.0.9 · December 31, 2026

[Manual](https://github.com/BaiLanYaQWQ/CE-Botania/releases/download/v1.0.9/CE-Botania-1.0.9.zip) · [AutoPack](https://github.com/BaiLanYaQWQ/CE-Botania/releases/download/v1.0.9/CE-Botania-1.0.9-AutoPack.zip) · [Full changelog](docs/CHANGELOG-2026-12-31-EN.md)

- Added the Drums of the Wild, Canopy and Gathering, the Eye of the Ancients, Ender Overseer and Life Imbuer. Five waterlogged variants bring the core pack to 358 states.
- Added mana detection, distribution, Manastars, Open and Crafty Crates and Spreader Turntables. Narslimmus, Shulk Me Not and Dandelifeon now generate mana. Cellular Blocks save their generation and ownership.
- The four spreaders and cobblestone apothecary now use CE furniture. Added free aiming, rising-edge shots, short burst trails, flower effects and collision for 14 devices. Update both the plugin and the core pack and regenerate the client pack.

## 1.0.8 · December 30, 2026

[Manual](https://github.com/BaiLanYaQWQ/CE-Botania/releases/download/v1.0.8/CE-Botania-1.0.8.zip) · [AutoPack](https://github.com/BaiLanYaQWQ/CE-Botania/releases/download/v1.0.8/CE-Botania-1.0.8-AutoPack.zip) · [Full changelog](docs/CHANGELOG-2026-12-30-EN.md)

- The Hovering Hourglass accepts four materials, supports hoppers and emits redstone pulses. The Livingwood Avatar uses six rods, mana and redstone controls.
- Fixed placement and drops for all 16 Tall Mystical Flowers. The lightweight pack uses 353 states for 280 blocks. Both downloads include 36 optional floating flowers.
- Added three held relics, Ender Air bottling and Lexicon structure diagrams. Back up saves and move the old CE pack before upgrading. See [Installation](README_EN.md#installation).

## 1.0.7 · November 30, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.7) · [November 30 updates](docs/CHANGELOG-2026-11-30-EN.md)

- Added both Gaia Guardian rituals, combat phases and multiplayer rewards. The hard-mode Dice of Fate grants a player-bound Ring of Odin, Thor or Loki.
- The Ring of Odin adds 20 maximum health and grants immunity to specific damage types. The Ring of Thor expands the Terra Shatterer’s mining area. The Ring of Loki uses text prompts to select positions and repeat placement, interactions and mining with supported Terra tools.
- Added head, face, body and charm slots, with upstream icons for all eight empty slots. The Flügel Tiara provides flight, a dash and a HUD. The Spectator and Third Eye help locate items and mobs. The Tiny Planet redirects moving mana bursts.
- Nine grass seed variants can be planted by hand or by dispenser. The Seed of Overgrowth converts grass blocks into Enchanted Soil and speeds up supported flowers. Removed 31 cosmetic-only entries from the Other category.
- Mana, Natura and Gaia Pylons now rotate and bob, with models refreshed on the tick after placement or breaking. Alfheim portals use green particles across the portal surface and around trade outputs.

### Completed on November 29, 2026 and first released in 1.0.7

- The Elementium Axe can roll Looting and collect heads according to the victim and Looting level. The Elementium Shovel excavates matching falling blocks up to 12 blocks above and below the target. Holding the Elementium Shears shears one nearby entity every five ticks. All three tools can use mana to prevent wear and repair inventory damage.
- The Botanical Brewery can infuse Incense Sticks with 16 brews at ten times the base mana cost. Light a loaded Incense Plate with flint and steel, a fire charge or a burning projectile. It refreshes effects within 32 blocks on each axis. Waterlogging extinguishes a burning stick.
- Combine vials and flasks of the same brew in a crafting grid. The first bottle fills in slot order. Donor bottles retain any excess doses or return their original empty vessel.
- Each Alfheim portal tracks materials inserted in separate batches. Fixed incorrect block checks above removed supports.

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

## 1.0.1 · November 28, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.1)

- The Lexica Botania now opens as a vanilla written book with illustrated navigation across 11 chapters and 246 entries. Its 945 recipe diagrams show crafting-grid layouts and machine inputs and outputs. A separate index lists 862 recipes available on the server. The Petal Apothecary entry links directly to its cobblestone recipe. Both editions have an open-book model in first person.
- Fixed the cursor snapping to the centre of the screen when following book links. Tested chapter text, entry icons, the recipe shortcut and the return link in a vanilla 26.3 client.
- The Mana Tablet changes colour as it charges. The Band of Mana and Greater Band of Mana hold 500,000 and 2,000,000 mana and display a charge bar in the inventory. Bands of Aura charge portable mana items. A bound Mana Mirror can supply equipment from a pool across dimensions.
- The two accessory slots support the Ring of Dexterous Motion, Ring of Far Reach, Ring of the Mantle, Ring of Chordata and both magnetization rings. Solegnolias suppress attraction within 5 blocks, or 1 block for the petite variant. Redstone toggles suppression.
- Standard and Fabulous Mana Pools hold 1,000,000 mana, Diluted Mana Pools hold 10,000 and the Creative Mana Pool stays full while supplying mana. A Wand of the Forest or a dispenser can switch transfer direction. Manatide Bellows speed up charging items from a pool.
- Manasteel, Elementium, Terrasteel and Manaweave armour gained updated worn models and textures, armour attributes and set effects. Complete sets reduce tool mana costs by 10%, 10%, 20% and 40% respectively. Armour upgrades, Phantom Ink and Ancient Wills are also supported.

## 1.0.0 · November 27, 2026

[Download the release](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.0)

- All 103 potted plants use the vanilla flower pot collision shape. The 51 slab and 51 stair variants support their respective half-block, stacking, corner and waterlogged states.
- Three panes, two fences, two fence gates and 33 walls update when neighbours are placed or removed. Gates respond to player interaction and redstone. Existing connections are restored when saved chunks load.
- Corrected collision for the three pylons, the Alfheim portal and the Terrestrial Agglomeration Plate. The four mana pools have hollow basins on the server. All six orientations of the four bare spreaders use a centred 12×12×12-pixel cube. Vanilla clients still predict full-block collision for pools and spreaders because they use leaf carriers.
- Includes two ring slots, the Ring of Magnetization and protection from the Solegnolia. The disposable Leaves server now checks placement, connections and collision shapes.

### Installation

Use Java 25, Leaves 26.3 or a compatible Paper 26.3 server, and CraftEngine 26.9.2. Stop the server and back up the world and existing pack. Replace the old CeBotania JAR in `plugins/` with the JAR from the release ZIP. Extract the inner `CE-Botania-pack.zip` into `plugins/CraftEngine/resources/botania/` so that it directly contains `pack.yml`.

Set `misc.delay-configuration-load: true` in CraftEngine’s `config.yml`. The test server uses `block.serverside-blocks: 18000`. Allow additional capacity for other packs. Restart the server and accept the updated client resource pack.
