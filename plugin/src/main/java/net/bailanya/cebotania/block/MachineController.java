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
            if (owner(event.furniture()) != null && event.player().getGameMode() != GameMode.SPECTATOR) {
                // BlockBreakEvent controls protection, tool use and the single source of loot.
                event.player().breakBlock(event.furniture().location().getBlock());
            }
        }
    }
}
