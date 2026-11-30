package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.TemperanceStone;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.bailanya.cebotania.relic.RelicBlockActions;
import net.bailanya.cebotania.relic.RelicDice;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.function.Consumer;

public final class TerraShatterer implements Listener {
    public static final String ID = "botania:terra_pick";
    public static final long CAPACITY = Integer.MAX_VALUE;
    private static final NamespacedKey ACTIVE = new NamespacedKey("cebotania", "terra_pick_active");
    private static final int[] THRESHOLDS = {0, 10_000, 1_000_000, 10_000_000, 100_000_000, 1_000_000_000};
    private static final String[] RANKS = {"D", "C", "B", "A", "S", "SS"};
    private final BaubleEquipment equipment;

    public TerraShatterer(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    public static boolean isShatterer(ItemStack item) {
        return ID.equals(BotaniaItems.idOf(item));
    }

    public static int rank(long stored) {
        for (int i = THRESHOLDS.length - 1; i > 0; i--) {
            if (stored >= THRESHOLDS[i]) return i;
        }
        return 0;
    }

    public static String rankName(long stored) {
        return RANKS[rank(stored)];
    }

    private static boolean active(ItemStack stack) {
        return stack.getPersistentDataContainer().has(ACTIVE, PersistentDataType.BYTE);
    }

    private static void setActive(ItemStack stack, boolean enabled) {
        stack.editPersistentDataContainer(data -> {
            if (enabled) data.set(ACTIVE, PersistentDataType.BYTE, (byte) 1);
            else data.remove(ACTIVE);
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void toggle(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (hand == null || !player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
                || event.useItemInHand() == Event.Result.DENY || !isShatterer(event.getItem())
                || (event.getAction() == Action.RIGHT_CLICK_BLOCK && hand == EquipmentSlot.HAND
                    && !player.getInventory().getItemInOffHand().isEmpty())) return;
        ItemStack stack = player.getInventory().getItem(hand);
        if (rank(PortableMana.stored(stack)) == 0) return;
        boolean enabled = !active(stack);
        setActive(stack, enabled);
        player.getInventory().setItem(hand, stack);
        event.setCancelled(true);
        player.sendActionBar(Component.translatable("botania.item.terra_pick").appendSpace()
                .append(Component.translatable(enabled ? "options.on" : "options.off")));
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, enabled ? 1.3f : 0.8f);
    }

    @EventHandler(ignoreCancelled = true)
    public void dropped(ItemSpawnEvent event) {
        if (isShatterer(event.getEntity().getItemStack())) event.getEntity().setUnlimitedLifetime(true);
    }

    public void tick(Player player) {
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR || RelicBlockActions.isSwinging(player)) return;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack == null || stack.getType() != org.bukkit.Material.IRON_PICKAXE
                    || !active(stack) || !isShatterer(stack)) continue;
            long mana = PortableMana.stored(stack);
            int rank = rank(mana);
            if (rank > 0) PortableMana.setStored(stack, mana - rank);
            if (rank(mana - rank) == 0) setActive(stack, false);
            inventory.setItem(slot, stack);
        }
    }

    public void expand(Player player, ItemStack tool, Block center, BlockFace face, Consumer<Block> targets) {
        int rank = rank(PortableMana.stored(tool));
        if (rank == 0 || !active(tool)) return;
        boolean thor = equipment.ownedRingSlot(player, RelicDice.THOR) >= 0;
        int effective = rank + (thor ? 1 : 0);
        if (effective > 2 && TemperanceStone.active(player)) effective = 2;
        int radius = effective - 1;
        int x = thor || face.getModX() == 0 ? radius : 0;
        int z = thor || face.getModZ() == 0 ? radius : 0;
        boolean vertical = thor || face.getModY() == 0;
        int bottom = vertical ? -1 : 0;
        int top = vertical ? Math.max(1, radius) * 2 - 1 : 0;
        for (int dx = -x; dx <= x; dx++) {
            for (int dy = bottom; dy <= top; dy++) {
                for (int dz = -z; dz <= z; dz++) {
                    if (dx != 0 || dy != 0 || dz != 0) targets.accept(center.getRelative(dx, dy, dz));
                }
            }
        }
    }

    static boolean canMine(Block block, ItemStack tool) {
        var type = block.getType();
        return !type.isAir() && type.getHardness() >= 0 && block.isPreferredTool(tool)
                && (Tag.MINEABLE_PICKAXE.isTagged(type) || Tag.MINEABLE_SHOVEL.isTagged(type)
                    || Tag.MINEABLE_HOE.isTagged(type) || block.getDestroySpeed(tool, false) > 1.0F);
    }
}
