package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

public final class BreweryBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key KEY = Key.of("botania", "brewery");
    private int index;

    public static BlockBehaviorFactory<BreweryBehavior> factory() {
        return (block, section) -> new BreweryBehavior(block);
    }
    private BreweryBehavior(BlockDefinition block) { super(block); }
    @Override public void initControllerId(int id) { index = id; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new BreweryController(entity);
    }

    @Override
    public boolean hasAnalogOutputSignal(Object block, Object[] args) { return true; }

    @Override
    public int getAnalogOutputSignal(Object block, Object[] args) {
        var world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[1])).storageWorld();
        var entity = world.getBlockEntityAtIfLoaded(LocationUtils.fromBlockPos(args[2]));
        var brewery = entity == null ? null : entity.controller.getAt(BreweryController.class, index);
        return brewery != null && brewery.capacity() > 0 ? 1 : 0;
    }

    @Override
    public InteractionResult useWithoutItem(UseOnContext context, ImmutableBlockState state) {
        return useOnBlock(context, state);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || !(context.getPlayer().platformPlayer() instanceof Player player)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.PASS;
        var entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        var brewery = entity == null ? null : entity.controller.getAt(BreweryController.class, index);
        if (brewery == null) return InteractionResult.PASS;
        var hand = context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        return use(player, hand, brewery);
    }

    static InteractionResult use(Player player, EquipmentSlot hand, BreweryController brewery) {
        var inventory = player.getInventory();
        var held = inventory.getItem(hand);
        if (held.isEmpty()) {
            var back = brewery.withdraw();
            if (back == null) return InteractionResult.PASS;
            inventory.addItem(back).values().forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        } else if (BotaniaItems.isAny(held, BotaniaItems.WAND)) {
            player.sendActionBar(brewery.status());
            return InteractionResult.SUCCESS_AND_CANCEL;
        } else {
            if (!brewery.offer(held)) return InteractionResult.PASS;
            if (player.getGameMode() != GameMode.CREATIVE) inventory.setItem(hand, held.subtract());
        }
        player.sendActionBar(brewery.status());
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
