package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.brew.BrewItems;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.recipe.Brew;
import net.bailanya.cebotania.relic.LokiRing;
import net.bailanya.cebotania.relic.OdinRing;
import net.bailanya.cebotania.relic.RelicDice;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;

/** 玩家数据保存各饰品槽的完整物品堆。 */
public final class BaubleEquipment implements Listener {

    public static final String CORRECTION_RING = "botania:swap_ring";
    public static final String PIXIE_RING = "botania:pixie_ring";
    public static final String MINING_RING = "botania:mining_ring";
    public static final String WATER_RING = "botania:water_ring";
    public static final String REACH_RING = "botania:reach_ring";
    public static final String DODGE_RING = "botania:dodge_ring";
    public static final String MAGNET_RING = "botania:magnet_ring";
    public static final String GREATER_MAGNET_RING = "botania:magnet_ring_greater";

    public static final String AURA_RING = "botania:aura_ring";
    public static final String GREATER_AURA_RING = "botania:aura_ring_greater";

    public static final String TRAVEL_BELT = "botania:travel_belt";
    public static final String GLOBETROTTER_BELT = "botania:super_travel_belt";
    public static final String PLANESTRIDER_BELT = "botania:speed_up_belt";
    public static final String KNOCKBACK_BELT = "botania:knockback_belt";
    public static final String SNOWFLAKE_PENDANT = "botania:ice_pendant";
    public static final String FIRE_PENDANT = "botania:lava_pendant";
    public static final String CRIMSON_PENDANT = "botania:super_lava_pendant";

    public static final String CIRRUS_AMULET = "botania:cloud_pendant";
    public static final String NIMBUS_AMULET = "botania:super_cloud_pendant";

    private final SnowflakePendant snowflake = new SnowflakePendant(this);
    private final LokiRing loki = new LokiRing(this);

    public LokiRing loki() {
        return loki;
    }

    public SnowflakePendant snowflake() {
        return snowflake;
    }

    private final CloudAmulets cloudAmulets = new CloudAmulets(this);

    public CloudAmulets cloudAmulets() {
        return cloudAmulets;
    }

    // Keep the existing container; new equipment adds siblings alongside the saved rings.
    private static final NamespacedKey NECKLACE_BREW = new NamespacedKey("cebotania", "necklace_brew");
    static final NamespacedKey EQUIPMENT = new NamespacedKey("cebotania", "bauble_rings");

    static void applyExhaustion(Player player, float amount) {
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        var event = new EntityExhaustionEvent(player, EntityExhaustionEvent.ExhaustionReason.UNKNOWN, amount);
        if (event.callEvent()) {
            player.setExhaustion(Math.min(40.0f, player.getExhaustion() + event.getExhaustion()));
        }
    }

    public static boolean isRing(ItemStack stack) {
        return stack != null && !stack.isEmpty() && isRingId(BotaniaItems.idOf(stack));
    }

    public ItemStack get(Player player, int slot) {
        var position = BaubleSlot.ALL[slot];
        return read(player.getPersistentDataContainer().get(EQUIPMENT, PersistentDataType.TAG_CONTAINER), position);
    }

    public void set(Player player, int slot, ItemStack stack) {
        var position = BaubleSlot.ALL[slot];
        byte[] encoded = null;
        String id = null;
        if (stack != null && !stack.isEmpty()) {
            id = BotaniaItems.idOf(stack);
            if (stack.getAmount() != 1 || !position.accepts(id)) {
                throw new IllegalArgumentException("饰品与目标槽位或数量不匹配");
            }
            if (RelicDice.isRing(id)) {
                if (RelicDice.owner(stack) == null) {
                    stack = stack.clone();
                    RelicDice.bindIfUnowned(stack, player);
                }
                if (!RelicDice.isOwnedBy(stack, player)) {
                    throw new IllegalArgumentException("遗物绑定给其他玩家");
                }
            }
            encoded = stack.serializeAsBytes();
        }

        var data = player.getPersistentDataContainer();
        var rings = data.get(EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        if (rings == null) {
            if (encoded == null) {
                return;
            }
            rings = data.getAdapterContext().newPersistentDataContainer();
        }
        String oldId = rings.get(position.idKey, PersistentDataType.STRING);
        if (RelicDice.isRing(id)) rings.set(position.ownerKey, PersistentDataType.STRING, RelicDice.owner(stack));
        else rings.remove(position.ownerKey);
        if (encoded == null) {
            rings.remove(position.itemKey);
            rings.remove(position.idKey);
        } else {
            rings.set(position.itemKey, PersistentDataType.BYTE_ARRAY, encoded);
            rings.set(position.idKey, PersistentDataType.STRING, id);
        }
        if (position == BaubleSlot.NECKLACE) {
            Brew brew = BrewItems.PENDANT.equals(id) ? BrewItems.brew(stack) : null;
            if (brew == null) rings.remove(NECKLACE_BREW);
            else rings.set(NECKLACE_BREW, PersistentDataType.STRING, brew.id());
        }
        if (position == BaubleSlot.HEAD) {
            FlugelTiara.onEquip(rings, FlugelTiara.ID.equals(id) ? stack : null);
        }
        if (position == BaubleSlot.BELT) {
            PlanestriderStride.onEquip(rings, PLANESTRIDER_BELT.equals(id) ? stack : null);
        }
        if (rings.isEmpty()) {
            data.remove(EQUIPMENT);
        } else {
            data.set(EQUIPMENT, PersistentDataType.TAG_CONTAINER, rings);
        }
        if (!java.util.Objects.equals(id, oldId)
                && (MINING_RING.equals(id) || WATER_RING.equals(id)
                || MINING_RING.equals(oldId) || WATER_RING.equals(oldId))) {
            MiningWaterRings.equipmentChanged(player, this);
        }
        switch (position) {
            case FIRST_RING, SECOND_RING -> {
                ReachRing.apply(player, slot, REACH_RING.equals(id));
                if (RelicDice.ODIN.equals(id) || RelicDice.ODIN.equals(oldId)) OdinRing.refresh(player, this);
                if (RelicDice.LOKI.equals(oldId) && !RelicDice.LOKI.equals(id)) loki.clearSelection(player);
            }
            case BELT -> {
                BeltAndPendantEffects.refreshBelt(player, id, this);
                cloudAmulets.equipmentChanged(player);
            }
            case NECKLACE -> {
                cloudAmulets.equipmentChanged(player);
                if (SNOWFLAKE_PENDANT.equals(oldId) && !SNOWFLAKE_PENDANT.equals(id)) snowflake.clear(player);
            }
        }
        BaubleMenu.refreshSlot(player, slot, stack);
    }

    public boolean hasEquipped(Player player, String id) {
        var rings = player.getPersistentDataContainer().get(EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        if (rings == null || id == null) {
            return false;
        }
        for (var position : BaubleSlot.ALL) {
            if (id.equals(rings.get(position.idKey, PersistentDataType.STRING))) {
                return true;
            }
        }
        return false;
    }

    public String equippedId(Player player, int slot) {
        var rings = player.getPersistentDataContainer().get(EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        return rings == null ? null : rings.get(BaubleSlot.ALL[slot].idKey, PersistentDataType.STRING);
    }

    public int ownedRingSlot(Player player, String id) {
        var rings = player.getPersistentDataContainer().get(EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        if (rings == null) return -1;
        String owner = player.getUniqueId().toString();
        for (int slot = 0; slot < 2; slot++) {
            var position = BaubleSlot.ALL[slot];
            if (id.equals(rings.get(position.idKey, PersistentDataType.STRING))
                    && owner.equals(rings.get(position.ownerKey, PersistentDataType.STRING))) return slot;
        }
        return -1;
    }

    // Resolve the effect without decompressing an ItemStack on every worn tick.
    Brew necklaceBrew(Player player) {
        var slots = player.getPersistentDataContainer().get(EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        String id = slots == null ? null : slots.get(NECKLACE_BREW, PersistentDataType.STRING);
        return id == null ? null : BotaniaRuntime.recipes().brews().get(id);
    }

    static boolean isRingId(String id) {
        return switch (id) {
            case CORRECTION_RING, PIXIE_RING, MINING_RING, WATER_RING, DODGE_RING, REACH_RING, AURA_RING, GREATER_AURA_RING, MAGNET_RING, GREATER_MAGNET_RING,
                    "botania:mana_ring", "botania:mana_ring_greater", RelicDice.ODIN, RelicDice.THOR, RelicDice.LOKI -> true;
            case null, default -> false;
        };
    }

    private static ItemStack read(PersistentDataContainer rings, BaubleSlot slot) {
        if (rings == null) {
            return null;
        }
        byte[] bytes = rings.get(slot.itemKey, PersistentDataType.BYTE_ARRAY);
        if (bytes == null) return null;
        var item = ItemStack.deserializeBytes(bytes);
        if (slot == BaubleSlot.BELT) PlanestriderStride.copyToItem(rings, item);
        if (slot == BaubleSlot.HEAD) FlugelTiara.copyToItem(rings, item);
        net.bailanya.cebotania.platform.PortableMana.refreshDisplay(item);
        return item;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (event.getKeepInventory()) {
            return;
        }
        var data = event.getEntity().getPersistentDataContainer();
        var rings = data.get(EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        if (rings == null) {
            return;
        }
        var equipped = new ArrayList<ItemStack>(BaubleSlot.ALL.length);
        for (var position : BaubleSlot.ALL) {
            var item = read(rings, position);
            if (item != null) {
                equipped.add(item);
            }
        }
        // 先完整读取再交换所有权，解码错误时保留原玩家数据。
        var drops = event.getDrops();
        var firstDrop = drops.size();
        drops.addAll(equipped);
        try {
            data.remove(EQUIPMENT);
        } catch (RuntimeException failure) {
            drops.subList(firstDrop, drops.size()).clear();
            throw failure;
        }
        MiningWaterRings.equipmentChanged(event.getEntity(), this);
        ReachRing.clear(event.getEntity());
        OdinRing.clear(event.getEntity());
        BeltAndPendantEffects.clear(event.getEntity());
    }
}
