package net.bailanya.cebotania.listener;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.entity.Shearable;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.BoundingBox;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class ElementiumTools implements Listener {
    public static final String AXE = "botania:elementium_axe";
    public static final String SHOVEL = "botania:elementium_shovel";
    public static final String SHEARS = "botania:elementium_shears";
    private final Set<UUID> digging = new HashSet<>();

    public static int wearCost(String id) {
        return switch (id) {
            case AXE, SHOVEL -> 60;
            case SHEARS -> 30;
            default -> 0;
        };
    }

    public static boolean refresh(ItemStack stack) {
        var type = stack.getType();
        if (type != Material.SHEARS && type != Material.IRON_AXE && type != Material.IRON_SHOVEL) return false;
        String id = BotaniaItems.idOf(stack);
        if (wearCost(id) == 0) return false;
        if (SHEARS.equals(id)) {
            boolean oldMax = stack.getDataOrDefault(DataComponentTypes.MAX_DAMAGE, 0) == 720;
            if (!oldMax && stack.hasData(DataComponentTypes.CONSUMABLE)) return false;
            if (oldMax) {
                int damage = stack.getDataOrDefault(DataComponentTypes.DAMAGE, 0);
                if (damage >= 238) stack.setData(DataComponentTypes.DAMAGE, 237);
                stack.setData(DataComponentTypes.MAX_DAMAGE, 238);
            }
            if (!stack.hasData(DataComponentTypes.CONSUMABLE))
                stack.copyDataFrom(BotaniaItems.create(id), t -> t == DataComponentTypes.CONSUMABLE);
        } else {
            var tool = stack.getData(DataComponentTypes.TOOL);
            boolean oldTool = tool != null && tool.defaultMiningSpeed() == 6.2f;
            boolean oldWeapon = AXE.equals(id) && !stack.isDataOverridden(DataComponentTypes.WEAPON);
            if (!oldTool && !oldWeapon) return false;
            stack.copyDataFrom(BotaniaItems.create(id), t -> oldTool && t == DataComponentTypes.TOOL
                    || oldWeapon && t == DataComponentTypes.WEAPON);
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        var victim = event.getEntity();
        var killer = victim.getKiller();
        if (killer == null || !BotaniaItems.isAny(killer.getInventory().getItemInMainHand(), AXE)
                || !Boolean.TRUE.equals(victim.getWorld().getGameRuleValue(GameRule.DO_MOB_LOOT))) return;
        var type = victim.getType();
        Material head = switch (type) {
            case WITHER_SKELETON -> Material.WITHER_SKELETON_SKULL;
            case ZOMBIE, DROWNED, HUSK, ZOMBIE_VILLAGER -> Material.ZOMBIE_HEAD;
            case PIGLIN, PIGLIN_BRUTE -> Material.PIGLIN_HEAD;
            case CREEPER -> Material.CREEPER_HEAD;
            case PLAYER -> Material.PLAYER_HEAD;
            default -> Tag.ENTITY_TYPES_SKELETONS.isTagged(type) ? Material.SKELETON_SKULL : null;
        };
        if (head == null) return;
        var attacker = event.getDamageSource().getCausingEntity();
        int looting = attacker instanceof LivingEntity living && living.getEquipment() != null
                ? living.getEquipment().getItemInMainHand().getEnchantmentLevel(Enchantment.LOOTING) : 0;
        double chance = switch (head) {
            case WITHER_SKELETON_SKULL, SKELETON_SKULL -> .1154 + .0385 * looting;
            case PLAYER_HEAD -> .0909 + .0909 * looting;
            default -> .0769 + .0769 * looting;
        };
        if (ThreadLocalRandom.current().nextDouble() >= chance) return;
        var drop = ItemStack.of(head);
        if (victim instanceof Player player) drop.editMeta(SkullMeta.class, m -> m.setPlayerProfile(player.getPlayerProfile()));
        event.getDrops().add(drop);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDig(BlockBreakEvent event) {
        var center = event.getBlock();
        var type = center.getType();
        var player = event.getPlayer();
        // Brushable blocks implement Fallable but do not extend Botania's target class FallingBlock.
        if (!type.hasGravity() || type == Material.SUSPICIOUS_SAND || type == Material.SUSPICIOUS_GRAVEL
                || !Tag.MINEABLE_SHOVEL.isTagged(type)
                || !BotaniaItems.isAny(player.getInventory().getItemInMainHand(), SHOVEL)
                || !digging.add(player.getUniqueId())) return;
        try {
            var world = center.getWorld();
            int min = Math.max(world.getMinHeight(), center.getY() - 12);
            int max = Math.min(world.getMaxHeight() - 1, center.getY() + 12);
            for (int z = center.getZ(); z <= center.getZ() + 1; z++) {
                for (int y = min; y <= max; y++) {
                    for (int x = center.getX(); x <= center.getX() + 1; x++) {
                        if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                        var block = world.getBlockAt(x, y, z);
                        if (block.equals(center) || block.getType() != type) continue;
                        if (!BotaniaItems.isAny(player.getInventory().getItemInMainHand(), SHOVEL)) return;
                        player.breakBlock(block);
                    }
                }
            }
        } finally {
            digging.remove(player.getUniqueId());
        }
    }

    public static void tickShears(Player player) {
        if (!player.hasActiveItem() || !BotaniaItems.isAny(player.getActiveItem(), SHEARS)) return;
        int elapsed = player.getActiveItemUsedTime();
        if (elapsed <= 0 || elapsed % 5 != 0) return;
        var pos = player.getLocation();
        var bounds = BoundingBox.of(pos, 12, 12, 12);
        var hand = player.getActiveItemHand();
        var stack = player.getInventory().getItem(hand);
        if (!BotaniaItems.isAny(stack, SHEARS)) return;
        for (var entity : player.getWorld().getNearbyEntities(bounds)) {
            if (entity instanceof Shearable shearable && shearable.readyToBeSheared()) {
                if (NativeShearing.shear(player, entity, stack, hand) && player.getGameMode() != GameMode.CREATIVE)
                    player.damageItemStack(hand, 1);
                break;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (BotaniaItems.isAny(event.getItem(), SHEARS)) event.setCancelled(true);
    }
}
