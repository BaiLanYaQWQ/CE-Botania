package net.bailanya.cebotania.flower;

import io.papermc.paper.event.block.BlockPreDispenseEvent;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Snow;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Random;

public final class PastureSeeds implements Listener {
    private static final Key ENCHANTED_SOIL = Key.of("botania:enchanted_soil");
    private static final int RANGE = 3;
    private static final int INTERVAL = 20;
    private static final int PULSES = 4;

    private final Plugin plugin;

    public PastureSeeds(Plugin plugin) {
        this.plugin = plugin;
    }

    public static boolean isAboveEnchantedSoil(Block block) {
        if (block.getY() <= block.getWorld().getMinHeight()) return false;
        var soil = CraftEngineBlocks.getCustomBlockState(block.getRelative(BlockFace.DOWN));
        return !blank(soil) && soil.owner().value().id().equals(ENCHANTED_SOIL);
    }

    private record Seed(Material vanilla, Key custom, int color) {
        Seed(Material vanilla, int color) { this(vanilla, null, color); }
        Seed(String grass, int color) { this(null, Key.of("botania", grass), color); }

        boolean matches(Block block) {
            if (custom == null && block.getType() != vanilla) return false;
            var state = CraftEngineBlocks.getCustomBlockState(block);
            return custom == null ? blank(state)
                    : !blank(state) && state.owner().value().id().equals(custom);
        }

        boolean apply(Block block) {
            if (custom != null) return CraftEngineBlocks.place(block.getLocation(), custom, true);
            block.setType(vanilla);
            return block.getType() == vanilla;
        }
    }

    private static final Seed GRASS = new Seed(Material.GRASS_BLOCK, 0x006600);
    private static final Seed PODZOL = new Seed(Material.PODZOL, 0x805E00);
    private static final Seed MYCELIUM = new Seed(Material.MYCELIUM, 0x5E0054);
    private static final Seed DRY = new Seed("dry_grass", 0x66800D);
    private static final Seed GOLDEN = new Seed("golden_grass", 0xBFB300);
    private static final Seed VIVID = new Seed("vivid_grass", 0x00801A);
    private static final Seed SCORCHED = new Seed("scorched_grass", 0xBF0000);
    private static final Seed INFUSED = new Seed("infused_grass", 0x008C8C);
    private static final Seed MUTATED = new Seed("mutated_grass", 0x661A66);
    private static final Seed OVERGROWTH = new Seed(null, ENCHANTED_SOIL, 0x006600);

    private static Seed seed(String id) {
        return switch (id) {
            case "botania:grass_seeds" -> GRASS;
            case "botania:podzol_seeds" -> PODZOL;
            case "botania:mycelium_seeds" -> MYCELIUM;
            case "botania:dry_seeds" -> DRY;
            case "botania:golden_seeds" -> GOLDEN;
            case "botania:vivid_seeds" -> VIVID;
            case "botania:scorched_seeds" -> SCORCHED;
            case "botania:infused_seeds" -> INFUSED;
            case "botania:mutated_seeds" -> MUTATED;
            case "botania:overgrowth_seed" -> OVERGROWTH;
            default -> null;
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onUse(PlayerInteractEvent event) {
        var player = event.getPlayer();
        var hand = event.getHand();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || hand == null
                || event.useItemInHand() == Event.Result.DENY || event.useInteractedBlock() == Event.Result.DENY
                || (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.CREATIVE)) return;
        var seed = seed(BotaniaItems.idOf(event.getItem()));
        if (seed == null) return;
        var item = player.getInventory().getItem(hand);
        if (!item.isSimilar(event.getItem())) return;
        var block = event.getClickedBlock();
        if (block == null || !plant(block, seed)) return;
        event.setCancelled(true);
        if (player.getGameMode() != GameMode.CREATIVE) {
            item.subtract();
            player.getInventory().setItem(hand, item);
        }
        player.swingHand(hand);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockPreDispenseEvent event) {
        var seed = seed(BotaniaItems.idOf(event.getItemStack()));
        if (seed == null || seed == OVERGROWTH) return;
        var block = event.getBlock();
        if (!(block.getState() instanceof Dispenser dispenser) || !(block.getBlockData() instanceof Directional facing)) return;
        var target = block.getRelative(facing.getFacing());
        var inventory = dispenser.getInventory();
        var item = inventory.getItem(event.getSlot());
        if (item == null || !item.isSimilar(event.getItemStack()) || !plant(target, seed)) return;

        event.setCancelled(true);
        item.subtract();
        inventory.setItem(event.getSlot(), item);
    }

    private boolean plant(Block block, Seed seed) {
        if (!replaceable(block) || seed.matches(block)
                || (seed == OVERGROWTH && block.getType() != Material.GRASS_BLOCK)) return false;
        var oldData = block.getBlockData();
        if (!seed.apply(block)) return false;

        var at = block.getLocation().add(0.5, 1.1, 0.5);
        if (seed == OVERGROWTH) {
            block.getWorld().spawnParticle(Particle.BLOCK, at, 20, 0.4, 0.15, 0.4, 0.02, oldData);
        } else {
            block.getWorld().spawnParticle(Particle.DUST, at, 20, 0.65, 0.2, 0.65, 0,
                    new Particle.DustOptions(Color.fromRGB(seed.color()), 0.8f));
            scheduleSpread(block, seed);
        }
        return true;
    }

    private void scheduleSpread(Block origin, Seed seed) {
        var random = new Random((origin.getY() + origin.getZ() * 31) * 31 + origin.getX());
        int[] pulses = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (!origin.getWorld().isChunkLoaded(origin.getX() >> 4, origin.getZ() >> 4)) {
                task.cancel();
                return;
            }
            spread(origin, seed, random);
            if (++pulses[0] == PULSES) task.cancel();
        }, INTERVAL, INTERVAL);
    }

    private static void spread(Block origin, Seed seed, Random random) {
        // Snapshot the source blocks before converting any new candidates in this pulse.
        var sources = new ArrayList<Block>();
        for (int x = -RANGE; x <= RANGE; x++) {
            for (int y = -RANGE; y <= RANGE; y++) {
                for (int z = -RANGE; z <= RANGE; z++) {
                    var block = loadedRelative(origin, x, y, z);
                    if (block != null && seed.matches(block) && canGrow(block)
                            && (block.getY() + 1 >= block.getWorld().getMaxHeight()
                            || !isWater(block.getRelative(BlockFace.UP)))) sources.add(block);
                }
            }
        }
        for (var source : sources) {
            var candidates = new ArrayList<Block>();
            for (int x = -1; x <= 1; x++) {
                for (int y = -2; y <= 2; y++) {
                    for (int z = -1; z <= 1; z++) {
                        var target = loadedRelative(source, x, y, z);
                        if (target != null && replaceable(target) && !seed.matches(target) && canGrow(target)) {
                            candidates.add(target);
                        }
                    }
                }
            }
            if (candidates.isEmpty()) continue;
            var target = candidates.get(random.nextInt(candidates.size()));
            var replacement = target.getState();
            if (seed.custom() == null) {
                replacement.setType(seed.vanilla());
            } else {
                var definition = CraftEngineBlocks.byId(seed.custom());
                if (definition == null) continue;
                replacement.setBlockData(CraftEngineBlocks.getBukkitBlockData(definition.defaultState()));
            }
            if (new BlockSpreadEvent(target, source, replacement).callEvent() && replaceable(target)) seed.apply(target);
        }
    }

    private static Block loadedRelative(Block origin, int dx, int dy, int dz) {
        var world = origin.getWorld();
        int x = origin.getX() + dx;
        int y = origin.getY() + dy;
        int z = origin.getZ() + dz;
        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
        return world.getBlockAt(x, y, z);
    }

    private static boolean canGrow(Block soil) {
        if (soil.getY() + 1 >= soil.getWorld().getMaxHeight()) return true;
        var above = soil.getRelative(BlockFace.UP);
        var data = above.getBlockData();
        if (data instanceof Snow snow && snow.getLayers() == 1) return true;
        if (data instanceof Waterlogged waterlogged && waterlogged.isWaterlogged()) return false;
        if (above.isLiquid() && data instanceof org.bukkit.block.data.Levelled liquid && liquid.getLevel() == 0) return false;
        return !above.getType().isOccluding();
    }

    private static boolean isWater(Block block) {
        return block.getType() == Material.WATER || block.getBlockData() instanceof Waterlogged data && data.isWaterlogged();
    }

    private static boolean replaceable(Block block) {
        return switch (block.getType()) {
            case DIRT, GRASS_BLOCK, MYCELIUM -> blank(CraftEngineBlocks.getCustomBlockState(block));
            default -> false;
        };
    }

    private static boolean blank(ImmutableBlockState state) {
        return state == null || state.isEmpty();
    }
}
