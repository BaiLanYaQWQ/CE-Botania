package net.bailanya.cebotania.listener;

import io.papermc.paper.event.block.BlockPreDispenseEvent;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Fluid;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.util.BoundingBox;

public final class EnderAirBottling implements Listener {
    private static final String AIR = "botania:ender_air_bottle";

    private static boolean clearOfBreath(World world, BoundingBox area) {
        return world.getNearbyEntities(area, e -> e instanceof AreaEffectCloud cloud
                && cloud.getParticle() == Particle.DRAGON_BREATH).isEmpty();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        var player = event.getPlayer();
        var hand = event.getHand();
        var world = player.getWorld();
        if (!event.getAction().isRightClick() || hand == null || event.useItemInHand() == Event.Result.DENY
                || player.getGameMode() == GameMode.SPECTATOR || world.getEnvironment() != World.Environment.THE_END
                || !BotaniaItems.isAny(event.getItem(), "minecraft:glass_bottle")) return;
        var clicked = event.getClickedBlock();
        if (clicked != null && (event.useInteractedBlock() == Event.Result.DENY
                || (!player.isSneaking() && clicked.getType().isInteractable()))) return;
        var inventory = player.getInventory();
        var stack = inventory.getItem(hand);
        if (!stack.isSimilar(event.getItem()) || !clearOfBreath(world, player.getBoundingBox().expand(3.5))) return;
        var hit = player.rayTraceBlocks(player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE).getValue(), FluidCollisionMode.ALWAYS);
        if (hit != null && hit.getHitBlock() != null
                && world.getFluidData(hit.getHitBlock().getLocation()).getFluidType() != Fluid.EMPTY) return;
        var filled = BotaniaItems.create(AIR);
        if (filled == null) return;
        event.setCancelled(true);
        if (stack.getAmount() == 1) inventory.setItem(hand, filled);
        else {
            inventory.setItem(hand, stack.asQuantity(stack.getAmount() - 1));
            inventory.addItem(filled).values().forEach(extra -> world.dropItem(player.getLocation(), extra));
        }
        world.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, .5f, 1f);
        world.sendGameEvent(player, GameEvent.FLUID_PICKUP, player.getLocation().toVector());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockPreDispenseEvent event) {
        var block = event.getBlock();
        if (block.getWorld().getEnvironment() != World.Environment.THE_END
                || !BotaniaItems.isAny(event.getItemStack(), "minecraft:glass_bottle")
                || !(block.getState() instanceof Dispenser dispenser)
                || !(block.getBlockData() instanceof Directional direction)) return;
        var target = block.getRelative(direction.getFacing());
        if (!target.isEmpty() || !target.getRelative(0, 1, 0).isEmpty()
                || !clearOfBreath(block.getWorld(), BoundingBox.of(target).expand(2))) return;
        var inventory = dispenser.getInventory();
        var stack = inventory.getItem(event.getSlot());
        var filled = BotaniaItems.create(AIR);
        if (stack == null || !stack.isSimilar(event.getItemStack()) || filled == null) return;
        event.setCancelled(true);
        if (stack.getAmount() == 1) inventory.setItem(event.getSlot(), filled);
        else {
            inventory.setItem(event.getSlot(), stack.asQuantity(stack.getAmount() - 1));
            inventory.addItem(filled).values().forEach(extra ->
                    block.getWorld().dropItem(target.getLocation().add(.5, .5, .5), extra));
        }
    }
}
