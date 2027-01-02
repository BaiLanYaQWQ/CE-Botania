# CE-Botania 1.0.9-r2 · January 2, 2027

### Upgrade

Pause automated TNT ignition before shutting down. Back up worlds, plugins and CraftEngine. Update the plugin and core pack together, retain CE state mappings and allow 403 block states. Run `ce workflow default` and distribute the new client pack. Check spreader bindings and confirm that Entropinnyums can empty their buffers before resuming ignition.

### Flowers and mana

- Generating flowers try to bind to the nearest spreader within six blocks and transfer mana each tick up to its remaining capacity. Sneak-right-click a flower and then a spreader with the Wand of the Forest to rebind. Flower descriptions, Spectrolus colors and Manastar trends remain available.
- Updated all 13 generating flowers, including fuel, fluid cooldowns, food streaks, leaves, wool, cake, XP and disenchanting. Dandelifeon supports custom saved radii. Narslimmus has an optional Garden of Glass yield setting.
- Entropinnyums require an empty buffer and dry TNT at the end of its fuse. The duplicated TNT penalty defaults to enabled. Set `flowers.entropinnyum.penalize_duplicated_tnt` to `false` to disable it. Use `/botania reload` to reload settings.
- Added mana enchanting, mana pumps, mana prisms, spark upgrades and spark changers. Legacy spreaders and cobblestone apothecaries migrate from furniture to blocks.

### Fixes and artwork

- Corrected survival mining, tool behavior and drops. Clear floating ingredients when a Runic Altar finishes crafting or is removed.
- Refresh displays for all 16 mystical flower colors in loaded chunks after `/ce reload all`, restoring missing or incorrect models without rewriting blocks.
- Added a framed Elven Lexica Botania icon and a pixel-art Alfheim portal for the CE community listing.
