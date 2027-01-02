package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.RecipeBook;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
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
    private static final NamespacedKey OWNER = new NamespacedKey("cebotania", "altar_ingredient");
    private final List<ItemDisplay> displays = new ArrayList<>();
    private boolean refreshPending = true;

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
        if (refreshPending || displays.size() != slots.size()) {
            refreshDisplays();
            return;
        }
        for (var display : displays) {
            if (!display.isValid()) {
                refreshDisplays();
                return;
            }
        }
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
        clearDisplays();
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
        super.onRemove();
    }

    /** 同一槽位复用展示实体，只有当前方块实体可以重建投料。 */
    private void refreshDisplays() {
        var entity = blockEntity();
        if (entity == null || entity.world == null || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) {
            clearDisplays();
            return;
        }
        var pos = entity.pos;
        var world = net.bailanya.cebotania.platform.Platform.bukkit(entity.world);
        var center = new Location(world, pos.x() + .5, pos.y() + 1.15, pos.z() + .5);
        String owner = pos.x() + "," + pos.y() + "," + pos.z();
        // 控制器重载或结算时，只回收同一祭坛遗留的投料，不能碰本体、火花或相邻祭坛。
        if (refreshPending || slots.isEmpty()) {
            for (var old : world.getNearbyEntitiesByType(ItemDisplay.class, center, .8)) {
                if (owner.equals(old.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING))
                        && !displays.contains(old)) retire(old);
            }
            refreshPending = false;
        }
        while (displays.size() > slots.size()) retire(displays.removeLast());
        for (int i = 0; i < slots.size(); i++) {
            double theta = i * 2 * Math.PI / slots.size();
            double x = center.getX() + .62 * Math.cos(theta);
            double z = center.getZ() + .62 * Math.sin(theta);
            var anchor = new Location(world, inChunk(x, pos.x()), center.getY(), inChunk(z, pos.z()));
            var display = i < displays.size() ? displays.get(i) : null;
            if (display == null || !display.isValid()) {
                if (display != null) retire(display);
                display = world.spawn(anchor, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, owner);
                    d.setBillboard(Display.Billboard.CENTER);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                    d.setInvulnerable(true);
                    d.setViewRange(.35f);
                });
                if (i == displays.size()) displays.add(display);
                else displays.set(i, display);
            } else if (!display.teleport(anchor)) {
                refreshPending = true;
            }
            display.setItemStack(slots.get(i));
            // 只把超出区块的部分交给展示变换，实体始终跟随祭坛区块卸载。
            var pose = display.getTransformation();
            pose.getTranslation().set((float) (x - anchor.getX()), 0, (float) (z - anchor.getZ()));
            display.setTransformation(pose);
        }
    }

    private static double inChunk(double coordinate, int block) {
        int start = block & ~15;
        return Math.clamp(coordinate, start + .001, start + 15.999);
    }

    public void clearDisplays() {
        displays.forEach(RunicAltarController::retire);
        displays.clear();
    }

    private static void retire(ItemDisplay display) {
        if (Bukkit.isPrimaryThread()) {
            if (display.isDead()) return;
            display.remove();
            if (display.isDead()) return;
        }
        // Moonrise 在区段状态变更期间可能拒绝移除，下一刻只重试原实体。
        var plugin = JavaPlugin.getProvidingPlugin(RunicAltarController.class);
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
            if (!display.isDead()) display.remove();
        });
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
        refreshPending = true;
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
