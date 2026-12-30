package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.PortableMana;
import net.bailanya.cebotania.listener.TerraShatterer;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.util.BoundingBox;

/**
 * 魔力池的储量、供魔和池面显示。
 *
 * <p>它是整条产线的终点，也是灌注配方的工作台 —— 由 {@link ManaPoolBehavior}
 * 负责右键交互，这里处理魔力存储和便携魔力容器的传输。</p>
 */
public final class ManaPoolController extends ManaBlockController {

    /** 上游 TilePool 的容量：一个满池 = 1,000,000 mana。 */
    public static final long CAPACITY = 1_000_000L;

    private static final String ROOT = "cebotania:mana_pool";
    static final String INFUSED = "cebotania.infused";
    private static final long ITEM_TRANSFER_RATE = 1000L;

    private boolean outputting;

    /** 这个池子有没有装火花。 */
    private boolean hasSpark;
    /** 火花编号（森林法杖显示用）。 */
    private int sparkId;
    /** 火花的悬浮显示实体。 */
    private org.bukkit.entity.ItemDisplay sparkDisplay;
    private static int SPARK_COUNTER = 1;

    /** 自管的显示实体。 */
    private org.bukkit.entity.ItemDisplay display;
    private boolean displayFull;

    private final boolean creative;
    private final boolean managedDisplay;

    public ManaPoolController(BlockEntity blockEntity, String poolId) {
        super(blockEntity, "diluted_pool".equals(poolId) ? 10_000L : CAPACITY);
        this.creative = "creative_pool".equals(poolId);
        this.managedDisplay = "mana_pool".equals(poolId);
        if (creative) {
            this.mana = capacity();
        }
    }

    @Override
    protected String rootKey() {
        return ROOT;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // 加载后重建显示实体（火花 + 池子外观）
        restoreSparkDisplay();
        syncAppearance();
    }

    @Override
    public long room() {
        long space = super.room();
        return space > 0 || !ManaPoolModifiers.hasManaVoid(world(), position()) ? space : capacity();
    }

    @Override
    public long insert(long amount) {
        long accepted = super.insert(Math.min(amount, super.room()));
        if (accepted > 0) {
            syncAppearance();
        }
        return amount > accepted && ManaPoolModifiers.hasManaVoid(world(), position()) ? amount : accepted;
    }

    @Override
    public long extract(long amount) {
        if (creative) {
            return Math.clamp(amount, 0L, capacity());
        }
        long taken = super.extract(amount);
        if (taken > 0) {
            syncAppearance();
        }
        return taken;
    }

    /**
     * 同步"空 / 满"外观。
     *
     * <p>CE 的 {@code entity_renderer} 在方块状态切换时不会重建实体，所以这里
     * 由插件自己维护一个 item_display：状态变化时销毁旧的、按新状态重建。</p>
     */
    private void syncAppearance() {
        BlockEntity entity = blockEntity();
        if (entity != null) {
            BlockStates.setFilled(entity, this.mana > 0);
        }
        refreshDisplay();
    }

    /** 重建 display 实体（魔力从 0 变有 / 从有变 0 时切换模型）。 */
    private void refreshDisplay() {
        if (!managedDisplay) {
            return; // 其他三种池由 CraftEngine 绘制自己的模型。
        }
        boolean wantFull = this.mana > 0;
        if (this.display != null && wantFull == this.displayFull) {
            return;   // 状态没变
        }
        removeDisplay();
        var world = net.bailanya.cebotania.platform.Platform.bukkit(world());
        var pos = position();
        if (world == null || pos == null) {
            return;
        }
        String renderItem = wantFull ? "botania:render/mana_pool_full" : "botania:render/mana_pool";
        var stack = net.bailanya.cebotania.platform.BotaniaItems.create(renderItem, 1);
        if (stack == null) {
            return;
        }
        try {
            var raw = world.spawnEntity(
                    new org.bukkit.Location(world, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5),
                    org.bukkit.entity.EntityType.ITEM_DISPLAY);
            if (raw instanceof org.bukkit.entity.ItemDisplay display) {
                display.setItemStack(stack);
                display.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                display.setItemDisplayTransform(
                        org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
                display.setInvulnerable(true);
                display.setPersistent(false);
                display.setShadowRadius(0f);
                display.setShadowStrength(0f);
                this.display = display;
                this.displayFull = wantFull;
            }
        } catch (Throwable ignored) {
            // 实体创建失败就退回方块自带的渲染
        }
    }

    private void removeDisplay() {
        if (this.display != null) {
            try {
                if (this.display.isValid()) {
                    this.display.remove();
                }
            } catch (Throwable ignored) {
                // 忽略
            }
            this.display = null;
        }
    }

    @Override
    public void onUnload() {
        removeSparkDisplay();
        removeDisplay();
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
        removeSparkDisplay();
        removeDisplay();
        super.onRemove();
    }

    /** 满池比例，给外观/提示用。 */
    public double fillRatio() {
        return mana() / (double) capacity();
    }

    public void setMana(long value) {
        this.mana = creative ? capacity() : Math.clamp(value, 0L, capacity());
        syncAppearance();
        markChanged();
    }

    @Override
    public void serverTick() {
        tickManaItems();
        tickSpark();
    }

    public boolean isOutputting() {
        return this.outputting;
    }

    public void toggleTransferMode() {
        this.outputting = !this.outputting;
        markChanged();
    }

    String catalyst() {
        var block = Platform.blockAt(world(), position()).getRelative(org.bukkit.block.BlockFace.DOWN);
        var state = net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.getCustomBlockState(block);
        return state != null && !state.isEmpty() ? state.owner().value().id().asString() : block.getType().getKey().toString();
    }

    private void tickManaItems() {
        var world = world();
        var bukkit = Platform.bukkit(world);
        var pos = position();
        if (bukkit == null || pos == null) {
            return;
        }

        // 只处理位置在池内的掉落物，避免相邻的池子处理同一件物品。
        BoundingBox bounds = new BoundingBox(pos.x(), pos.y(), pos.z(),
                pos.x() + 1.0, pos.y() + 1.0, pos.z() + 1.0);
        var items = bukkit.getNearbyEntities(bounds, entity -> entity instanceof Item);
        if (items.isEmpty()) {
            return;
        }
        String catalyst = null;
        long rate = this.outputting ? ITEM_TRANSFER_RATE * (1 + ManaPoolModifiers.linkedBellows(world, pos))
                : ITEM_TRANSFER_RATE;
        for (var entity : items) {
            Item item = (Item) entity;
            Location location = item.getLocation();
            if (!item.isValid() || !bounds.contains(location.getX(), location.getY(), location.getZ())) {
                continue;
            }
            var stack = item.getItemStack();
            long capacity = PortableMana.capacity(stack);
            if (capacity == 0) {
                if (mana() > 0 && mana() < capacity()) {
                    long lotus = switch (BotaniaItems.idOf(stack)) {
                        case "botania:black_lotus" -> 8_000;
                        case "botania:blacker_lotus" -> 100_000;
                        default -> 0;
                    };
                    if (lotus > 0) {
                        insert(lotus);
                        if (stack.getAmount() == 1) item.remove();
                        else item.setItemStack(stack.asQuantity(stack.getAmount() - 1));
                        bukkit.spawnParticle(org.bukkit.Particle.ENCHANT, location, 12, .2, .2, .2, .2);
                        bukkit.playSound(location, "botania:black_lotus", 1f, lotus == 8_000 ? 1f : .1f);
                        continue;
                    }
                }
                if (mana() > 0 && !item.getScoreboardTags().contains(INFUSED)) {
                    if (catalyst == null) catalyst = catalyst();
                    infuseDrop(item, catalyst, bounds);
                }
                continue;
            }
            if (stack.getAmount() != 1 || (!this.outputting && TerraShatterer.isShatterer(stack))) {
                continue;
            }
            long stored = PortableMana.stored(stack);
            long available = this.outputting ? mana() : stored;
            long space = this.outputting ? capacity - stored : room();
            long moved = Math.min(rate, Math.min(available, space));
            if (moved <= 0 || !PortableMana.setStored(stack, stored + (this.outputting ? moved : -moved))) {
                continue;
            }
            item.setItemStack(stack);
            if (this.outputting) {
                extract(moved);
            } else {
                insert(moved);
            }
        }
    }

    private void infuseDrop(Item input, String catalyst, BoundingBox bounds) {
        var original = input.getItemStack().clone();
        var recipe = BotaniaRuntime.recipes().matchInfusion(BotaniaItems.idOf(original), catalyst);
        if (recipe == null || mana() < recipe.mana()) return;
        var result = BotaniaItems.create(recipe.output(), recipe.count());
        if (result == null) return;
        var world = input.getWorld();
        var location = new Location(world, bounds.getCenterX(), bounds.getMinY() + 1.5, bounds.getCenterZ());
        var output = world.dropItem(location, result, item -> item.addScoreboardTag(INFUSED));
        if (!output.isValid()) return;
        if (!input.isValid() || !input.getItemStack().equals(original) || mana() < recipe.mana()) {
            output.remove();
            return;
        }
        extract(recipe.mana());
        if (original.getAmount() == 1) input.remove();
        else input.setItemStack(original.asQuantity(original.getAmount() - 1));
    }

    // —— 火花（Spark）——
    public boolean hasSpark() {
        return this.hasSpark;
    }

    public int sparkId() {
        return this.sparkId;
    }

    public void removeSpark() {
        this.hasSpark = false;
        markChanged();
    }

    public void installSpark() {
        this.hasSpark = true;
        if (this.sparkId == 0) {
            this.sparkId = SPARK_COUNTER++;
        }
        refreshSparkDisplay();
        markChanged();
    }

    @Override
    protected void saveExtra(net.momirealms.craftengine.libraries.nbt.CompoundTag tag) {
        tag.putBoolean("hasSpark", this.hasSpark);
        tag.putInt("sparkId", this.sparkId);
        tag.putBoolean("outputting", this.outputting);
    }

    @Override
    protected void loadExtra(net.momirealms.craftengine.libraries.nbt.CompoundTag tag) {
        if (creative) {
            this.mana = capacity();
        }
        this.hasSpark = tag.getBoolean("hasSpark", false);
        this.sparkId = tag.getInt("sparkId", 0);
        this.outputting = tag.getBoolean("outputting", false);
    }

    /** 火花实体（用 SparkNetwork 统管）。 */
    private void refreshSparkDisplay() {
        removeSparkDisplay();
        if (!this.hasSpark) {
            return;
        }
        var bukkit = net.bailanya.cebotania.platform.Platform.bukkit(world());
        var pos = position();
        if (bukkit == null || pos == null) {
            return;
        }
        var existing = SparkNetwork.findAt(bukkit, pos.x(), pos.y(), pos.z());
        if (existing != null) {
            this.sparkDisplay = existing;
            return;
        }
        this.sparkDisplay = SparkNetwork.spawn(bukkit, pos.x(), pos.y(), pos.z(),
                "魔力池 " + pos.x() + "," + pos.y() + "," + pos.z());
    }

    private void removeSparkDisplay() {
        if (this.sparkDisplay != null) {
            try {
                if (this.sparkDisplay.isValid()) {
                    this.sparkDisplay.remove();
                }
            } catch (Throwable ignored) {
                // 忽略
            }
            this.sparkDisplay = null;
        }
    }

    /** 加载/重载时重建火花显示。 */
    public void restoreSparkDisplay() {
        if (this.hasSpark) {
            refreshSparkDisplay();
        }
    }

    /** 火花每 tick：抽池子魔力灌给附近能消耗魔力的方块（不用发射器对准）。 */
    private void tickSpark() {
        if (!this.hasSpark || this.mana <= 0) {
            return;
        }
        var ceWorld = world();
        var pos = position();
        if (ceWorld == null || pos == null) {
            return;
        }
        long budget = Math.min(500, this.mana);
        for (int dx = -6; dx <= 6 && budget > 0; dx++) {
            for (int dy = -4; dy <= 4 && budget > 0; dy++) {
                for (int dz = -6; dz <= 6 && budget > 0; dz++) {
                    var probe = new net.momirealms.craftengine.core.world.BlockPos(
                            pos.x() + dx, pos.y() + dy, pos.z() + dz);
                    var entity = ceWorld.getBlockEntityAtIfLoaded(probe);
                    if (entity == null) {
                        continue;
                    }
                    ManaBlockController target = null;
                    var spreader = entity.controller.get(SpreaderController.class, 0);
                    if (spreader != null && spreader.room() > 0) {
                        target = spreader;
                    }
                    if (target == null) {
                        var altar = entity.controller.get(RunicAltarController.class, 0);
                        if (altar != null && altar.room() > 0) {
                            target = altar;
                        }
                    }
                    if (target != null) {
                        long sent = target.insert(budget);
                        if (sent > 0) {
                            extract(sent);
                            budget -= sent;
                        }
                    }
                }
            }
        }
    }
}
