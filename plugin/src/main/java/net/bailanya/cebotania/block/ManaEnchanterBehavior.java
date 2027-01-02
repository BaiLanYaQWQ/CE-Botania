package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.Plugin;

/** 成型前中心是原版青金石块，因此激活入口不能只挂在自定义方块上。 */
public final class ManaEnchanterBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key KEY = Key.of("botania:enchanter");
    private int index;

    public static void register(Plugin plugin) {
        BlockBehaviors.register(KEY, (block, section) -> new ManaEnchanterBehavior(block));
        plugin.getServer().getPluginManager().registerEvents(new Wand(), plugin);
    }

    private ManaEnchanterBehavior(BlockDefinition block) { super(block); }
    @Override public void initControllerId(int id) { index = id; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new ManaEnchanterController(entity);
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext ctx, ImmutableBlockState state) {
        var storage = ctx.getLevel().storageWorld();
        var center = Platform.blockAt(storage, ctx.getClickedPos());
        return center == null ? null : ManaEnchanterStructure.forPlacement(storage, center, state);
    }

    @Override public InteractionResult useWithoutItem(UseOnContext ctx, ImmutableBlockState state) {
        return useOnBlock(ctx, state);
    }

    @Override public InteractionResult useOnBlock(UseOnContext ctx, ImmutableBlockState state) {
        var storage = ctx.getLevel().storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(ctx.getClickedPos());
        return DeviceBehavior.interact(ctx, entity == null ? null : entity.controller.getAt(ManaEnchanterController.class, index));
    }

    public static final class Wand implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onWand(PlayerInteractEvent event) {
            var block = event.getClickedBlock();
            var player = event.getPlayer();
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null || event.getHand() == null
                    || player.getGameMode() == GameMode.SPECTATOR || event.useInteractedBlock() == Event.Result.DENY
                    || event.useItemInHand() == Event.Result.DENY
                    || !BotaniaItems.isAny(event.getItem(), BotaniaItems.WAND)) return;
            var storage = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
            if (storage == null) return;
            var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
            if (block.getType() == Material.LAPIS_BLOCK && !CraftEngineBlocks.isCustomBlock(block)) {
                var definition = CraftEngineBlocks.byId(KEY);
                if (definition == null) return;
                var state = ManaEnchanterStructure.forPlacement(storage, block, definition.defaultState());
                if (state == null || !state.hasBlockEntity() || !CraftEngineBlocks.place(block.getLocation(), state, false)) return;
                event.setCancelled(true);
                var entity = storage.getBlockEntityAtIfLoaded(pos);
                if (entity == null || entity.controller.get(ManaEnchanterController.class, 0) == null) {
                    // 包和插件版本不一致时不能把青金石永久变成没有控制器的空壳。
                    if (CraftEngineBlocks.getCustomBlockState(block) == state && CraftEngineBlocks.remove(block, false)) {
                        block.setType(Material.LAPIS_BLOCK);
                    }
                    return;
                }
                var at = block.getLocation().toCenterLocation();
                block.getWorld().playSound(at, Sound.BLOCK_BEACON_ACTIVATE, 1, 1);
                block.getWorld().spawnParticle(Particle.REVERSE_PORTAL, at, 50, 1, 1, 1, .07);
            } else if (player.isSneaking()) {
                // 潜行持物时原版会跳过方块交互，因此单独处理拆火花。
                var entity = storage.getBlockEntityAtIfLoaded(pos, false);
                var table = entity == null ? null : entity.controller.get(ManaEnchanterController.class, 0);
                if (table != null && table.interact(player, event.getHand(), event.getItem())) event.setCancelled(true);
            }
        }
    }
}
