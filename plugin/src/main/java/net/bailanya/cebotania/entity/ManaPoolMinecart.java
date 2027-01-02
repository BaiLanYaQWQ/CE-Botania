package net.bailanya.cebotania.entity;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.ManaPumpController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.util.TriState;
import org.bukkit.Color;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rail;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.vehicle.VehicleUpdateEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** 原生矿车负责行驶、受伤和存档；池体只是跟随的临时模型，不占用乘客位。 */
public final class ManaPoolMinecart implements Listener {
    public static final String ITEM = "botania:pool_minecart";
    private static final NamespacedKey MANA = new NamespacedKey("cebotania", "pool_minecart_mana");
    private final Plugin plugin;
    private final Map<UUID, Model> models = new HashMap<>();

    public ManaPoolMinecart(Plugin plugin) { this.plugin = plugin; }

    /** 零也是有效的空车标记；没有标记的原版车返回负数。 */
    public static int mana(Entity entity) {
        if (!(entity instanceof RideableMinecart)) return -1;
        Integer stored = entity.getPersistentDataContainer().get(MANA, PersistentDataType.INTEGER);
        return stored == null ? -1 : Math.clamp(stored, 0, (int) ManaPoolController.CAPACITY);
    }

    private static void store(RideableMinecart cart, int mana) {
        cart.getPersistentDataContainer().set(MANA, PersistentDataType.INTEGER, mana);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(PlayerInteractEvent event) {
        var hand = event.getHand();
        var player = event.getPlayer();
        var block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || hand == null || block == null
                || event.useItemInHand() == Event.Result.DENY || event.useInteractedBlock() == Event.Result.DENY
                || player.getGameMode() == GameMode.SPECTATOR || !BotaniaItems.isAny(event.getItem(), ITEM)
                || !(block.getBlockData() instanceof Rail rail)) return;
        var inventory = player.getInventory();
        var held = inventory.getItem(hand).clone();
        if (!held.equals(event.getItem())) return;
        event.setCancelled(true);
        double offset = switch (rail.getShape()) {
            case ASCENDING_NORTH, ASCENDING_EAST, ASCENDING_SOUTH, ASCENDING_WEST -> .5;
            default -> 0;
        };
        var at = block.getLocation().add(.5, .0625 + offset, .5);
        var world = block.getWorld();
        var cart = world.createEntity(at, RideableMinecart.class);
        store(cart, 0);
        cart.customName(held.getItemMeta().customName());
        cart.setFrictionState(TriState.FALSE);
        // 先让领地保护等插件审核，再生成。生成回调也可能改动手中物品。
        if (!new EntityPlaceEvent(cart, player, block, event.getBlockFace(), hand).callEvent()
                || !held.equals(inventory.getItem(hand)) || !(block.getBlockData() instanceof Rail)
                || !cart.spawnAt(at) || !cart.isValid()) return;
        if (!held.equals(inventory.getItem(hand))) {
            cart.remove();
            return;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            inventory.setItem(hand, held.getAmount() == 1 ? ItemStack.empty() : held.asQuantity(held.getAmount() - 1));
        }
        world.sendGameEvent(player, GameEvent.ENTITY_PLACE, block.getLocation().toVector());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void enter(VehicleEnterEvent event) {
        if (mana(event.getVehicle()) >= 0) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void mount(EntityMountEvent event) {
        if (mana(event.getMount()) >= 0) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drop(EntityDropItemEvent event) {
        // 只原位替换原版掉落，不在销毁、卸载或命令移除时另发物品。
        var drop = event.getItemDrop();
        if (mana(event.getEntity()) < 0 || drop.getItemStack().getType() != Material.MINECART) return;
        var item = BotaniaItems.create(ITEM);
        if (item == null) {
            event.setCancelled(true);
            return;
        }
        var name = event.getEntity().customName();
        if (name != null) item.editMeta(meta -> meta.customName(name));
        drop.setItemStack(item);
    }

    @EventHandler
    public void update(VehicleUpdateEvent event) {
        if (!(event.getVehicle() instanceof RideableMinecart cart) || !cart.isValid()) return;
        int stored = mana(cart);
        if (stored < 0) return;
        if (!cart.isEmpty()) cart.eject();
        var rail = railAt(cart);
        if (rail != null) {
            // 关闭原版空车摩擦，在轨道更新后近似上游的水平减速。
            if (cart.getFrictionState() != TriState.FALSE) cart.setFrictionState(TriState.FALSE);
            var velocity = cart.getVelocity();
            if (!velocity.isZero()) cart.setVelocity(velocity.setY(0).multiply(.98));
            int next = ManaPumpController.moveAlongTrack(rail, stored);
            if (next != stored) store(cart, next);
            stored = next;
        }
        showPool(cart, stored > 0);
        if (stored > 0 && ThreadLocalRandom.current().nextDouble() < .1 * stored / ManaPoolController.CAPACITY) {
            cart.getWorld().spawnParticle(Particle.DUST, cart.getLocation().add(0, .95, 0),
                    1, .15, .05, .15, 0, new Particle.DustOptions(Color.fromRGB(0x00C6FF), .6f));
        }
    }

    private static Block railAt(RideableMinecart cart) {
        var block = cart.getLocation().getBlock();
        var below = block.getRelative(BlockFace.DOWN);
        if (below.getBlockData() instanceof Rail) return below;
        return block.getBlockData() instanceof Rail ? block : null;
    }

    private record Model(ItemDisplay display, boolean filled) {}

    private void showPool(RideableMinecart cart, boolean filled) {
        var id = cart.getUniqueId();
        var model = models.get(id);
        var at = cart.getLocation().add(0, .75, 0);
        at.setPitch(0);
        if (model == null || !model.display.isValid()) {
            var display = cart.getWorld().spawn(at, ItemDisplay.class, part -> {
                part.setPersistent(false);
                part.setTeleportDuration(1);
                part.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                var transform = part.getTransformation();
                transform.getScale().set(.75f);
                part.setTransformation(transform);
                part.setItemStack(poolModel(filled));
            });
            models.put(id, new Model(display, filled));
        } else {
            if (model.filled != filled) {
                model.display.setItemStack(poolModel(filled));
                models.put(id, new Model(model.display, filled));
            }
            if (!model.display.getLocation().equals(at)) model.display.teleport(at);
        }
    }

    private static ItemStack poolModel(boolean filled) {
        return BotaniaItems.create(filled ? "botania:render/mana_pool_full" : "botania:render/mana_pool");
    }

    @EventHandler public void removed(EntityRemoveFromWorldEvent event) {
        if (!(event.getEntity() instanceof RideableMinecart cart)) return;
        var model = models.remove(cart.getUniqueId());
        if (model == null) return;
        if (cart.isDead()) model.display.remove();
        else if (plugin.isEnabled()) {
            // RedVein 正在切换区段追踪状态时拒绝同步移除同区段实体。
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!model.display.isDead()) model.display.remove();
            });
        }
    }

    @EventHandler public void disable(PluginDisableEvent event) {
        if (event.getPlugin() != plugin) return;
        for (var model : models.values()) model.display.remove();
        models.clear();
    }
}
