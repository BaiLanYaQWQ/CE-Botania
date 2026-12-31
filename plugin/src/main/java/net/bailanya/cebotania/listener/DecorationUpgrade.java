package net.bailanya.cebotania.listener;

import com.google.gson.JsonParser;
import net.bailanya.cebotania.block.ApothecaryController;
import net.bailanya.cebotania.block.LegacyFurniture;
import net.bailanya.cebotania.block.SpreaderController;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.InactiveBlockDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Replace only retired Botania IDs. Legacy CE palettes retain their original block properties. */
public final class DecorationUpgrade implements Listener {
    private final JavaPlugin plugin;
    private final Map<Key, Key> replacements = new HashMap<>();

    public DecorationUpgrade(JavaPlugin plugin) {
        this.plugin = plugin;
        try (var reader = new InputStreamReader(plugin.getResource("data/retired_blocks.json"), StandardCharsets.UTF_8)) {
            for (var group : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                var target = Key.of(group.getKey());
                for (var name : group.getValue().getAsJsonArray()) {
                    replacements.put(Key.of("botania", name.getAsString()), target);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onServerLoad(ServerLoadEvent event) {
        // Spawn and forced chunks may have loaded before this plugin was enabled.
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (var world : Bukkit.getWorlds()) {
                for (var chunk : world.getLoadedChunks()) upgrade(world, chunk.getX(), chunk.getZ());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoad(ChunkLoadEvent event) {
        if (event.isNewChunk()) return;
        World world = event.getWorld();
        int x = event.getChunk().getX();
        int z = event.getChunk().getZ();
        // Wait until CE has restored the chunk, without loading any neighbour.
        Bukkit.getScheduler().runTask(plugin, () -> upgrade(world, x, z));
    }

    private boolean retired(ImmutableBlockState state) {
        return state.owner().value() instanceof InactiveBlockDefinition && replacements.containsKey(state.owner().value().id());
    }

    private boolean needsCheck(ImmutableBlockState state) {
        if (state == null || state.isEmpty()) return false;
        if (retired(state)) return true;
        var key = state.owner().value().id();
        if (!key.namespace().equals("botania")) return false;
        if (SpreaderController.isSpreader(key) || ApothecaryController.isLegacy(key)) return true;
        return switch (key.value()) {
            case "drum_wild", "drum_canopy", "drum_gathering", "forest_eye", "ender_eye_block", "spawner_claw",
                    "cell_block", "hourglass", "avatar", "animated_torch", "mana_detector", "mana_distributor", "mana_void",
                    "turntable", "open_crate", "crafty_crate" -> true;
            default -> GroundPlantSupport.tallBase(state);
        };
    }

    private void upgrade(World world, int x, int z) {
        if (!world.isChunkLoaded(x, z)) return;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var chunk = storage == null ? null : storage.getChunkAtIfLoaded(x, z);
        if (chunk == null || chunk.isEmpty()) return;
        for (var section : chunk.sections()) {
            if (section == null || section.isEmpty() || !section.statesContainer().hasAny(this::needsCheck)) continue;
            for (int index = 0; index < 4096; index++) {
                var state = section.getBlockState(index);
                if (!needsCheck(state)) continue;
                var pos = new BlockPos(x * 16 + (index & 15), section.sectionY() * 16 + (index >> 8),
                        z * 16 + ((index >> 4) & 15));
                var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
                var key = state.owner().value().id();
                if (SpreaderController.isSpreader(key) || ApothecaryController.isLegacy(key)) {
                    if (!LegacyFurniture.migrate(block, state, storage.getBlockEntityAtIfLoaded(pos))) {
                        plugin.getLogger().warning("Could not migrate " + key + " at " + block.getLocation());
                    }
                    continue;
                }
                if (!retired(state)) {
                    if (GroundPlantSupport.tallBase(state)) {
                        // Single-height saves may have a player's block immediately above the flower.
                        if (pos.y() + 1 >= world.getMaxHeight() || !block.getRelative(0, 1, 0).isEmpty()) continue;
                        var upper = state.owner().value().variantProvider().states().stream()
                                .filter(other -> !GroundPlantSupport.tallBase(other)).findFirst().orElse(null);
                        if (upper != null) CraftEngineBlocks.place(block.getLocation().add(0, 1, 0), upper, false);
                    } else if (storage.getBlockEntityAtIfLoaded(pos, false) == null) {
                        // These were decorative blocks without a saved controller in older palettes.
                        storage.getBlockEntityAtIfLoaded(pos, true);
                        chunk.setUnsaved(true);
                    }
                    continue;
                }
                var target = replacements.get(state.owner().value().id());
                if (target.namespace().equals("botania")) {
                    if (!CraftEngineBlocks.place(block.getLocation(), target, false)) {
                        plugin.getLogger().warning("Could not migrate " + state.owner().value().id() + " to "
                                + target + " at " + block.getLocation());
                        continue;
                    }
                } else {
                    var vanilla = CraftEngine.instance().blockManager().createVanillaBlockState(target.asString());
                    var properties = state.getNbtToSave().getCompound("properties");
                    if (properties != null) vanilla = vanilla.withProperties(properties);
                    block.setBlockData(Bukkit.createBlockData(vanilla.getAsString()), false);
                    chunk.setBlockState(pos, EmptyBlockDefinition.STATE);
                }
                chunk.setUnsaved(true);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        upgrade(event.getPlayer().getInventory());
        upgrade(event.getPlayer().getEnderChest());
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        upgrade(event.getInventory());
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        var item = event.getItem();
        var updated = replacement(item.getItemStack());
        if (updated != null) item.setItemStack(updated);
    }

    private void upgrade(Inventory inventory) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var updated = replacement(inventory.getItem(slot));
            if (updated != null) inventory.setItem(slot, updated);
        }
    }

    private ItemStack replacement(ItemStack old) {
        // Both legacy registries used paper for every retired item.
        if (old == null || old.getType() != Material.PAPER) return null;
        var id = CraftEngineItems.getCustomItemId(old);
        if (id == null || !id.namespace().equals("botania")) return null;
        var target = replacements.get(id);
        if (id.value().endsWith("_buried_petals")) {
            target = Key.of("botania", id.value().replace("_buried_petals", "_petal"));
        } else if (id.value().endsWith("_floating_flower")) {
            target = Key.of("botania", id.value().replace("_floating_flower", "_shiny_flower"));
        }
        if (target == null) return null;
        var updated = BotaniaItems.create(target.asString(), old.getAmount());
        if (updated == null) return null;
        updated.copyDataFrom(old, type -> type == DataComponentTypes.CUSTOM_NAME || type == DataComponentTypes.LORE
                || type == DataComponentTypes.ENCHANTMENTS || type == DataComponentTypes.REPAIR_COST);
        updated.editMeta(meta -> old.getItemMeta().getPersistentDataContainer().copyTo(meta.getPersistentDataContainer(), false));
        return updated;
    }
}
