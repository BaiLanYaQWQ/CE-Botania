# CE-Botania 1.0.9 · December 31, 2026

[Downloads](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.9) · [Installation](../README_EN.md#installation) · [中文](更新日志-2026-12-31.md) · [Previous release](CHANGELOG-2026-12-30-EN.md)

## Drums and animal automation

- Fire a mana burst into a drum with a Redstone Mana Spreader. Aim previews leave the drum idle. An unpowered Bergamute protects plants and animals within four blocks of the flower.
- The Drum of the Wild harvests up to 32 random plants within 12 blocks horizontally and 3 vertically. The Drum of the Canopy clears up to 48 leaves or vines within 9 blocks horizontally and 7 vertically.
- The Drum of the Gathering affects animals within 10 blocks and shears up to five at once. Drop buckets at the feet of adult cows, goats or mooshrooms for milk. Bowls collect mushroom stew. A brown mooshroom fed a flower produces one suspicious stew first. The drum also alters egg and armadillo scute timers.
- The Eye of the Ancients counts animals within six blocks. A comparator reads 0–15. Sneak-right-click with a Wand of the Forest or let a dispenser use one to cycle through all animals, adults and babies.
- The Ender Overseer outputs signal strength 15 while a player looks at it within 64 blocks. Glass allows sight through it. A solid wall, a carved pumpkin helmet or spectator mode prevents activation.
- Place a Life Imbuer directly above a vanilla spawner. It spends six mana per working tick while no nearby player activates the cage. Nearby players activate it for free. An empty buffer or missing spawner stops consumption. The device stops requesting mana at 160 and accepts incoming bursts up to 480. The chunk must be ticking entities. Normal spawn conditions and population limits still apply.
- The Life Imbuer uses the 26.3 server spawner implementation. Long-distance despawn protection approximates vanilla defaults and can differ on servers with custom despawn ranges.

## Mana, flowers and furniture

- Mana Detectors emit four-tick signals when a real burst passes through. Mana Distributors split bursts among adjacent non-full pools on the same level. Manastars indicate changes in total mana.
- Open Crates drop items straight down. Crafty Crates support hoppers, patterns, placeholders and wand ejection. Spreader Turntables have adjustable speed, direction and a redstone pause.
- All four spreaders and the cobblestone Petal Apothecary now use CE furniture. Place spreaders vertically while standing, sneak for precise angles or aim with the wand. Redstone spreaders attempt one shot per rising edge. Bursts have short fading trails and generating flowers show activity.
- Narslimmus consumes naturally spawned slimes. Shulk Me Not uses shulkers and levitating targets. A powered Dandelifeon runs a cellular automaton. Cellular Blocks retain generation and ownership across saves.
- Temporary CE furniture provides player collision for all four pools, the Runic Altar, Hovering Hourglass, Livingwood Avatar, Animated Torch, Botanical Brewery and five new waterloggable devices. Composite hitboxes approximate player movement. Dropped items use the server geometry.

## Upgrade and testing

1. Stop the server. Back up worlds, plugins and CraftEngine. Keep the block-state cache. The core pack retains 280 block IDs. Five waterlogged variants bring the total to **358 states**.
2. Install one edition. Extract `CE-Botania-pack.zip` for the manual edition or let the AutoPack JAR install the same core pack. Both include an optional pack of 36 functional floating flowers.
3. Update the plugin and core pack together. Run `ce workflow default` after startup and distribute the new client pack. Legacy spreaders, apothecaries and devices migrate when their chunks load. Restore the full backup to roll back.

[Acceptance checks](../tools/acceptance/README.md) cover two cold starts of an upgraded save, collision, live bursts, comparators, line of sight and spawner output. The [CraftEngine community listing](../craftengine-extension.json) now includes Chinese and English descriptions and the Lexica Botania icon.
