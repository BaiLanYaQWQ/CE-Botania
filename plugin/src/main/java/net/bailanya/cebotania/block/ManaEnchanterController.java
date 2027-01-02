package net.bailanya.cebotania.block;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

/** 台内只有一个真实物品。附魔书始终是外部来源，展示实体也不参与物品结算。 */
public final class ManaEnchanterController extends DeviceController {
    public enum Stage { IDLE, GATHER_ENCHANTS, GATHER_MANA, DO_ENCHANT, RESET }

    private static final String SPARK = "botania:spark";
    private final Map<Enchantment, Integer> selected = new LinkedHashMap<>();
    private ItemStack item;
    private Stage stage = Stage.IDLE;
    private int stageTicks, idleTicks;
    private long required = -1;
    private boolean removed, displayFailed;
    private byte[] unreadableItem;

    public ManaEnchanterController(BlockEntity entity) { super(entity, Long.MAX_VALUE, 1); }
    @Override protected String rootKey() { return "cebotania:enchanter"; }
    public Stage stage() { return stage; }
    public int stageTicks() { return stageTicks; }
    @Override public long capacity() { return Math.max(0, required); }
    @Override public long extract(long amount) { return 0; }

    private boolean current() {
        var entity = blockEntity();
        if (removed || entity == null || entity.world == null || entity.pos == null
                || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return false;
        var state = entity.world.getBlockStateAtIfLoaded(entity.pos);
        return state != null && !state.isEmpty() && ManaEnchanterBehavior.KEY.equals(state.owner().value().id());
    }

    @Override public long room() {
        if (stage != Stage.GATHER_MANA || required <= mana || !current()) return 0;
        var center = block();
        return center != null && valid(center) ? required - mana : 0;
    }

    private boolean valid(Block center) {
        return ManaEnchanterStructure.read(blockEntity().blockState()).check(world(), center)
                == ManaEnchanterStructure.Check.VALID;
    }

    private static boolean enchantable(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getAmount() == 1 && stack.getType() != Material.BOOK
                && stack.hasData(DataComponentTypes.ENCHANTABLE) && stack.getEnchantments().isEmpty();
    }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (!current() || unreadableItem != null) return false;
        var center = block();
        if (center == null) return false;
        var id = BotaniaItems.idOf(held);
        if (SPARK.equals(id)) {
            installSpark(center, player, hand, held);
            return true;
        }
        if (BotaniaItems.WAND.equals(id)) {
            if (player.isSneaking() && takeSpark(center, player)) return true;
            if (stage == Stage.IDLE && enchantable(item) && valid(center) && scanBooks(center, false)) {
                change(Stage.GATHER_ENCHANTS);
            }
            Platform.send(player, status());
            return true;
        }
        if (stage != Stage.IDLE) {
            Platform.send(player, status());
            return true;
        }
        if (item == null) {
            if (!enchantable(held) || !valid(center)) return false;
            // 与上游一致，创造模式也移交原物，不能保留手中副本。
            item = held.clone();
            player.getInventory().setItem(hand, null);
            markChanged();
        } else {
            var back = item;
            item = null;
            markChanged();
            clearParts();
            giveBack(player, back);
        }
        return true;
    }

    private String status() {
        return switch (stage) {
            case IDLE -> item == null ? "魔力附魔台：放入一件可附魔物品"
                    : enchantable(item) ? "将兼容的附魔书丢在台边，再用森林法杖启动" : "附魔完成，右键取回";
            case GATHER_ENCHANTS -> "正在收集附魔，已记录 " + selected.size() + " 项";
            case GATHER_MANA -> "魔力附魔台：" + Platform.mana(mana) + "/" + Platform.mana(capacity()) + " 魔力";
            case DO_ENCHANT -> "正在附魔：" + stageTicks + "/100";
            case RESET -> "附魔完成，正在复位";
        };
    }

    // 火花本身是持久实体，以其宿主坐标为准，不另存可能与实体不同步的布尔值。
    private static ItemDisplay spark(Block center) {
        return SparkNetwork.findAt(center.getWorld(), center.getX(), center.getY(), center.getZ());
    }

    private void installSpark(Block center, Player player, EquipmentSlot hand, ItemStack held) {
        if (spark(center) != null || !valid(center)) return;
        var created = SparkNetwork.spawn(center.getWorld(), center.getX(), center.getY(), center.getZ(),
                "魔力附魔台 " + center.getX() + "," + center.getY() + "," + center.getZ());
        if (created == null || !created.isValid()) return;
        if (player.getGameMode() != GameMode.CREATIVE) {
            player.getInventory().setItem(hand, held.getAmount() == 1 ? null : held.asQuantity(held.getAmount() - 1));
        }
        clearParts();
        Platform.send(player, "火花已装在魔力附魔台上");
    }

    private boolean takeSpark(Block center, Player player) {
        var attached = spark(center);
        if (attached == null) return false;
        var stack = attached.getItemStack();
        SparkNetwork.despawn(center.getWorld(), center.getX(), center.getY(), center.getZ());
        if (!stack.isEmpty()) {
            if (player == null) center.getWorld().dropItem(center.getLocation().toCenterLocation(), stack);
            else giveBack(player, stack);
        }
        clearParts();
        return true;
    }

    /** 启动只探测；正式扫描时每个掉落物每轮最多贡献一项，重复附魔保留首次等级。 */
    private boolean scanBooks(Block center, boolean collect) {
        int x = center.getX(), y = center.getY(), z = center.getZ();
        var box = new BoundingBox(x - 2, y, z - 2, x + 3, y + 1, z + 3);
        boolean added = false;
        for (var entity : center.getWorld().getNearbyEntities(box, e -> e instanceof Item)) {
            var book = ((Item) entity).getItemStack();
            if (book.getType() != Material.ENCHANTED_BOOK) continue;
            var stored = book.getData(DataComponentTypes.STORED_ENCHANTMENTS);
            if (stored == null) continue;
            for (var entry : stored.enchantments().entrySet()) {
                var enchant = entry.getKey();
                if (entry.getValue() <= 0 || selected.containsKey(enchant) || !enchant.canEnchantItem(item)
                        || selected.keySet().stream().anyMatch(enchant::conflictsWith)) continue;
                if (!collect) return true;
                selected.put(enchant, entry.getValue());
                center.getWorld().playSound(center.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1, 1);
                added = true;
                break;
            }
        }
        return added;
    }

    /** 逐项按单精度运算并截断，不能先对所有附魔求和再取整。 */
    static int cost(int weight, int level, int count, boolean doublePrice) {
        return (int) (5000F * ((15 - Math.min(15, weight)) * 1.05F)
                * ((3F + level * level) * .25F) * (.9F + count * .05F) * (doublePrice ? 1.25F : 1F));
    }

    private static Registry<Enchantment> enchantments() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
    }

    private void gatherMana(Block center, ManaEnchanterStructure axis) {
        if (required == -1) {
            var expensive = enchantments().getTagValues(EnchantmentTagKeys.DOUBLE_TRADE_PRICE);
            required = 0;
            for (var entry : selected.entrySet()) {
                var enchant = entry.getKey();
                required += cost(enchant.getWeight(), entry.getValue(), selected.size(), expensive.contains(enchant));
            }
        } else if (mana >= required) {
            required = 0;
            change(Stage.DO_ENCHANT);
        } else if (stageTicks % 5 == 0) {
            axis.drawLinks(center);
            // 用动作栏替代客户端法杖进度饼图，玩家距离不参与仪式判定。
            for (var player : center.getWorld().getNearbyPlayers(center.getLocation(), 10)) {
                var inventory = player.getInventory();
                if ((BotaniaItems.isAny(inventory.getItemInMainHand(), BotaniaItems.WAND)
                        || BotaniaItems.isAny(inventory.getItemInOffHand(), BotaniaItems.WAND))
                        && center.equals(player.getTargetBlockExact(8))) Platform.send(player, status());
            }
        }
    }

    private void finish(Block center) {
        var result = item.clone();
        selected.forEach((enchant, level) -> {
            if (result.getEnchantmentLevel(enchant) == 0) result.addUnsafeEnchantment(enchant, level);
        });
        item = result;
        selected.clear();
        mana = 0;
        required = -1;
        change(Stage.RESET);
        clearParts();
        var at = center.getLocation().add(.5, 1.25, .5);
        center.getWorld().spawnParticle(Particle.END_ROD, at, 25, .2, .2, .2, .07);
        center.getWorld().playSound(at, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1, 1);
    }

    private void change(Stage next) {
        stage = next;
        stageTicks = 0;
        markChanged();
    }

    @Override public void serverTick() {
        if (stage == Stage.IDLE && ++idleTicks % 10 != 0) return;
        if (unreadableItem != null || !current()) return;
        var center = block();
        if (center == null) return;
        var axis = ManaEnchanterStructure.read(blockEntity().blockState());
        switch (axis.check(world(), center)) {
            case UNLOADED -> { return; }
            case INVALID -> {
                // 只拆自己的中心，物品和火花统一由移除回调结算，卸载区块不走这里。
                if (current() && CraftEngineBlocks.remove(center, false)) {
                    center.setType(Material.LAPIS_BLOCK);
                    var at = center.getLocation().toCenterLocation();
                    center.getWorld().spawnParticle(Particle.PORTAL, at, 50, 0, 0, 0, .125);
                    center.getWorld().playSound(at, Sound.BLOCK_BEACON_DEACTIVATE, 1, 1);
                }
                return;
            }
            case VALID -> { }
        }
        if (stage != Stage.IDLE) {
            stageTicks++;
            markChanged();
        }
        switch (stage) {
            case GATHER_ENCHANTS -> {
                if (stageTicks % 20 == 0 && !scanBooks(center, true)) {
                    change(selected.isEmpty() ? Stage.IDLE : Stage.GATHER_MANA);
                }
            }
            case GATHER_MANA -> gatherMana(center, axis);
            case DO_ENCHANT -> { if (stageTicks >= 100) finish(center); }
            case RESET -> { if (stageTicks >= 20) change(Stage.IDLE); }
            case IDLE -> { }
        }
        if (item != null && stageTicks % 10 == 0) {
            try {
                showItem(center);
                displayFailed = false;
            } catch (RuntimeException failure) {
                // 实体尚不可用时稍后重试，不能让调度器把仍持有物品的附魔台摘掉。
                if (!displayFailed) Logger.getLogger("CeBotania").warning("魔力附魔台展示失败：" + position() + " " + failure);
                displayFailed = true;
            }
        }
    }

    private void showItem(Block center) {
        var part = display(0, center, "minecraft:paper", false);
        if (item.equals(part.getItemStack())) return;
        part.setItemStack(item);
        part.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
        part.setBillboard(Display.Billboard.CENTER);
        pose(part, new Vector3f(0, spark(center) == null ? .75F : 1.35F, 0), new Quaternionf(), new Vector3f(1), 0);
    }

    @Override public void onRemove() {
        if (removed) return;
        removed = true;
        var center = block();
        var back = item;
        item = null;
        super.onRemove();
        if (center == null) return;
        if (back != null) center.getWorld().dropItem(center.getLocation().toCenterLocation(), back);
        takeSpark(center, null);
    }

    @Override protected void saveExtra(CompoundTag tag) {
        if (unreadableItem != null) tag.putByteArray("item", unreadableItem);
        else if (item != null) tag.putByteArray("item", item.serializeAsBytes());
        tag.putString("stage", stage.name());
        tag.putInt("stageTicks", stageTicks);
        tag.putLong("manaRequired", required);
        var enchants = new CompoundTag();
        selected.forEach((enchant, level) -> enchants.putInt(enchant.getKey().toString(), level));
        tag.put("enchantsToApply", enchants);
    }

    @Override protected void loadExtra(CompoundTag tag) {
        item = null;
        unreadableItem = null;
        selected.clear();
        stage = Stage.IDLE;
        stageTicks = idleTicks = 0;
        required = -1;
        long savedMana = mana;
        mana = 0;
        var bytes = tag.getByteArray("item");
        if (bytes == null || bytes.length == 0) return;
        try {
            item = ItemStack.deserializeBytes(bytes);
        } catch (RuntimeException failure) {
            // 不用新物品覆盖未来版本或损坏的组件数据。
            unreadableItem = bytes;
            Logger.getLogger("CeBotania").warning("魔力附魔台物品无法解码，已保留原数据并暂停：" + position() + " " + failure);
            return;
        }
        if (item.isEmpty()) {
            item = null;
            return;
        }
        Stage saved;
        try {
            saved = Stage.valueOf(tag.getString("stage", "IDLE"));
        } catch (IllegalArgumentException unknown) {
            return;
        }
        if (saved == Stage.IDLE) return;
        if (saved != Stage.RESET) {
            if (!enchantable(item)) return;
            var enchants = tag.getCompound("enchantsToApply");
            var restored = new LinkedHashMap<Enchantment, Integer>();
            if (enchants != null) for (var name : enchants.keySet()) {
                var key = NamespacedKey.fromString(name);
                var enchant = key == null ? null : enchantments().get(key);
                int level = enchants.getInt(name, 0);
                if (enchant == null || level < 1 || level > 255 || !enchant.canEnchantItem(item)
                        || restored.keySet().stream().anyMatch(enchant::conflictsWith)) return;
                restored.put(enchant, level);
            }
            if (saved != Stage.GATHER_ENCHANTS && restored.isEmpty()) return;
            selected.putAll(restored);
            if (saved == Stage.GATHER_MANA) {
                required = Math.max(-1, tag.getLong("manaRequired", -1));
                mana = Math.min(savedMana, capacity());
            } else if (saved == Stage.DO_ENCHANT) {
                required = 0;
                mana = savedMana;
            }
        }
        stage = saved;
        stageTicks = Math.max(0, tag.getInt("stageTicks", 0));
    }
}
