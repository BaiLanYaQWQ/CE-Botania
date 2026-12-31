package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.RecipeBook;
import org.bukkit.inventory.ItemStack;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

/** 配方决定可收魔力，材料物品保留组件直到放入活石并用法杖完成。 */
public final class RunicAltarController extends MachineController {

    private static final String ROOT = "cebotania:runic_altar";
    private static final String ITEMS_KEY = "items";

    private final List<ItemStack> slots = new ArrayList<>();
    private RecipeBook.Runic recipe;
    private ItemStack result;

    /** 祭坛上有没有装火花。 */
    private boolean hasSpark;
    /** 魔力满了之后有没有放入活石（上游的最后一步）。 */
    private boolean hasLivingrock;

    /** 环绕在祭坛上方的物品展示实体（每个投料一个）。 */
    private final List<org.bukkit.entity.ItemDisplay> displays = new ArrayList<>();

    @Override String bodyVariant() {
        return "runic_altar";
    }

    public RunicAltarController(BlockEntity blockEntity) {
        super(blockEntity, Integer.MAX_VALUE);
    }

    @Override
    protected String rootKey() {
        return ROOT;
    }

    public List<String> items() {
        return slots.stream().map(BotaniaItems::idOf).toList();
    }

    public RecipeBook.Runic currentRecipe() { return recipe; }

    @Override public long capacity() { return recipe == null ? 0 : recipe.mana(); }
    @Override public long room() { return Math.max(0, capacity() - mana); }
    public boolean wantsMana() { return room() > 0; }

    private void match() {
        recipe = BotaniaRuntime.recipes().matchRunic(items());
        result = recipe == null ? null : BotaniaItems.create(recipe.output(), recipe.count());
        if (recipe != null && "botania:runic_altar/head".equals(recipe.id())) {
            var profile = RunicHead.profile(slots);
            if (profile == null) {
                result = null;
                recipe = null;
            } else result.setData(io.papermc.paper.datacomponent.DataComponentTypes.PROFILE, profile);
        }
        // Older altars could be charged before the last ingredient (e.g. the head identity) existed.
        // Keep that balance until the player completes or cancels the recipe.
        if (recipe != null) mana = Math.min(mana, capacity());
    }

    public boolean hasLivingrock() {
        return this.hasLivingrock;
    }

    public void installLivingrock() {
        this.hasLivingrock = true;
        markChanged();
    }

    boolean finish(boolean creative) {
        if (recipe == null || result == null || mana < recipe.mana() || !hasLivingrock) return false;
        var location = net.bailanya.cebotania.platform.Platform.blockAt(world(), position()).getLocation().add(.5, 1.5, .5);
        var outputs = new ArrayList<ItemStack>();
        outputs.add(result);
        if (!creative) {
            for (var stack : slots) {
                if (BotaniaRuntime.recipes().tags().contains("botania:runes", BotaniaItems.idOf(stack))) outputs.add(stack);
            }
        }
        var spawned = new ArrayList<org.bukkit.entity.Item>();
        for (var stack : outputs) {
            var drop = location.getWorld().dropItem(location, stack.clone());
            if (!drop.isValid()) {
                spawned.forEach(org.bukkit.entity.Item::remove);
                return false;
            }
            spawned.add(drop);
        }
        clear();
        return true;
    }

    public boolean addItem(ItemStack stack) {
        if (stack == null || stack.isEmpty() || recipe != null || slots.size() >= 16) return false;
        slots.add(stack.asOne());
        match();
        refreshDisplays();
        markChanged();
        return true;
    }

    public ItemStack popItem() {
        if (hasLivingrock) {
            hasLivingrock = false;
            markChanged();
            return BotaniaItems.create("botania:livingrock");
        }
        if (slots.isEmpty()) return null;
        var removed = slots.removeLast();
        mana = 0;
        match();
        refreshDisplays();
        markChanged();
        return removed;
    }

    public void clear() {
        slots.clear();
        recipe = null;
        result = null;
        this.mana = 0;
        this.hasLivingrock = false;
        refreshDisplays();
        markChanged();
    }

    @Override
    public void serverTick() {
        // CE may restore slots before Bukkit can spawn entities for the chunk.
        if (displays.size() != slots.size()) refreshDisplays();
    }

    @Override
    public void onUnload() {
        clearDisplays();
        super.onUnload();
    }

    /** 宿主被拆时，把火花掉出来。 */
    private void dropSpark() {
        if (!this.hasSpark) {
            return;
        }
        this.hasSpark = false;
        try {
            var w = net.bailanya.cebotania.platform.Platform.bukkit(world());
            var pos = position();
            if (w == null || pos == null) {
                return;
            }
            // 先删掉上面那个火花实体
            net.bailanya.cebotania.block.SparkNetwork.despawn(w, pos.x(), pos.y(), pos.z());
            var stack = net.bailanya.cebotania.platform.BotaniaItems.create("botania:spark", 1);
            if (stack != null) {
                w.dropItem(new org.bukkit.Location(w, pos.x() + 0.5, pos.y() + 0.5,
                        pos.z() + 0.5), stack);
            }
        } catch (Throwable ignored) {
            // 掉落失败不影响拆除
        }
    }

    @Override
    public void onRemove() {
        dropSpark();
        var block = net.bailanya.cebotania.platform.Platform.blockAt(world(), position());
        if (block != null && (!slots.isEmpty() || hasLivingrock)) {
            var at = block.getLocation().add(.5, .8, .5);
            var remaining = new ArrayList<>(slots);
            if (hasLivingrock) remaining.add(BotaniaItems.create("botania:livingrock"));
            slots.clear();
            hasLivingrock = false;
            for (var stack : remaining) {
                if (stack != null) block.getWorld().dropItem(at, stack);
            }
        }
        clearDisplays();
        super.onRemove();
    }

    /** 重新生成环绕实体：每个投料一个 ItemDisplay，围成一圈。 */
    private void refreshDisplays() {
        clearDisplays();

        var world = net.bailanya.cebotania.platform.Platform.bukkit(world());
        var pos = position();
        if (world == null || pos == null || slots.isEmpty()) {
            return;
        }
        var center = new org.bukkit.Location(world,
                pos.x() + 0.5, pos.y() + 1.15, pos.z() + 0.5);
        for (var stack : slots) {
            try {
                var raw = world.spawnEntity(center, org.bukkit.entity.EntityType.ITEM_DISPLAY);
                if (raw instanceof org.bukkit.entity.ItemDisplay display) {
                    display.setItemStack(stack);
                    display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                    display.setItemDisplayTransform(
                            org.bukkit.entity.ItemDisplay.ItemDisplayTransform.GROUND);
                    display.setInvulnerable(true);
                    display.setPersistent(false);
                    display.setShadowRadius(0f);
                    display.setShadowStrength(0f);
                    display.setViewRange(0.35f);
                    this.displays.add(display);
                }
            } catch (Throwable throwable) {
                java.util.logging.Logger.getLogger("CeBotania").warning(
                        "祭坛物品实体创建失败：" + throwable);
            }
        }
        layout(0);

    }

    /** 按当前角度把实体摆成一圈（圆心固定用祭坛方块的位置）。 */
    private void layout(double angle) {
        int count = this.displays.size();
        if (count == 0) {
            return;
        }
        var world = net.bailanya.cebotania.platform.Platform.bukkit(world());
        var pos = position();
        if (world == null || pos == null) {
            return;
        }
        var center = new org.bukkit.Location(world,
                pos.x() + 0.5, pos.y() + 1.15, pos.z() + 0.5);
        double radius = 0.62;
        for (int index = 0; index < count; index++) {
            var display = this.displays.get(index);
            if (display == null || !display.isValid()) {
                continue;
            }
            double theta = angle + index * (2 * Math.PI / count);
            var target = center.clone().add(
                    Math.cos(theta) * radius, 0.0, Math.sin(theta) * radius);
            target.setYaw((float) Math.toDegrees(-theta));
            display.teleport(target);
        }
    }

    private void clearDisplays() {
        for (var display : this.displays) {
            try {
                if (display != null && display.isValid()) {
                    display.remove();
                }
            } catch (Throwable ignored) {
                // 忽略
            }
        }
        this.displays.clear();
    }

    public boolean hasSpark() {
        return this.hasSpark;
    }

    public void removeSpark() {
        this.hasSpark = false;
        markChanged();
    }

    public void installSpark() {
        this.hasSpark = true;
        markChanged();
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        tag.putBoolean("hasSpark", this.hasSpark);
        tag.putBoolean("hasLivingrock", this.hasLivingrock);
        tag.putByteArray("slots", ItemStack.serializeItemsAsBytes(slots));
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        this.hasSpark = tag.getBoolean("hasSpark", false);
        this.hasLivingrock = tag.getBoolean("hasLivingrock", false);
        slots.clear();
        var bytes = tag.getByteArray("slots");
        if (bytes != null && bytes.length > 0) {
            slots.addAll(Arrays.asList(ItemStack.deserializeItemsFromBytes(bytes)));
        } else {
            for (var id : tag.getString(ITEMS_KEY, "").split(",")) {
                var stack = BotaniaItems.create(id.trim());
                if (stack != null) slots.add(stack);
            }
        }
        match();
    }
}
