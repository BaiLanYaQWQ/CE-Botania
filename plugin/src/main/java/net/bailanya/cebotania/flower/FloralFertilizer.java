package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class FloralFertilizer implements Listener {
    // 1.20.x #minecraft:dirt. The tag of the same name was narrowed in 26.x.
    private static final Set<Material> FLOWER_SOIL = EnumSet.of(Material.DIRT, Material.GRASS_BLOCK,
            Material.PODZOL, Material.COARSE_DIRT, Material.MYCELIUM, Material.ROOTED_DIRT,
            Material.MOSS_BLOCK, Material.MUD, Material.MUDDY_MANGROVE_ROOTS);
    private static final DyeColor[] COLORS = DyeColor.values();

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useItemInHand() == Event.Result.DENY
                || !BotaniaItems.isAny(event.getItem(), "botania:fertilizer")) return;
        var player = event.getPlayer();
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.CREATIVE) return;
        var origin = event.getClickedBlock();
        if (origin.getType().isInteractable() && !player.isSneaking()) return;
        event.setCancelled(true);
        grow(origin);
        if (player.getGameMode() != GameMode.CREATIVE) event.getItem().subtract();
        player.swingHand(event.getHand());
        origin.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, origin.getLocation().add(0.5, 1, 0.5),
                15, 1.6, 0.1, 1.6, 0);
    }

    private static void grow(Block origin) {
        var world = origin.getWorld();
        boolean allowFlowers = !world.isUltraWarm();
        var candidates = new ArrayList<Block>();
        for (int y = Math.max(world.getMinHeight() + 1, origin.getY() - 2);
                y <= Math.min(world.getMaxHeight() - 1, origin.getY() + 2); y++) {
            for (int x = origin.getX() - 3; x <= origin.getX() + 3; x++) {
                for (int z = origin.getZ() - 3; z <= origin.getZ() + 3; z++) {
                    var block = world.getBlockAt(x, y, z);
                    if (!block.isEmpty()) continue;
                    var below = block.getRelative(BlockFace.DOWN);
                    if ((allowFlowers && FLOWER_SOIL.contains(below.getType())
                            || Tag.OVERRIDES_MUSHROOM_LIGHT_REQUIREMENT.isTagged(below.getType()))
                            && !CraftEngineBlocks.isCustomBlock(below)) candidates.add(block);
                }
            }
        }
        var random = ThreadLocalRandom.current();
        for (int remaining = random.nextInt(5, 8); remaining > 0 && !candidates.isEmpty(); remaining--) {
            var target = candidates.remove(random.nextInt(candidates.size()));
            var soil = target.getRelative(BlockFace.DOWN).getType();
            boolean mushroom = Tag.OVERRIDES_MUSHROOM_LIGHT_REQUIREMENT.isTagged(soil)
                    && (!allowFlowers || !FLOWER_SOIL.contains(soil) || random.nextInt(3) == 0);
            if (!mushroom) remaining--;
            String color = COLORS[random.nextInt(COLORS.length)].name().toLowerCase(Locale.ROOT);
            CraftEngineBlocks.place(target.getLocation(), Key.of("botania", color + (mushroom ? "_mushroom" : "_mystical_flower")), true);
        }
    }
}
