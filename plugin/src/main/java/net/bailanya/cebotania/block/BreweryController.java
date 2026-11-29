package net.bailanya.cebotania.block;

import net.bailanya.cebotania.brew.BrewItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.bailanya.cebotania.recipe.Brew;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class BreweryController extends ManaBlockController {
    private final List<ItemStack> slots = new ArrayList<>(7);
    private Brew recipe;
    private int cost;

    public BreweryController(BlockEntity entity) {
        super(entity, Integer.MAX_VALUE);
    }

    @Override
    protected String rootKey() { return "cebotania:brewery"; }

    @Override
    public long capacity() { return cost; }

    @Override
    public long room() { return Math.max(0, cost - mana); }

    public boolean offer(ItemStack item) {
        if (item == null || item.isEmpty() || recipe != null || slots.size() == 7) return false;
        String id = BotaniaItems.idOf(item);
        if (slots.isEmpty() != (BrewItems.multiplier(id) > 0) || BrewItems.isFilled(item)) return false;
        slots.add(item.asOne());
        match();
        if (recipe != null) updateComparators();
        markChanged();
        return true;
    }

    private void match() {
        recipe = null;
        cost = 0;
        if (slots.size() < 2) return;
        String container = BotaniaItems.idOf(slots.getFirst());
        var ingredients = slots.subList(1, slots.size()).stream().map(BotaniaItems::idOf).toList();
        recipe = BotaniaRuntime.recipes().matchBrew(ingredients, BrewItems.PENDANT.equals(container));
        if (recipe != null) cost = recipe.mana() * BrewItems.multiplier(container);
    }

    Component status() {
        if (recipe != null) return Component.translatable(recipe.id().replace("botania:", "botania.brew."))
                .append(Component.text("  " + mana + " / " + cost));
        return Component.join(JoinConfiguration.separator(Component.text(" + ")),
                slots.stream().map(ItemStack::effectiveName).toList());
    }

    public ItemStack withdraw() {
        if (recipe != null || slots.isEmpty()) return null;
        var last = slots.removeLast();
        match();
        if (recipe != null) updateComparators();
        markChanged();
        return last;
    }

    @Override
    public void serverTick() {
        var block = Platform.blockAt(world(), position());
        if (block == null) return;
        var world = block.getWorld();
        if (recipe == null) {
            for (var entity : world.getNearbyEntities(BoundingBox.of(block), e -> e instanceof Item)) {
                Item drop = (Item) entity;
                var stack = drop.getItemStack();
                if (drop.isDead() || !offer(stack)) continue;
                if (stack.getAmount() == 1) drop.remove();
                else drop.setItemStack(stack.asQuantity(stack.getAmount() - 1));
                if (recipe != null) break;
            }
        }
        if (recipe == null || mana < cost) return;
        var out = BrewItems.fill(BotaniaItems.idOf(slots.getFirst()), recipe);
        var location = block.getLocation().add(.5, 1.5, .5);
        Item output = world.dropItem(location, out);
        if (!output.isValid()) return;
        slots.clear();
        recipe = null;
        mana = cost = 0;
        updateComparators();
        markChanged();
        world.playSound(location, Sound.BLOCK_BREWING_STAND_BREW, 1, 1.5f);
    }

    private void updateComparators() {
        var entity = blockEntity();
        if (entity == null || entity.world == null) return;
        var level = CraftWorldProxy.INSTANCE.getWorld(Platform.bukkit(entity.world));
        var state = entity.blockState().customBlockState().minecraftState();
        LevelProxy.INSTANCE.updateNeighbourForOutputSignal(level, LocationUtils.toBlockPos(entity.pos),
                BlockStateUtils.getBlockOwner(state));
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        tag.putByteArray("slots", ItemStack.serializeItemsAsBytes(slots));
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        slots.clear();
        byte[] bytes = tag.getByteArray("slots");
        if (bytes != null && bytes.length > 0) slots.addAll(Arrays.asList(ItemStack.deserializeItemsFromBytes(bytes)));
        match();
        mana = Math.min(mana, cost);
    }

    @Override
    public void onRemove() {
        var block = Platform.blockAt(world(), position());
        if (block != null) {
            for (var stack : slots) block.getWorld().dropItemNaturally(block.getLocation().toCenterLocation(), stack);
        }
        slots.clear();
        super.onRemove();
    }
}
