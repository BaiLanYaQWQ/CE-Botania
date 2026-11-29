package net.bailanya.cebotania.listener;

import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import net.bailanya.cebotania.armor.BotaniaArmor;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Statistic;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.concurrent.ThreadLocalRandom;

public final class CrystalBow implements Listener {
    private final BaubleEquipment equipment;
    private static final String ID = "botania:crystal_bow";

    public CrystalBow(BaubleEquipment equipment) { this.equipment = equipment; }

    static int manaCost(ItemStack bow) { return bow.containsEnchantment(Enchantment.INFINITY) ? 100 : 200; }

    private boolean powered(Player player, ItemStack bow) {
        return player.getGameMode() == GameMode.CREATIVE
                || BaubleMana.request(player, equipment, BotaniaArmor.toolCost(player, manaCost(bow)), false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDraw(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || event.useItemInHand() == Event.Result.DENY
                || !BotaniaItems.isAny(event.getItem(), ID)) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || !powered(player, event.getItem())) {
            event.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (event.getClickedBlock() != null && !player.isSneaking() && event.useInteractedBlock() != Event.Result.DENY
                && event.getClickedBlock().getType().isInteractable()) return;
        if (!player.hasActiveItem() && !player.hasCooldown(event.getItem())) player.startUsingItem(event.getHand());
        // Skip the vanilla ammunition check. Paper also sends the active hand metadata
        // back to the wearer here, including when their client predicted an empty bow.
        event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler
    public void onRelease(PlayerStopUsingItemEvent event) throws ReflectiveOperationException {
        ItemStack bow = event.getItem();
        if (!BotaniaItems.isAny(bow, ID)) return;
        Player player = event.getPlayer();
        EquipmentSlot hand = player.getActiveItemHand();
        // The native BowItem would release a second shot after the Paper event.
        player.clearActiveItem();
        float draw = Math.min(1f, event.getTicksHeldFor() / 10f);
        float power = (draw * draw + 2f * draw) / 3f;
        if (power < .1f || player.getGameMode() == GameMode.SPECTATOR) return;

        Object shooter = Native.HANDLE.invoke(player);
        Object nativeBow = ItemStackUtils.unwrap(bow);
        var ammo = ItemStackUtils.asCraftMirror(Native.AMMO.invoke(shooter, nativeBow));
        if (ammo == null || ammo.isEmpty()) {
            if (!powered(player, bow)) return;
            ammo = new ItemStack(Material.ARROW);
        }
        boolean consume = player.getGameMode() != GameMode.CREATIVE && ammo.getType() != Material.ARROW;
        Object level = Native.LEVEL.invoke(shooter);
        Object arrowItem = ItemStackUtils.unwrap(ammo.asOne());
        Object projectile = Native.CREATE.invoke(Native.BOW, level, shooter, nativeBow, arrowItem, power == 1f);
        Native.AIM.invoke(projectile, shooter, player.getPitch(), player.getYaw(), 0f, power * 3f, 1f);
        var arrow = (AbstractArrow) Native.BUKKIT.invoke(projectile);
        if (!consume) arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
        var shot = new EntityShootBowEvent(player, bow, ammo.asOne(), arrow, hand, power, consume);
        if (!shot.callEvent()) {
            arrow.remove();
            return;
        }
        if (shot.getProjectile() == arrow) {
            Native.SPAWN.invoke(null, projectile, level, arrowItem);
            if (!arrow.isValid()) return;
        }
        if (consume && shot.shouldConsumeItem()) ammo.subtract();
        player.damageItemStack(hand, 1);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, SoundCategory.PLAYERS,
                1f, 1f / (ThreadLocalRandom.current().nextFloat() * .4f + 1.2f) + power * .5f);
        player.incrementStatistic(Statistic.USE_ITEM, Material.BOW);
    }

    // Paper does not expose vanilla ammunition selection, tipped-arrow creation or the
    // projectile-spawn enchantment hook separately from a bow's built-in 20-tick release.
    private static final class Native {
        static final Method HANDLE, LEVEL, AMMO, CREATE, AIM, BUKKIT, SPAWN;
        static final Object BOW;
        static {
            try {
                var player = Class.forName("net.minecraft.server.level.ServerPlayer");
                var living = Class.forName("net.minecraft.world.entity.LivingEntity");
                var entity = Class.forName("net.minecraft.world.entity.Entity");
                var stack = Class.forName("net.minecraft.world.item.ItemStack");
                var level = Class.forName("net.minecraft.world.level.Level");
                var serverLevel = Class.forName("net.minecraft.server.level.ServerLevel");
                var projectile = Class.forName("net.minecraft.world.entity.projectile.Projectile");
                HANDLE = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer").getMethod("getHandle");
                LEVEL = player.getMethod("level");
                AMMO = player.getMethod("getProjectile", stack);
                BOW = Class.forName("net.minecraft.world.item.Items").getField("BOW").get(null);
                CREATE = Class.forName("net.minecraft.world.item.ProjectileWeaponItem").getDeclaredMethod(
                        "createProjectile", level, living, stack, stack, boolean.class);
                CREATE.setAccessible(true);
                AIM = projectile.getMethod("shootFromRotation", entity, float.class, float.class, float.class, float.class, float.class);
                BUKKIT = entity.getMethod("getBukkitEntity");
                SPAWN = projectile.getMethod("spawnProjectile", projectile, serverLevel, stack);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not resolve server bow methods", failure);
            }
        }
    }
}
