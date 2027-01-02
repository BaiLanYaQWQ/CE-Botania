package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class SpreaderBehavior extends BukkitBlockBehavior implements EntityBlock {
    private static final Key KEY = Key.of("botania", "mana_spreader");

    public static void register() {
        BlockBehaviors.register(KEY, (definition, config) -> new SpreaderBehavior(definition));
        LegacyFurniture.register(KEY);
    }

    private SpreaderBehavior(BlockDefinition definition) { super(definition); }
    @Override public void initControllerId(int index) {}
    @Override public SpreaderController createBlockEntityController(BlockEntity entity) {
        return new SpreaderController(entity);
    }

    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        // 潜行法杖由 ManaPoolInteractions 在原版跳过方块交互之前处理。
        if (context.getHand() != InteractionHand.MAIN_HAND || context.getPlayer() == null
                || !(context.getPlayer().platformPlayer() instanceof org.bukkit.entity.Player player)
                || player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR
                || !BotaniaItems.holdingWand(player)) return InteractionResult.PASS;
        var source = SpreaderController.at(context.getLevel().storageWorld(), context.getClickedPos());
        if (source == null) return InteractionResult.PASS;
        player.sendActionBar(Component.text("发射器  " + source.facingName() + "  "
                + source.mana() + "/" + source.capacity()));
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    public static final class Interactions implements Listener {
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void placed(CustomBlockPlaceEvent event) {
            if (!SpreaderController.isSpreader(event.customBlock().id())) return;
            var block = event.bukkitBlock();
            var world = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
            var device = SpreaderController.at(world, new BlockPos(block.getX(), block.getY(), block.getZ()));
            if (device != null) device.onPlace(event.player());
        }
    }
}
