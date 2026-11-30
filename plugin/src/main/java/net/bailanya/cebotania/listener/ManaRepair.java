package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.armor.BotaniaArmor;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 魔钢装备的"用魔力顶耐久"特性。
 *
 * <p>上游 {@code ToolCommons.damageItemIfPossible}：每掉 1 点耐久要花
 * {@code manaPerDamage} 点魔力，只要魔力够就不掉耐久；附魔"耐久"越高，
 * 实际扣魔力的次数越少（{@code random(unbreaking + 1) == 0} 才真扣）。</p>
 *
 * <p>优先消耗装备自身储量，再查背包、副手与戒指槽；手镜从绑定的池子扣款。</p>
 */
public final class ManaRepair implements Listener {

    /** 上游 manaPerDamage。 */
    public static final long MANA_PER_DAMAGE = 5L;
    /** 一件装备最多存多少魔力。 */
    public static final long CAPACITY = 20_000L;

    private final NamespacedKey key;

    private final BaubleEquipment equipment;

    public ManaRepair(Plugin plugin, BaubleEquipment equipment) {
        this.equipment = equipment;
        this.key = new NamespacedKey(plugin, "stored_mana");
    }

    /** 这件物品是不是能存魔力的魔钢装备。 */
    public static boolean isManasteel(ItemStack stack) {
        String id = BotaniaItems.idOf(stack);
        if (BotaniaArmor.of(id) != null || ElementiumTools.wearCost(id) > 0) return false;
        return id.startsWith("botania:manasteel_") || id.startsWith("botania:elementium_")
                || id.startsWith("botania:terrasteel_");
    }

    public long stored(ItemStack stack) {
        if (stack == null) {
            return 0;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return 0;
        }
        Long value = meta.getPersistentDataContainer().get(this.key, PersistentDataType.LONG);
        return value == null ? 0 : value;
    }

    public void setStored(ItemStack stack, long amount) {
        String id = BotaniaItems.idOf(stack);
        boolean legacyBalance = (BotaniaArmor.of(id) != null || ElementiumTools.wearCost(id) > 0) && stored(stack) > 0;
        if (!isManasteel(stack) && !legacyBalance) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return;
        }
        long clamped = Math.max(0, Math.min(CAPACITY, amount));
        if (legacyBalance) clamped = Math.min(clamped, stored(stack));
        if (legacyBalance && clamped == 0) meta.getPersistentDataContainer().remove(this.key);
        else meta.getPersistentDataContainer().set(this.key, PersistentDataType.LONG, clamped);
        applyLore(meta, clamped, !legacyBalance || clamped > 0);
        stack.setItemMeta(meta);
    }

    /** 把"魔力 X / Y"写进物品 lore。 */
    private void applyLore(ItemMeta meta, long stored, boolean show) {
        try {
            var lore = meta.lore();
            if (lore == null) {
                lore = new java.util.ArrayList<>();
            } else {
                lore = new java.util.ArrayList<>(lore);
            }
            // 移除旧的魔力行
            lore.removeIf(line -> line.toString().contains("魔力"));
            var component = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(
                    "<dark_gray>魔力 <aqua>" + stored + "</aqua><dark_gray> / " + CAPACITY + "</dark_gray>");
            if (show) lore.add(component);
            meta.lore(lore);
        } catch (Throwable ignored) {
            // 老版本 API 差异就跳过
        }
    }

    /** 打开背包时刷新所有魔钢装备的 lore。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onOpen(org.bukkit.event.inventory.InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof org.bukkit.entity.Player)) {
            return;
        }
        for (ItemStack stack : event.getInventory().getContents()) {
            if (stack != null && isManasteel(stack)) {
                setStored(stack, stored(stack));   // 触发 lore 刷新
            }
        }
        // 手里的也刷
        var player = event.getPlayer();
        setStored(player.getInventory().getItemInMainHand(),
                stored(player.getInventory().getItemInMainHand()));
        setStored(player.getInventory().getItemInOffHand(),
                stored(player.getInventory().getItemInOffHand()));
    }

    /** 往装备里灌魔力，返回实际吃进去的量。 */
    public long charge(ItemStack stack, long amount) {
        if (!isManasteel(stack)) return 0;
        long current = stored(stack);
        long room = CAPACITY - current;
        long accepted = Math.max(0, Math.min(room, amount));
        if (accepted > 0) {
            setStored(stack, current + accepted);
        }
        return accepted;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(PlayerItemDamageEvent event) {
        ItemStack stack = event.getItem();
        String id = BotaniaItems.idOf(stack);
        boolean armor = BotaniaArmor.of(id) != null;
        int special = switch (id) {
            case VitreousPickaxe.ID -> 160;
            case "botania:livingwood_bow" -> 40;
            case "botania:crystal_bow" -> CrystalBow.manaCost(stack);
            case TerraShatterer.ID, "botania:terra_axe" -> 100;
            default -> ElementiumTools.wearCost(id);
        };
        if (event.getDamage() <= 0) return;
        // Paper applies Unbreaking before this event. Charge the surviving wear once.
        if (special != 0) {
            int cost = BotaniaArmor.toolCost(event.getPlayer(), special);
            int points = event.getDamage();
            long prepaid = ElementiumTools.wearCost(id) > 0 ? stored(stack) : 0;
            var funds = BaubleMana.find(event.getPlayer(), equipment, Math.max(0, (long) cost * points - prepaid));
            int covered = (int) Math.min(points, (prepaid + funds.available()) / cost);
            long total = (long) covered * cost;
            long fromTool = Math.min(prepaid, total);
            if (covered > 0 && funds.spend(total - fromTool)) {
                if (fromTool > 0) setStored(stack, prepaid - fromTool);
                event.setDamage(points - covered);
            }
            return;
        }
        if (!armor && !isManasteel(stack)) return;
        int cost = BotaniaArmor.toolCost(event.getPlayer(), armor ? BotaniaArmor.manaPerDamage(id) : (int) MANA_PER_DAMAGE);
        long stored = stored(stack);
        var funds = BaubleMana.find(event.getPlayer(), equipment, (long) cost * event.getDamage() - stored);
        long available = stored + funds.available();
        if (available < cost) {
            return;
        }
        // 附魔耐久越高，越可能"白嫖"这次耐久伤害
        int unbreaking = 0;
        try {
            unbreaking = stack.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.UNBREAKING);
        } catch (Throwable ignored) {
            // 老版本没有这个 API 就按 0 算
        }
        int remaining = event.getDamage();
        long spent = 0;
        while (remaining > 0 && available - spent >= cost) {
            if (ThreadLocalRandom.current().nextInt(Math.max(1, unbreaking + 1)) == 0) {
                spent += cost;
            }
            remaining--;
        }
        if (remaining == event.getDamage()) {
            return;  // 一点都没抵消就别动了
        }
        long fromEquipment = Math.min(stored, spent);
        if (!funds.spend(spent - fromEquipment)) {
            return;
        }
        if (fromEquipment > 0) {
            setStored(stack, stored - fromEquipment);
        }
        event.setDamage(remaining);
    }
}
