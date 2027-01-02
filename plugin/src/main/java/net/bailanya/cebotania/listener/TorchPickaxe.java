package net.bailanya.cebotania.listener;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.bukkit.util.InteractUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionResultProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.BlockItemProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.context.UseOnContextProxy;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.regex.Pattern;

public final class TorchPickaxe extends ItemBehavior {
    public static final Key KEY = Key.of("botania:torch_pickaxe");
    static final String ELEMENTIUM = "botania:elementium_pickaxe";
    private static final Pattern TORCH = Pattern.compile("(?:(?:(?:[A-Z-_.:]|^)torch)|(?:(?:[a-z-_.:]|^)Torch))(?:[A-Z-_.:]|$)");
    private static final Method USE_ON;
    static {
        try {
            // ItemStack.useOn includes Paper's placement event and rollback. Item.useOn skips them.
            USE_ON = ItemStackProxy.CLASS.getMethod("useOn", UseOnContextProxy.CLASS);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot resolve native item placement", e);
        }
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext ctx) {
        if (ctx.getPlayer() == null || !(ctx.getPlayer().platformPlayer() instanceof Player player)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.PASS;
        var inv = player.getInventory();
        boolean main = ctx.getHand() == InteractionHand.MAIN_HAND;
        int handSlot = main ? inv.getHeldItemSlot() : 40;
        ItemStack pick = inv.getItem(handSlot);
        if (pick == null || (main && blockItem(inv.getItemInOffHand()))) return InteractionResult.PASS;
        if (refresh(pick)) inv.setItem(handSlot, pick);
        if (player.hasCooldown(pick)) return InteractionResult.PASS;
        for (int slot = 0; slot < inv.getSize(); slot++) {
            ItemStack torch = inv.getItem(slot);
            if (slot == handSlot || !isTorch(torch)) continue;
            // Put the real stack in the hand so placement listeners see the torch and its metadata.
            var display = torch.effectiveName();
            inv.setItem(slot, pick);
            inv.setItem(handSlot, torch);
            boolean placed;
            try {
                placed = useTorch(ctx, inv.getItem(handSlot));
            } finally {
                var rest = inv.getItem(handSlot);
                inv.setItem(handSlot, inv.getItem(slot));
                inv.setItem(slot, rest);
            }
            if (placed) {
                player.setCooldown(pick, 5);
                int remaining = 0;
                for (var stack : inv) if (isTorch(stack)) remaining += stack.getAmount();
                player.sendActionBar(display.append(Component.text(" × " + remaining)));
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }
        return InteractionResult.PASS;
    }

    private static boolean isTorch(ItemStack stack) {
        return stack != null && !stack.isEmpty() && TORCH.matcher(BotaniaItems.idOf(stack)).find();
    }

    private static boolean blockItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var def = CraftEngineItems.byItemStack(stack);
        return (def != null && def.behavior() != null && def.behavior().getFirst(BlockItemBehavior.class) != null)
                || BlockItemProxy.CLASS.isInstance(ItemStackProxy.INSTANCE.getItem(ItemStackUtils.unwrap(stack)));
    }

    private static boolean useTorch(UseOnContext ctx, ItemStack torch) {
        var def = CraftEngineItems.byItemStack(torch);
        if (def != null && def.behavior() != null) {
            return def.behavior().useOnBlock(new UseOnContext(ctx.getLevel(), ctx.getPlayer(), ctx.getHand(),
                    BukkitAdaptor.adapt(torch), ctx.getHitResult())).success();
        }
        var hand = ctx.getHand() == InteractionHand.MAIN_HAND ? InteractionHandProxy.MAIN_HAND : InteractionHandProxy.OFF_HAND;
        var nativeContext = UseOnContextProxy.INSTANCE.newInstance(ctx.getPlayer().serverPlayer(), hand,
                InteractUtils.toNMSHitResult(ctx.getHitResult()));
        try {
            return InteractionResultProxy.INSTANCE.consumesAction(USE_ON.invoke(ItemStackUtils.unwrap(torch), nativeContext));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not place the inventory torch", e);
        }
    }

    /** 仅替换旧生成器写入的单规则工具，保留自定义采掘规则和其他组件。 */
    private static boolean refreshMining(ItemStack stack, String id) {
        float speed = switch (id) {
            case "botania:manasteel_pick", "botania:manasteel_shovel", "botania:manasteel_axe",
                 "botania:manasteel_hoe", "botania:elementium_hoe" -> 6.2f;
            case "botania:terra_pick", "botania:terra_axe" -> 9f;
            default -> 0f;
        };
        if (speed == 0) return false;
        var tool = stack.getData(DataComponentTypes.TOOL);
        if (tool == null || tool.defaultMiningSpeed() != speed || tool.damagePerBlock() != 1
                || tool.rules().size() != 1 || !tool.canDestroyBlocksInCreative()) return false;
        var canonical = BotaniaItems.create(id);
        if (canonical == null) return false;
        var updated = canonical.getData(DataComponentTypes.TOOL);
        if (updated == null || updated.defaultMiningSpeed() != 1f || updated.rules().size() != 2) return false;
        var oldRule = tool.rules().getFirst();
        var rule = updated.rules().getLast();
        if (!java.util.Objects.equals(oldRule.speed(), rule.speed()) || oldRule.correctForDrops() != rule.correctForDrops()
                || !java.util.Set.copyOf(oldRule.blocks().values()).equals(java.util.Set.copyOf(rule.blocks().values()))) return false;
        stack.setData(DataComponentTypes.TOOL, updated);
        return true;
    }

    public static boolean refresh(ItemStack stack) {
        switch (stack.getType()) {
            case IRON_PICKAXE, IRON_AXE, IRON_SHOVEL, IRON_HOE -> { }
            default -> { return false; }
        }
        String id = BotaniaItems.idOf(stack);
        boolean migrated = refreshMining(stack, id);
        boolean glass = VitreousPickaxe.ID.equals(id);
        boolean elementium = ELEMENTIUM.equals(id);
        if (!glass && !elementium && !"botania:manasteel_pick".equals(id)) return migrated;
        if (stack.isDataOverridden(DataComponentTypes.USE_COOLDOWN) && stack.isDataOverridden(DataComponentTypes.MAX_DAMAGE)
                && stack.isDataOverridden(DataComponentTypes.TOOL) && stack.isDataOverridden(DataComponentTypes.ENCHANTABLE)) return migrated;
        var canonical = BotaniaItems.create(id);
        stack.copyDataFrom(canonical, type -> !stack.isDataOverridden(type) && (type == DataComponentTypes.USE_COOLDOWN
                || type == DataComponentTypes.MAX_DAMAGE || type == DataComponentTypes.TOOL
                || type == DataComponentTypes.ENCHANTABLE
                || glass && (type == DataComponentTypes.ATTRIBUTE_MODIFIERS || type == DataComponentTypes.REPAIRABLE)));
        if (glass) {
            int max = stack.getData(DataComponentTypes.MAX_DAMAGE);
            if (stack.getDataOrDefault(DataComponentTypes.DAMAGE, 0) >= max) stack.setData(DataComponentTypes.DAMAGE, max - 1);
        }
        return true;
    }
}
