# CE-Botania 1.0.8 · December 30, 2026

[Download](https://github.com/BaiLanYaQWQ/CE-Botania/releases/tag/v1.0.8) · [Installation](../README_EN.md#installation) · [中文](更新日志-2026-12-30.md) · [Previous release](CHANGELOG-2026-11-30-EN.md)

## Choose an edition

| Archive | Installation |
| --- | --- |
| `CE-Botania-1.0.8.zip` | Manual. Install the JAR and extract the separate CraftEngine pack. |
| `CE-Botania-1.0.8-AutoPack.zip` | AutoPack. The JAR installs the same pack on first start and backs up unmodified managed packs before upgrades. |

Install one JAR. AutoPack preserves existing manual installations and local edits. When upgrading from 1.0.7, stop the server, back it up, move the old `botania/` directory outside CE's `resources/` and keep the block state cache. Regenerate and redistribute the client resource pack after startup.

## Hourglass, avatar and flowers

- The Hovering Hourglass accepts stacks of sand, red sand and soul sand. Each item adds 1, 10 or 60 seconds respectively. Mana Powder counts bursts. Each flip emits a strength 15 redstone pulse for four ticks. Lock manual access with the Wand of the Forest, automate loading with hoppers or pause and resume a sand timer with bursts.
- The Animated Redstone Torch responds to adjacent hourglasses and mana bursts. Choose toggle, rotate or random mode. Pulse Mana Spreaders now fire on a rising edge and can trigger devices without a mana tank.
- The Livingwood Avatar supports the Rods of the Lands, the Plentiful Mantle, the Hells, the Unstable Reservoir, the Bifrost and the Skies. Redstone suspends casting. Removing a rod retains the balance. Ordinary spreaders stop sending at 6,400 mana. Bursts in flight can raise the stored total to 19,200.
- All 16 Tall Mystical Flowers occupy two blocks. Breaking either half in survival yields exactly one matching flower. Existing single-block flowers gain their upper half where space permits.
- Both downloads include an optional furniture pack for 36 functional floating flowers with rotation and bobbing. Install it separately under `botania_floating/`. It uses no additional CE block states.

## Content and compatibility

- The lightweight pack keeps 280 blocks, 353 states and all 16 potted mystical flowers. Retired decorations, decorative floating flowers and buried petals have been removed from the pack, recipes and Lexicon. Old decorations follow the [migration map](../plugin/src/main/resources/data/retired_blocks.json) and may look different.
- Added multiblock illustrations to the Lexicon. The Dice of Fate can now also award the Fruit of Grisaia, Eye of the Flügel and Key of the King's Law. Updated Ender Air bottling, Black Lotus and Blacker Lotus mana transfers, and Spectranthemum transport.
- Updated the Botanical Brewery and Mana Bellows models, glass face culling and Enchanted Soil sounds. The brewery, hourglass, avatar and animated torch retain interaction outlines and allow players to walk through them. Vanilla particles, glow and rod poses may differ from the mod.
