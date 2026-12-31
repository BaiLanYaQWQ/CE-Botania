package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.inventory.ItemStack;

/**
 * 符文祭坛的交互：投料 → 森林法杖点火 → 出符文。
 */
public final class RunicAltarBehavior extends BukkitBlockBehavior implements EntityBlock {

    public static final Key KEY = Key.of("botania", "runic_altar");

    public static BlockBehaviorFactory<RunicAltarBehavior> runicFactory() {
        return (block, section) -> new RunicAltarBehavior(block);
    }

    private int controllerId;

    private RunicAltarBehavior(BlockDefinition block) {
        super(block);
    }

    @Override
    public void initControllerId(int id) {
        this.controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity blockEntity) {
        return new RunicAltarController(blockEntity);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        Player player = context.getPlayer();
        RunicAltarController altar = controllerAt(context.getLevel(), context.getClickedPos());
        if (player == null || altar == null) {
            return InteractionResult.PASS;
        }
        if (!(player.platformPlayer() instanceof org.bukkit.entity.Player bukkit)) {
            return InteractionResult.PASS;
        }
        var hand = context.getHand() == net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND
                ? org.bukkit.inventory.EquipmentSlot.HAND : org.bukkit.inventory.EquipmentSlot.OFF_HAND;
        return use(bukkit, hand, altar);
    }

    InteractionResult use(org.bukkit.entity.Player bukkit, org.bukkit.inventory.EquipmentSlot hand, RunicAltarController altar) {
        ItemStack held = bukkit.getInventory().getItem(hand);
        boolean creative = bukkit.getGameMode() == org.bukkit.GameMode.CREATIVE;

        // 手持活石 → 魔力注满后放上去
        if (BotaniaItems.idOf(held).equals("botania:livingrock")) {
            if (!altar.hasLivingrock()) {
                var recipe = altar.currentRecipe();
                if (recipe == null) {
                    Platform.send(bukkit, "<red>材料还没凑齐，先投配方材料");
                } else if (altar.mana() < recipe.mana()) {
                    Platform.send(bukkit, "<red>魔力还没注满："
                            + Platform.mana(altar.mana()) + "/" + Platform.mana(recipe.mana())
                            + "（等发射器/火花灌满再放活石）");
                } else {
                    altar.installLivingrock();
                    if (!creative) held.setAmount(held.getAmount() - 1);
                    bukkit.getInventory().setItem(hand, held.getAmount() <= 0 ? null : held);
                    Platform.send(bukkit, "<green>活石已放入祭坛 <gray>· 再用森林法杖右键点火");
                }
            } else {
                Platform.send(bukkit, "<gray>祭坛上已经有活石了");
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }

        // 手持火花 → 装到祭坛上
        if (BotaniaItems.idOf(held).equals("botania:spark")) {
            if (altar.hasSpark()) {
                Platform.send(bukkit, "<gray>祭坛上已经有火花了");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            var sparkWorld = Platform.bukkit(altar.world());
            var sparkPos = altar.position();
            if (sparkWorld != null) {
                SparkNetwork.spawn(sparkWorld, sparkPos.x(), sparkPos.y(), sparkPos.z(),
                        "符文祭坛 " + sparkPos.x() + "," + sparkPos.y() + "," + sparkPos.z());
                altar.installSpark();
                if (!creative) held.setAmount(held.getAmount() - 1);
                bukkit.getInventory().setItem(hand, held.getAmount() <= 0 ? null : held);
                Platform.send(bukkit, "<light_purple>火花已装在符文祭坛上");
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }

        // 森林法杖：潜行拆火花 / 普通点火
        if (BotaniaItems.isAny(held, BotaniaItems.WAND)) {
            ignite(bukkit, altar);
            return InteractionResult.SUCCESS_AND_CANCEL;
        }

        String heldId = BotaniaItems.idOf(held);
        if (heldId.isEmpty()) {
            // 空手：潜行才是取回，普通空手只报状态（避免误触把材料掏出来）
            if (!bukkit.isSneaking()) {
                report(bukkit, altar);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            ItemStack back = altar.popItem();
            if (back == null) {
                Platform.send(bukkit, "<gray>祭坛是空的");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            var leftovers = bukkit.getInventory().addItem(back);
            leftovers.values().forEach(left -> bukkit.getWorld().dropItemNaturally(bukkit.getLocation(), left));
            Platform.send(bukkit, "<green>取回 " + BotaniaItems.displayNameForMessage(BotaniaItems.idOf(back))
                    + " <gray>· 祭坛还剩 <white>" + altar.items().size() + " <gray>样");
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (!altar.addItem(held)) return InteractionResult.SUCCESS_AND_CANCEL;
        if (!creative) bukkit.getInventory().setItem(hand, held.asQuantity(held.getAmount() - 1));
        Platform.send(bukkit, "<green>投入 " + BotaniaItems.displayNameForMessage(heldId)
                + " <gray>· 祭坛现有 <white>" + altar.items().size() + " <gray>样");
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    /** 点火：材料齐 + 魔力满 + 有活石，直接成型。 */
    private void ignite(org.bukkit.entity.Player player, RunicAltarController altar) {
        if (altar.items().isEmpty()) {
            Platform.send(player, "<gray>祭坛是空的 <dark_gray>（手持材料投入）");
            return;
        }
        var recipe = altar.currentRecipe();
        if (recipe == null) {
            Platform.send(player, "<red>材料不对，凑不出任何符文配方");
            return;
        }
        if (altar.mana() < recipe.mana()) {
            Platform.send(player, "<red>魔力还没注满："
                    + Platform.mana(altar.mana()) + "/" + Platform.mana(recipe.mana())
                    + "（用发射器或火花往祭坛里灌）");
            return;
        }
        if (!altar.hasLivingrock()) {
            Platform.send(player, "<red>还没放活石 <gray>（魔力已满，手持活石右键祭坛放上去）");
            return;
        }
        if (!altar.finish(player.getGameMode() == org.bukkit.GameMode.CREATIVE)) return;
        var block = Platform.blockAt(altar.world(), altar.position());
        var location = block.getLocation().add(.5, 1, .5);
        try {
            block.getWorld().spawnParticle(org.bukkit.Particle.ENCHANT, location, 40,
                    0.5, 0.5, 0.5, 0.4);
            block.getWorld().playSound(location,
                    org.bukkit.Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f);
        } catch (Throwable ignored) {
            // 粒子/音效缺失不影响功能
        }
        Platform.send(player, "<green>符文完成！ <gray>（"
                + BotaniaItems.displayNameForMessage(recipe.output())
                + " ×" + recipe.count() + "）");
    }

    @Override
    public InteractionResult useWithoutItem(UseOnContext context, ImmutableBlockState state) {
        return useOnBlock(context, state);
    }

    private void report(org.bukkit.entity.Player player, RunicAltarController altar) {
        if (altar.items().isEmpty()) {
            Platform.send(player, "<gray>空祭坛 <dark_gray>（手持材料投入）");
            return;
        }
        StringBuilder sb = new StringBuilder();
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (String id : altar.items()) {
            counts.merge(id, 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) {
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(BotaniaItems.displayNameForMessage(entry.getKey()));
            if (entry.getValue() > 1) {
                sb.append("×").append(entry.getValue());
            }
        }
        Platform.send(player, "<aqua>祭坛现有：<white>" + sb);
    }

    private RunicAltarController controllerAt(World world, BlockPos pos) {
        if (world == null) {
            return null;
        }
        BlockEntity entity = world.storageWorld().getBlockEntityAtIfLoaded(pos);
        return entity == null ? null : entity.controller.getAt(RunicAltarController.class, this.controllerId);
    }
}
