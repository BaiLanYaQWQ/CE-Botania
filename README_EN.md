<p align="center">
  <img src="assets/community/lexica.png" width="96" height="96" alt="Elven Lexica Botania">
</p>

# CeBotania — Recreating Botania on CraftEngine

> **1.0.9-r2 · Official release · January 2, 2027**
>
> Generating flowers now send mana to their bound spreaders. This release adds mana enchanting, mana pumps and spark upgrades, and fixes mystical flower displays after `/ce reload all`.

**Choose one edition** · [Manual ZIP](https://github.com/BaiLanYaQWQ/CE-Botania/releases/download/v1.0.9-r2/CE-Botania-1.0.9-r2.zip) · [AutoPack ZIP](https://github.com/BaiLanYaQWQ/CE-Botania/releases/download/v1.0.9-r2/CE-Botania-1.0.9-r2-AutoPack.zip) · [Installation](#installation)

[English changelog](docs/CHANGELOG-2027-01-02-EN.md) · [中文更新日志](docs/更新日志-2027-01-02.md) · [All releases](CHANGELOG_EN.md)

[中文](README.md) | English

Previous updates · [2026-12-30](docs/CHANGELOG-2026-12-30-EN.md) · [2026-11-30](docs/CHANGELOG-2026-11-30-EN.md) · [2026-11-29](docs/CHANGELOG-2026-11-29-EN.md) · [2026-11-28](docs/CHANGELOG-2026-11-28-EN.md) · [2026-11-11](docs/CHANGELOG-2026-11-11-EN.md) · [2026-11-10](docs/CHANGELOG-2026-11-10-EN.md) · [2026-11-09](docs/CHANGELOG-2026-11-09-EN.md)

---

## Lexica Botania

| Contents · Page 1 | Contents · Page 2 |
| --- | --- |
| <img src="assets/readme/lexica-contents.png" width="280" alt="Chinese Lexica contents showing basics, mana and flowers"> | <img src="assets/readme/lexica-contents-2.png" width="280" alt="Chinese Lexica contents showing baubles, Alfheim and the recipe index"> |

| Petal Apothecary illustration | Petal Apothecary crafting recipe |
| --- | --- |
| <img src="assets/readme/lexica-apothecary.png" width="280" alt="Petal Apothecary model in the Chinese Lexica"> | <img src="assets/readme/lexica-recipe.png" width="280" alt="Petal Apothecary recipe using six cobblestone and one Mystical Petal"> |

## Armor Sets

![Four equipped armor sets in-game](assets/readme/armor-sets.png)

From left to right, Manasteel, Elementium, Manaweave and Terrasteel.

## Bauble Slots

<img src="assets/readme/bauble-slots.png" width="460" alt="The bauble menu showing all eight empty slots and their icons">

## Alfheim Portal

![An active Alfheim Portal flanked by two Natura Pylons and two Mana Pools](assets/readme/alfheim-portal.png)

## Mana Spreaders and Devices

![Mana, Redstone, Elven and Gaia Spreaders](assets/readme/mana-spreaders.png)

From left to right, Mana, Redstone, Elven and Gaia Spreaders.

### Using the devices in 1.0.9-r2

- **Placement and aiming** — Place one against a floor, wall or ceiling. Look down at least 75° to aim straight up or look up at least 75° to aim straight down. Both work while standing. At shallower angles the nozzle faces you in one of eight horizontal directions. Looking east and 70° down places a west-facing spreader. Sneak to place at the precise reverse angle of your line of sight. Hold a Wand of the Forest in your main hand and sneak-right-click the spreader, then sneak-right-click a target block. Selecting the same spreader again cancels. Sneak-right-click air to clear a selection or switch modes. In function mode, click the spreader surface while sneaking to fine-tune the angle. A generating flower automatically binds to the nearest mana spreader within six blocks; you can also select the flower while sneaking and then sneak-right-click a spreader within six blocks to bind it manually. Each flower pushes all its stored mana to its bound spreader every tick.
- **Rotation and bursts** — Place a spreader above a Spreader Turntable. Right-click the turntable with the wand to cycle through 1–6 degrees per tick. Sneak-right-click to reverse. Redstone power pauses rotation. Mana and Gaia bursts glow green, Redstone bursts glow red and Elven bursts glow pink. Each translucent wisp has two fading points behind it. All three disappear on impact.
- **Redstone Mana Spreader** — Each rising edge attempts one 160-mana shot, even without a receiver. Holding power does not repeat the shot. An edge is skipped if mana is low or a burst is still in flight. Cycle the signal again when ready.
- **Petal Apothecary** — Place the cobblestone basin on the ground. Right-click with a water bucket, then with ingredients and seeds. Sneak-right-click with an empty hand to retrieve the last item. Crafting ejects the result and drains the basin. Existing basins convert to CE blocks as chunks load, keeping water and ingredients.
- **Generating flowers** — Endoflames emit flames while working. Hydroangeas and Thermalilies emit blue and red wisps. Stored mana increases the chance of a sparkle, with at most one custom sprite per flower.
- **Narslimmus** — Every five ticks it eats at most one slime that spawned naturally in a slime chunk. Sizes 1, 2 and 4 yield 2,400, 4,800 and 19,200 mana. Spawners and splits do not count. Keep a spreader nearby because the flower still eats when full.
- **Shulk Me Not** — Empty its buffer first. A shulker and its hostile target must both be less than eight blocks from the flower’s center. When the target levitates, the flower consumes both for 75,000 mana.
- **Dandelifeon and Cellular Blocks** — Place cells at flower level and power the flower with redstone. Its default 25×25 field advances every ten ticks. Three neighbors produce a birth, and two or three keep a cell alive. Guide births into empty spaces in the central 3×3 to earn 60 mana per generation, up to a buffer of 50,000. Cut power to pause. Recover blocks with Silk Touch.
- **Mana Pools and Runic Altar** — CE furniture renders all four basins and the altar. The original blocks store mana, sparks and ingredients. Pools have separate rims and recessed floors and show a liquid surface when charged. Breaking an unfinished altar refunds its ingredients and any livingrock on top.
- **Device collision** — The Hovering Hourglass, Livingwood Avatar, Animated Torch and Botanical Brewery also use CE furniture for collision. Place them with the same items and keep existing redstone and hopper connections.
- **Monitoring and distribution** — A real burst passing through a Mana Detector triggers a four-tick signal at strength 15. A Mana Distributor splits the burst evenly among non-full pools at its horizontal sides, rounding down. A Manastar monitors the total mana in neighboring pools. Blue indicates a gain and red a loss. Mana Voids can absorb bursts directly.
- **Automation** — An Open Crate drops items straight down. Redstone delays flower pickup by 200 ticks. Feed a Crafty Crate from a hopper in crafting grid order. Apply a pattern or use placeholders to leave gaps. Filling all open slots crafts automatically. Right-click with the wand to try crafting early or eject unmatched ingredients. Blocked crates retain their contents.
- **Drums** — Aim a Redstone Mana Spreader at a drum and pulse it. The Drum of the Wild harvests up to 32 plants within 12 blocks horizontally and 3 vertically. The Drum of the Canopy clears up to 48 leaves or vines within 9 horizontally and 7 vertically. The Drum of the Gathering affects animals within 10 blocks and shears up to five per burst. Drop buckets at the feet of adult cows, mooshrooms or goats for milk, or bowls by mooshrooms for stew. An unpowered Bergamute protects targets within four blocks of the flower.
- **Eye of the Ancients** — A comparator reads the animal count within six blocks, capped at 15. Sneak-right-click with a Wand of the Forest in your main hand to cycle through all animals, adults and babies. A dispenser facing the eye can also use a wand to change modes.
- **Ender Overseer** — Looking at the block within 64 blocks produces a redstone signal of 15. Glass allows sight through it. A solid wall, a carved pumpkin helmet or spectator mode prevents activation.
- **Life Imbuer** — Place it directly above a vanilla spawner and supply mana bursts. It spends six mana per working tick when no nearby player activates the spawner. It stops requesting mana at 160 and accepts bursts already in flight up to 480. The chunk must be ticking entities and stays subject to normal unloading.
- **Mana Enchanting and Lens Devices** — Form the Mana Enchanter from lapis lazuli, an obsidian base, ten matching flowers and six Mana Pylons, then activate it with a Wand of the Forest. Place a single enchantable item; nearby dropped enchanted books supply enchantments without being consumed, and sparks or mana bursts pay the staged cost. The Tiny Planet directs nearby mana bursts within eight blocks. The Spark Tinkerer stores one spark augment, swaps it with a matching horizontal neighbouring spark host on a redstone rising edge, and outputs comparator signals 0 or 2–5. The Mana Prism holds a lens and changes bursts passing through it unless powered; a Flash Lens creates Mana Flames that retain colour and waterlogging. The Mana Pump moves mana between a pool and a mana pool minecart at up to 10,000 per tick and pauses when powered; each cart holds 1,000,000 mana.
- **Upgrading** — Stop the server and back up the world. Update the plugin and core CE pack together, keep the CE cache and regenerate the client pack. Legacy spreaders convert when chunks load, retaining mana, facing and flower bindings. The 403 registered block states include 24 spreader states and two apothecary states.

![Mana Pool, Runic Altar and Petal Apothecary](assets/readme/mana-devices.png)

From left to right, Mana Pool, Runic Altar and Petal Apothecary.

## Pylons

![Model preview of the Mana, Natura and Gaia Pylons](assets/readme/pylon-models.png)

From left to right, Mana, Natura and Gaia Pylons.

## A note on AI involvement

This project is **developed with heavy AI assistance**. The plugin source, CraftEngine config
generators, asset/recipe extraction scripts, and both language versions of the docs are
AI-drafted, then debugged and verified by a human on a live test server.

All upstream assets (textures, models, recipe numbers) remain the property of
**Vazkii and the Botania contributors**. This project only ports the gameplay from
Forge (mod) to Paper (plugin) and claims no rights over the original assets.

---

## Where the port stands

> Progress from a wild flower to runes, manasteel gear, terrasteel and Alfheim trading.

| Feature | Status | Notes |
|---|---|---|
| Mystical flower worldgen | ✅ | 16 colours, scattered on grass in new chunks |
| Harvesting single-block mystical flowers | ✅ | 2–3 petals of matching colour; shears drop the whole flower |
| Petal apothecary | ✅ | Fill with water → insert → output drops; **44 recipes**, one apothecary crafts them all |
| Generating flowers | ✅ | **13 types**. One coal fuels an Endoflame for 40 seconds and produces about 1,200 mana with continuous transfer. |
| Functional flowers | ✅ | **20 types**, costs and intervals aligned with upstream |
| Mana spreader | ✅ | 16-block scan, relay chains, adjacent pool extraction and four variants. Aim horizontally, vertically or at any angle |
| Mana pool | ✅ | Normal and fabulous pools store 1,000,000 mana and diluted pools store 10,000. Creative pools stay at 1,000,000 while supplying mana. |
| Mana Tablet | ✅ | Craft with eight livingrock around a mana pearl or mana diamond. Drop the tablet into a pool to empty it. Sneak-use the Wand of the Forest on the pool to reverse the flow. Each tablet stores 500,000 mana and transfers up to 1,000 per tick without bellows. A charged tablet in the inventory or offhand can absorb durability damage once compatible equipment runs out of its own mana. |
| Mana Mirror | ✅ | Sneak-use the mirror on a pool to bind it. Gear can draw from the bound pool through a mirror in the inventory or offhand, including across dimensions. A withdrawal can load the pool’s saved chunk. Dropped mirrors do not exchange mana with pools. |
| Mana infusion | ✅ | **158 recipes**. Use an item on the pool or drop it in. Recipes matching the catalyst underneath take priority. |
| Runic altar | ✅ | **17 recipes**, insert ingredients, supply mana, add livingrock and finish with the Wand of the Forest. Mana intake is capped at the recipe cost. Survival crafting returns input runes. |
| Pure daisy | ✅ | 3×3×1 area, 40-tick delay per conversion |
| Manasteel tools & armour | ✅ | Values match upstream, mana repairs durability |
| Wand of the Forest | ✅ | Inspect mana, show flower info, bind flowers, rotate spreaders |
| **Lexicon** | ✅ | 11 chapters and 244 Chinese entries, illustrated indexes, crafting and machine diagrams, a server recipe index and 3 multiblock diagrams |
| **Terrasteel line** | ✅ | Agglomeration plate + three tools (3×3 mine / tree felling / beam) |
| **Alfheim portal** | ✅ | 11-block livingwood frame (both orientations) + states + 14 trades. Two Manasteel Ingots or Blocks yield one Elementium Ingot or Block. |
| **Spark system** | ✅ | Installs on pools/altars/plates, 16-block radius, particles only on transfer |
| Lightweight decorations | ✅ | Livingrock and livingwood slabs, plus all 16 colours of potted mystical flowers with vanilla pot collision. |

**The 1.0.9-r2 lightweight pack** includes 280 blocks, 862 item definitions (including render items), 438 CraftEngine recipes and 61 tag groups. The optional pack adds 36 furniture items and recipes.

### Hourglass and avatar

- Each item in a stack of sand, red sand or soul sand adds 1, 10 or 60 seconds respectively. Mana Powder counts incoming bursts. Each flip powers redstone at strength 15 for four ticks and triggers adjacent Animated Redstone Torches. Use the Wand of the Forest to lock or unlock manual access.
- Right-click the Livingwood Avatar with a Rod of the Lands, Plentiful Mantle, Hells, Unstable Reservoir, Bifrost or Skies. Aim a spreader at it to supply mana. Redstone pauses casting. Right-click again to retrieve the rod and retain the balance. Aim the Wand of the Forest at a device to read its status.
- Tall Mystical Flowers require two free blocks. Breaking either half in survival yields one flower of the same colour.

## Progression pipeline

```
Mystical flower --break--> petal --+--> petal apothecary (fill with water)
                                   |            |
                                   |            v
                                   |      functional / generating flowers
                                   |            |
                                   |          generate
                                   |            v
                                   |     mana spreader --> mana pool
                                   |                          |
                    +--------------+                          +--------------+
                    v                                                        v
              mana infusion                                        spark (16-block circle relay)
        manasteel / mana diamond / mana pearl                           |
                    |                                                    v
                    v                                          runic altar --> runes
        agglomeration plate --> terrasteel ingot                        |
                    |                                                    v
                    v                                          terrasteel tools & armour
              Alfheim portal --> elementium / dreamwood / elf glass
```

> Single-block mystical flowers, shimmering flowers and glimmering mushrooms can drop petals. Tall Mystical Flowers drop whole.
> Vanilla flowers do **not** drop Botania petals.

## Floral Fertilizer and the Flower Pouch (1.0.6)

Craft one Floral Fertilizer from one bone meal and four dyes of any colors. Use it on grass to grow Mystical Flowers or on either type of nylium to grow Shimmering Mushrooms. Mycelium and podzol can grow either. In ultrawarm dimensions only mushrooms grow.

Craft a Flower Pouch from five wool blocks and one Mystical Petal. Carry the pouch in your inventory or offhand to collect one stack of each of the 16 colors of both regular and tall Mystical Flowers. Selecting the pouch in your main hand pauses automatic collection into that pouch. Use it to open the color slots, shift-click to move flowers, or sneak-use a chest to transfer as many flowers as it can hold.

## Using the pickaxes

The Elementium Pickaxe now has 720 durability, 20 enchantability and diamond-tier harvesting. Its base mining speed is 6.2 on pickaxe blocks and 1 on other blocks. Existing picks keep their wear, enchantments and custom names. Right-clicking a block with a Manasteel or Elementium Pickaxe tries torches in inventory order. A block held in the offhand takes precedence over a main-hand pickaxe. Successful placement has a five-tick cooldown. The Elementium Pickaxe filters the resulting drops. Cobblestone, gravel and sand are always discarded. Sneaking keeps semi-disposable drops such as granite, tuff and Silk Touch stone. Ores and their valuable drops are retained.

**1.0.6.** Craft the Vitreous Pickaxe from two glass blocks, a Manasteel Ingot and two Livingwood Twigs. It has 125 durability, 4.8 mining speed on pickaxe blocks and wood-tier harvesting. It collects glass blocks and panes intact and can place torches on right-click. It can spend 160 mana per point of wear or repair one point per inventory tick for 120 mana.

### Livingwood and Crystal Bows (1.0.6)

Both bows have 500 durability. The Livingwood Bow uses regular ammunition, draws fully in 20 ticks and can spend 40 mana to prevent a point of wear. The Crystal Bow draws fully in 10 ticks. Starting a draw in survival requires 200 mana, or 100 with Infinity. An empty quiver produces an ordinary arrow. Equipped ordinary arrows are retained. Neither kind can be picked up in survival. Selected spectral and tipped arrows are consumed and retain their effects. Both bows repair one point of wear per inventory tick for 80 mana.

## Build and distribution

Use JDK 25, Python 3 and PyYAML. The build targets the CraftEngine 26.12.1 API. Release tests use RedVein 26.3 and CraftEngine 26.9.2. Run the following command from the repository root.

```bash
plugin/gradlew -p plugin releaseZip
```

Both editions are written to `dist/ce-botania-latest/` with identical gameplay and core CE resources.

| Archive | Contents |
| --- | --- |
| `CE-Botania-1.0.9-r2.zip` | Regular JAR, separate `CE-Botania-pack.zip`, optional floating flowers and installation notes |
| `CE-Botania-1.0.9-r2-AutoPack.zip` | AutoPack JAR with embedded core resources, optional floating flowers and installation notes |

## Installation

1. Stop the server. Back up worlds, player data, plugins and CraftEngine. Preserve `CraftEngine/cache/`. When upgrading from 1.0.7 or switching editions, move the previous `botania/` outside CE's `resources/`.
2. Install CraftEngine. Set `misc.delay-configuration-load: true` in its `config.yml`. Allow **403 Botania block states** in `block.serverside-blocks`, plus the requirements of other packs.
3. Put **one CeBotania JAR** in `plugins/`. For the manual edition, extract `CE-Botania-pack.zip` into `plugins/CraftEngine/resources/botania/` with `pack.yml` at its root. AutoPack installs the pack on first startup and backs up unchanged managed packs before replacing them on upgrade. If you see `AutoPack PRESERVED`, a manual installation or local edits were left intact. Stop the server, move that directory outside resources, restart, then merge your changes from the backup.
4. Optionally extract `CE-Botania-floating-furniture.zip` to `plugins/CraftEngine/resources/botania_floating/`. Remove any earlier trial pack first. Craft a floating flower by placing a functional flower, Pasture Seeds and dirt in one column from top to bottom.
5. Start the server and run `ce workflow default` in the console. Distribute the regenerated client resource pack.

Old decorations are [migrated](plugin/src/main/resources/data/retired_blocks.json) as chunks, inventories and items load. Appearance can change. Restore the full backup to roll back. In 1.0.9-r2, CE furniture approximates player collision with groups of hitboxes. The server uses full block geometry for dropped items. Vanilla display effects may differ from the mod.

## Acceptance tests

Run from the repository root with an initialized Leaves 26.3 and CraftEngine
test server template.

```bash
python3 tools/acceptance/run.py --server-template /path/to/Server
```

The runner builds the plugin and an independent probe, then starts an isolated copy with
the current pack. It checks both Alfheim portal orientations, trade boundaries, mystical
flowers in fresh chunks, and spark transfers across chunk and distance boundaries and after
chunk reload. The server log and production JAR SHA-256 are saved under
`plugin/build/acceptance/run-*/`. These scenarios passed on an isolated Leaves server on
2026-11-27. [Acceptance runner documentation](tools/acceptance/README.md)

The distribution built from `89df10b` also passed player interaction checks. A Leaves test player received three livingwood from `/botania give livingwood 3`; the same command left the inventory empty without permission. A Minecraft 26.3 protocol client received subcommand and item ID suggestions and used the Forest Wand granted by the command to open and close portals on both axes. Each opening consumed 200,000 mana and filled nine gate cells. All nine returned to air on closing.

## Baubles

With an empty cursor, right-click the chestplate slot in your survival inventory to open the nine-slot menu. This also works with a chestplate equipped. Players can use `/baubles` or `/饰品` instead. The menu has two ring slots and one slot each for belt, necklace, head, face, body and charm. Click an accessory in your inventory to equip it in a matching empty slot. Click it again to take it back. If your inventory is full, it stays equipped. Existing accessories retain their positions when upgrading.

All three travel sashes use the belt slot. Forward boost is the speed added in the direction the player faces on each qualifying tick.

| Sash | Forward boost per tick | Jump velocity bonus | Extra safe fall distance |
|---|---|---|---|
| Sojourner’s Sash | 0.035 | +0.2 | 2 blocks |
| Globetrotter’s Sash | 0.085 | +0.3 | 4 blocks |
| Planestrider’s Sash | Starts at 0 and gains 0.00035 per tick, up to 0.25 | +0.2 | 2 blocks |

Moving forward on the ground or in flight accelerates the wearer and costs 1 mana every 10 ticks of sustained movement. Water and bubble columns disable acceleration. A powered sash adds 0.65 blocks of step height while the wearer is standing. Running out of mana disables acceleration, jump and step bonuses. The fall buffer lasts until the sash is removed.

The Planestrider’s Sash applies its current boost before increasing it for the next tick. Coasting preserves the accumulated boost. Coming to rest while powered clears it, and changing belts keeps it with the original item. The Tectonic Girdle grants ordinary and explosion knockback resistance without consuming mana.

**1.0.6.** The necklace slot accepts the Cirrus and Nimbus Amulets. After leaving the ground, release and press jump again for one extra jump with Cirrus or up to two with Nimbus. Each successful air jump adds 0.3 exhaustion, resets accumulated fall distance and costs zero mana. Landing restores the jumps. Swapping amulets in midair preserves the number already used.

After an air jump, landing with a travel sash and amulet equipped multiplies the sash’s fall buffer by 2 for Cirrus or 3 for Nimbus. Removing the amulet before landing restores the sash’s ordinary buffer.

**Botanical Brewery and Tainted Blood Pendant (1.0.6).** Insert an empty Managlass Vial, Alfglass Flask or pendant first, then the Lexica recipe ingredients. Use items on the brewery or drop them into its block space. An empty hand takes back the last input until a recipe locks. Aim a mana spreader at the brewery. Vials hold four drinks, flasks hold six, and the last drink returns the empty vessel.

Fifteen of the twenty brews can infuse a pendant. For Fleetfeet, add one nether wart, one sugar and one redstone dust. A vial costs 4,000 mana, a flask costs 8,000, and a pendant costs 40,000. Wearing it in the necklace slot spends 3 mana per tick to sustain Speed II. Removing it or running short of mana lets the existing effect expire.

The Snowflake Pendant costs no mana. It freezes exposed water sources within a 10-block radius at foot level and leaves a single snow layer on suitable ground where the temperature is below 0.9. The wearer can walk across powder snow. Sneaking lets the wearer sink and pauses ice and snow formation. After removal, frosted ice melts under normal vanilla lighting rules. Empty belt, ring and necklace slots show their respective silhouettes.

Both fire pendants extinguish the wearer each tick and require no mana. Fire and lava still deal contact damage through the Pyroclast Pendant. The Crimson Pendant also grants immunity to damage tagged as fire, including lava.

Either ring slot also accepts a Band of Mana (500,000 mana) or a Greater Band of Mana (2,000,000). Drop a band into a mana pool to transfer up to 1,000 mana per tick in the selected direction without bellows. When compatible equipment exhausts its own charge, it draws from the inventory (including the offhand), then from the first and second ring slots.

Craft a Band of Mana with a Mana Tablet and four Manasteel Ingots. Combine the band with a Terrasteel Ingot in any arrangement to upgrade it. Both recipes carry the stored mana into the result.

Each adjacent bellows facing the pool adds 1,000 mana per tick when charging dropped items. Discharging items into the pool uses the base rate. A Mana Void directly below the pool discards overflow. Existing diluted pools with more than 10,000 mana are clamped to the new capacity on load.

The Ring of the Mantle grants Haste II with at least 5 mana available and spends 5 at the swing animation’s charge point, including mining, attacking or swinging at air. The Ring of Chordata spends 3 mana per tick in water or bubble columns for Conduit Power I and Dolphin’s Grace I. Two water rings share one charge. Active effects linger for 60 ticks when mana runs out. Right-click a Stone of Temperance and carry it to suppress the speed boost.

The Ring of Dexterous Motion and Ring of Far Reach work at zero mana. Double-tap a movement key less than five ticks apart while grounded to dash at a horizontal speed of 1.25. Each dash adds 0.3 food exhaustion and starts a 20-equipped-tick cooldown. Each worn Ring of Far Reach adds 3.5 blocks to block interaction range until removed.

A worn Band of Aura supplies 5 mana every 50 ticks. The greater band supplies 5 every 10 ticks. Each equipped band independently charges the first tablet or mana band with space for the entire packet, checking inventory, offhand and then accessory slots. Unused pulses do not accumulate.

While you mine with a Botania digging tool, the Ring of Correction swaps it with a higher-priority effective tool from your inventory or offhand for the block you are looking at within 4.5 blocks. Ties keep the current tool. Each Great Fairy Ring adds 25 percentage points to the chance of summoning a retaliating pixie when hit by a living attacker. It stacks with a second ring, Elementium armour and a main-hand Elementium Sword, up to 100%. Both rings work without mana. Removing a ring removes its contribution immediately.

The same slots accept the Ring of Magnetization and its greater variant. Their attraction boxes extend 6 and 16 blocks in each direction from a point 0.75 blocks above the player’s feet. An eligible drop is in range when its hitbox overlaps that box. Both rings work with zero mana and consume none. Sneaking suspends attraction. Dropping an item puts the first equipped magnet ring on cooldown for 100 worn ticks. A second ring continues to work within its own range. Rings persist with the player and follow `keepInventory` on death.

The Solegnolia protects a sphere extending five blocks from its center. The Petite Solegnolia protects one block. A wearer inside this area stops attracting items, and items inside are protected from rings outside. Power the flower with redstone to suspend this protection.

Craft the basic ring with one magnetizing lens and four manasteel ingots. Combine it with one terrasteel ingot in a shapeless recipe to upgrade it.

## Commands

| Command | Description |
|---|---|
| `/botania selfcheck` | Print registration counts and a quick health check |
| `/botania give <item>` | Give a Botania item |
| `/botania inspect <x> <y> <z>` | Dump block entity state (mana, flower type, altar contents) |
| `/botania place <block> <x> <y> <z>` | Place a custom block |
| `/botania manaset <x> <y> <z> <amount>` | Set mana on a pool / spreader / altar |
| `/botania altaradd <x> <y> <z> <item>` | Insert one item into a runic altar |
| `/botania altarclear <x> <y> <z>` | Clear a runic altar |
| `/botania rotate <x> <y> <z>` | Rotate a mana spreader 90° |
| `/botania recipe <item>` | Show how an item is infused |
| `/botania reload` | Hot-reload `config.yml` (the duplicated-TNT penalty and relics toggle apply immediately; `debug.self-test` needs a restart) |

---

## Repository layout

```
pack/       CraftEngine resource pack (blocks, items, recipes, lang)
plugin/     Java plugin source (Gradle, JDK 25)
tools/      Python generators and the isolated server acceptance runner
docs/       Changelogs by date
```

A clean checkout contains the assets and translation snapshots required to rebuild the items, blocks,
categories, translations, and X-axis Alfheim gate model. Run these commands offline with Python 3.10
or later.

```bash
python3 tools/gen_content.py
python3 tools/gen_core_blocks.py
```

Add `--check` to either command to compare its generated files byte for byte without writing them.
Use `python3 tools/fetch_lang.py --update-content` when updating the upstream item and block names.

---

## Credits

- **Botania** by Vazkii and contributors — original mod, assets and balance values
- **CraftEngine** by XiaoMoMi — the plugin framework this port is built on

This project is a fan port and is not affiliated with either.
