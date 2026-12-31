package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.FurnitureAttemptPlaceEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** All new placements are furniture. Old CE block definitions exist only to read unloaded saves. */
public final class SpreaderBehavior extends FurnitureBehaviorTemplate {
    private static final Key KEY = Key.of("botania", "mana_spreader");

    public static void register() {
        FurnitureBehaviors.register(KEY, (definition, config) -> new SpreaderBehavior(definition));
        LegacyFurniture.register(KEY);
    }

    private SpreaderBehavior(FurnitureDefinition definition) { super(definition); }

    @Override public SpreaderController createController(Furniture furniture) {
        return new SpreaderController(furniture);
    }

    public static final class Interactions implements Listener {
        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void beforePlace(FurnitureAttemptPlaceEvent event) {
            var id = event.furniture().id();
            if (!SpreaderController.isSpreader(id) && !ApothecaryController.ID.equals(id)) return;
            var at = event.location().clone();
            switch (event.variant().name()) {
                case "ceiling" -> at.subtract(0, .5, 0);
                case "wall" -> at.add(at.getDirection().multiply(.5));
            }
            var storage = BukkitAdaptor.adapt(at.getWorld()).storageWorld();
            if (storage == null || ApothecaryController.at(at.getBlock()) != null || SpreaderController.at(storage,
                    new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ())) != null) {
                event.setCancelled(true);
            }
        }

        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void interact(FurnitureInteractEvent event) {
            var player = event.player();
            if (event.hand() != InteractionHand.MAIN_HAND || player.getGameMode() == GameMode.SPECTATOR
                    || !SpreaderController.isSpreader(event.furniture().id()) || !BotaniaItems.holdingWand(player)) return;
            var source = event.furniture().controller.get(SpreaderController.class, 0);
            if (source == null) return;
            event.setCancelled(true);
            if (player.isSneaking()) {
                var block = source.block();
                var point = event.interactionPoint();
                var local = point == null ? null : point.toVector().subtract(block.getLocation().toVector());
                SpreaderWand.use(player, block, local, local != null && Math.abs(local.getY() - .5) >= .374);
            } else {
                String bound = source.boundFlower() == null ? "附近的花" : source.boundFlower();
                player.sendActionBar(Component.text("发射器  " + source.facingName() + "  "
                        + source.mana() + "/" + source.capacity() + "  " + bound));
            }
        }
    }
}
