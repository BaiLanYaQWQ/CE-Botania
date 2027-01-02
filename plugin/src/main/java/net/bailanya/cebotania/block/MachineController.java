package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Only the block is saved. Its CE furniture supplies the client model and movement colliders. */
public abstract class MachineController extends ManaBlockController {
    private static final Key BODY = Key.of("botania:machine_body");
    private BukkitFurniture body;
    private int retry;

    MachineController(BlockEntity entity, long capacity) {
        super(entity, capacity);
    }

    String bodyVariant() { return null; }

    public final void syncBody() {
        String variant = bodyVariant();
        if (variant == null || retry > 0 && --retry > 0) return;
        if (body != null && body.isValid() && body.baseEntity().isValid()
                && body.config() == CraftEngineFurniture.byId(BODY)) {
            if (variant.equals(body.currentVariant().name()) || body.setVariant(variant)) return;
        }
        clearBody();
        var entity = blockEntity();
        if (entity == null || entity.world == null
                || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return;
        var block = Platform.blockAt(entity.world, entity.pos);
        if (block == null || block.isEmpty()) return;
        // Do not retry every tick when an older pack is still being used.
        retry = 100;
        body = CraftEngineFurniture.place(block.getLocation().add(.5, 0, .5), BODY, variant, false);
        if (body == null) return;
        body.baseEntity().setPersistent(false);
        retry = 0;
    }

    public final void clearBody() {
        var old = body;
        body = null;
        if (old != null && old.isValid() && old.baseEntity().isValid()) {
            FurnitureSnapshots.hideCurrent(old);
            CraftEngineFurniture.remove(old, false, false);
        }
    }

    private static MachineController owner(BukkitFurniture body) {
        var block = body.location().getBlock();
        var storage = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        if (storage == null) return null;
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var entity = storage.getBlockEntityAtIfLoaded(pos, false);
        var machine = entity == null ? null : entity.controller.get(MachineController.class, 0);
        return machine != null && machine.body == body ? machine : null;
    }

    public static final class Interactions implements Listener {
        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void interact(FurnitureInteractEvent event) {
            if (!BODY.equals(event.furniture().id())) return;
            event.setCancelled(true);
            var player = event.player();
            if (player.getGameMode() == GameMode.SPECTATOR || event.hand() != InteractionHand.MAIN_HAND) return;
            var machine = owner(event.furniture());
            if (machine == null) return;
            var block = event.furniture().location().getBlock();
            var hand = EquipmentSlot.HAND;
            var held = player.getInventory().getItem(hand);
            var relative = event.interactionPoint().toVector().subtract(block.getLocation().toVector());
            // Keep the normal block protection, mirror binding and sneak-wand listeners.
            var ce = BukkitAdaptor.adapt(player);
            boolean simulating = ce != null && ce.isSimulatingInteraction();
            if (ce != null) ce.setIsSimulatingInteraction(true);
            try {
                var click = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, held, block, BlockFace.UP, hand, relative);
                click.callEvent();
                if (click.useInteractedBlock() == Event.Result.DENY || click.useItemInHand() == Event.Result.DENY
                        || owner(event.furniture()) != machine) return;
                var state = CraftEngineBlocks.getCustomBlockState(block);
                if (state == null || state.isEmpty()) return;
                switch (machine) {
                    case ManaPoolController pool -> state.behavior().getFirst(ManaPoolBehavior.class).use(player, pool);
                    case RunicAltarController altar -> state.behavior().getFirst(RunicAltarBehavior.class).use(player, hand, altar);
                    case BreweryController brewery -> BreweryBehavior.use(player, hand, brewery);
                    case DeviceController device -> device.interact(player, hand, held);
                    default -> { }
                }
            } finally {
                if (ce != null) ce.setIsSimulatingInteraction(simulating);
            }
        }

        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void broken(FurnitureBreakEvent event) {
            if (!BODY.equals(event.furniture().id())) return;
            event.setCancelled(true);
            var body = event.furniture();
            var player = event.player();
            if (owner(body) == null) return;
            if (player.getGameMode() == GameMode.CREATIVE) {
                player.breakBlock(body.location().getBlock());
                return;
            }
            // 生存模式直接 breakBlock 会跳过硬度。暂时让该玩家的准星穿过碰撞实体，
            // 按住左键时由客户端对真实载体发起采掘，松开、换工具和保护均走正常流程。
            if (player.getGameMode() != GameMode.SURVIVAL) return;
            var ce = BukkitAdaptor.adapt(player);
            if (ce == null || !body.trackedBy().contains(ce)) return;
            var anchor = body.baseEntity();
            var block = body.location().getBlock();
            var eye = player.getEyeLocation();
            // 池沿比客户端甘蔗载体宽。射线擦边时不能让玩家误挖池子后面的方块。
            var state = CraftEngineBlocks.getCustomBlockState(block);
            if (state == null || state.isEmpty()) return;
            if (Key.of("minecraft:sugar_cane").equals(state.vanillaBlockState().ownerId())
                    && new org.bukkit.util.BoundingBox(.125, 0, .125, .875, 1, .875).shift(block.getLocation())
                    .rayTrace(eye.toVector(), eye.getDirection(), 16) == null) {
                player.sendActionBar(net.kyori.adventure.text.Component.text("请对准设备中心挖掘"));
                return;
            }
            var snapshot = body.snapshotState();
            snapshot.hideHitboxes(ce);
            var plugin = org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(MachineController.class);
            org.bukkit.Bukkit.getScheduler().runTaskTimer(plugin, task -> {
                if (!anchor.isValid() || CraftEngineFurniture.getLoadedFurnitureByMetaEntity(anchor) != body
                        || body.snapshotState() != snapshot || !player.isOnline()
                        || !body.trackedBy().contains(ce)) {
                    task.cancel();
                } else if (!ce.isMiningBlock() || !body.location().getBlock().equals(player.getTargetBlockExact(6))) {
                    task.cancel();
                    snapshot.showHitboxes(ce);
                }
            }, 8L, 2L);
        }

        /**
         * CraftEngine 26.9.2 在家具切换 variant 后拆除时会隐藏旧快照，当前快照的
         * 展示实体与命中框会留在客户端直到重登（上游 #807）。在 CE 执行移除前，
         * 先对 Botania 家具隐藏当前快照，CE 随后再隐藏它自己的旧快照。
         */
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void hideVariantSnapshot(FurnitureBreakEvent event) {
            if (event.furniture().id().namespace().equals("botania")) {
                FurnitureSnapshots.hideCurrent(event.furniture());
            }
        }
    }
}
