package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BeltAndPendantEffects;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;

final class BeltPendantChecks {
    static void run(World world) throws Exception {
        var equipment = new BaubleEquipment();
        var effects = new BeltAndPendantEffects(equipment);
        var player = TabletChecks.createPlayer(world);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        upgrade(player, equipment, effects);
        belts(player, equipment, effects, handle);
        fire(player, effects, handle);
    }

    private static void upgrade(Player player, BaubleEquipment equipment, BeltAndPendantEffects effects)
            throws Exception {
        var inv = player.getInventory();
        try (var input = BeltPendantChecks.class.getResourceAsStream("/fixtures/v1.0.3-rings.pdc")) {
            player.getPersistentDataContainer().readFromBytes(input.readAllBytes());
        }
        var first = equipment.get(player, 0);
        var second = equipment.get(player, 1);
        check(PortableMana.stored(first) == 123456
                        && Component.text("old first").equals(first.getItemMeta().customName())
                        && BaubleEquipment.REACH_RING.equals(BotaniaItems.idOf(second))
                        && Component.text("old second").equals(second.getItemMeta().customName()),
                "old ring names and mana");
        byte[][] original = ringBytes(player);
        inv.setItem(9, item(BaubleEquipment.KNOCKBACK_BELT));
        inv.setItem(10, item(BaubleEquipment.FIRE_PENDANT));
        inv.setItem(11, item(BaubleEquipment.TRAVEL_BELT));
        menu(player, 9, 10, 11);
        check(BaubleEquipment.KNOCKBACK_BELT.equals(equipment.equippedId(player, 2))
                        && BaubleEquipment.FIRE_PENDANT.equals(equipment.equippedId(player, 3))
                        && inv.getItem(11) != null,
                "slot routing or occupied belt replaced");
        check(Arrays.deepEquals(original, ringBytes(player)), "old ring bytes overwritten");
        var restored = TabletChecks.createPlayer(player.getWorld());
        restored.getPersistentDataContainer().readFromBytes(player.getPersistentDataContainer().serializeToBytes());
        effects.refresh(restored);
        for (int slot = 0; slot < 4; slot++)
            check(equipment.get(player, slot).equals(equipment.get(restored, slot)), "reload slot " + slot);
        check(value(restored, Attribute.KNOCKBACK_RESISTANCE) == 1
                        && value(restored, Attribute.EXPLOSION_KNOCKBACK_RESISTANCE) == 1,
                "knockback protection after reload");
        var drops = new ArrayList<ItemStack>();
        var death = new PlayerDeathEvent(
                restored, DamageSource.builder(DamageType.GENERIC).build(), drops, 0, Component.empty(), false);
        death.setKeepInventory(true);
        equipment.onDeath(death);
        check(drops.isEmpty(), "keepInventory drops");
        for (int slot = 0; slot < 4; slot++) {
            check(equipment.get(player, slot).equals(equipment.get(restored, slot)), "keepInventory slot " + slot);
        }
        death.setKeepInventory(false);
        equipment.onDeath(death);
        check(drops.equals(java.util.List.of(
                      first, second, item(BaubleEquipment.KNOCKBACK_BELT), item(BaubleEquipment.FIRE_PENDANT)))
                        && equipment.get(restored, 3) == null && value(restored, Attribute.KNOCKBACK_RESISTANCE) == 0,
                "death drops and cleanup");
    }

    private static void belts(Player player, BaubleEquipment equipment, BeltAndPendantEffects effects, Object handle)
            throws Exception {
        player.setVelocity(new Vector());
        player.knockback(1, 1, 0);
        check(player.getVelocity().lengthSquared() == 0, "equipped girdle allowed knockback");
        menu(player, 1);
        player.knockback(1, 1, 0);
        check(player.getVelocity().lengthSquared() > 0, "girdle continued to resist knockback after removal");
        check(value(player, Attribute.KNOCKBACK_RESISTANCE) == 0
                        && value(player, Attribute.EXPLOSION_KNOCKBACK_RESISTANCE) == 0,
                "girdle removal");
        menu(player, 11);
        double step = player.getAttribute(Attribute.STEP_HEIGHT).getBaseValue();
        double jump = player.getAttribute(Attribute.JUMP_STRENGTH).getBaseValue();
        double fall = player.getAttribute(Attribute.SAFE_FALL_DISTANCE).getBaseValue();
        check(near(value(player, Attribute.STEP_HEIGHT), step + .65)
                        && near(value(player, Attribute.JUMP_STRENGTH), jump + .2)
                        && near(value(player, Attribute.SAFE_FALL_DISTANCE), fall + 2),
                "powered sash");
        player.setGameMode(GameMode.SURVIVAL);
        player.setRotation(0f, 0f);
        handle.getClass().getMethod("setOnGround", boolean.class).invoke(handle, true);
        player.setVelocity(new Vector());
        handle.getClass().getMethod("jumpFromGround").invoke(handle);
        check(near(player.getVelocity().getY(), jump + .2), "native jump height");
        handle.getClass().getMethod("setOnGround", boolean.class).invoke(handle, true);
        player.setVelocity(new Vector());
        player.setTicksLived(20);
        effects.tick(player);
        check(PortableMana.stored(equipment.get(player, 0)) == 123456, "idle mana drain");
        forward(handle, true);
        player.setTicksLived(21);
        effects.tick(player);
        check(near(player.getVelocity().getZ(), .035) && PortableMana.stored(equipment.get(player, 0)) == 123456,
                "forward acceleration without debit");
        player.setTicksLived(30);
        effects.tick(player);
        check(near(player.getVelocity().getZ(), .07) && PortableMana.stored(equipment.get(player, 0)) == 123455,
                "movement debit");
        player.setSneaking(true);
        effects.tick(player);
        check(near(value(player, Attribute.STEP_HEIGHT), step), "sneaking step height");
        player.setSneaking(false);
        equipment.set(player, 0, null);
        player.setVelocity(new Vector());
        effects.tick(player);
        check(near(value(player, Attribute.JUMP_STRENGTH), jump) && near(value(player, Attribute.STEP_HEIGHT), step)
                        && near(value(player, Attribute.SAFE_FALL_DISTANCE), fall + 2)
                        && player.getVelocity().lengthSquared() == 0,
                "unpowered sash");
        menu(player, 1);
        check(near(value(player, Attribute.SAFE_FALL_DISTANCE), fall), "sash removal");
    }

    private static void fire(Player player, BeltAndPendantEffects effects, Object handle) throws Exception {
        clientLoaded(handle);
        var block = player.getWorld().getBlockAt(183, 84, 188);
        block.getChunk().load();
        var before = block.getBlockData();
        try {
            block.setType(Material.LAVA, false);
            handle.getClass()
                    .getMethod("setPos", double.class, double.class, double.class)
                    .invoke(handle, 183.5, 84.0, 188.5);
            var fluid = Class.forName("net.minecraft.world.entity.Entity").getDeclaredMethod("updateFluidInteraction");
            fluid.setAccessible(true);
            handle.getClass().getMethod("baseTick").invoke(handle);
            fluid.invoke(handle);
            check((boolean) handle.getClass().getMethod("isInLava").invoke(handle), "lava fixture");
            checkFireDamage(player, effects, handle, true, false);
            menu(player, 7);
            player.getInventory().setItem(9, item(BaubleEquipment.CRIMSON_PENDANT));
            menu(player, 9);
            checkFireDamage(player, effects, handle, true, true);
            menu(player, 7);
            checkFireDamage(player, effects, handle, false, false);
        } finally {
            block.setBlockData(before, false);
        }
    }

    static void clientLoaded(Object handle) throws ReflectiveOperationException {
        var connection = handle.getClass().getField("connection").get(handle);
        var loaded = Class.forName("net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket");
        connection.getClass()
                .getMethod("handleAcceptPlayerLoad", loaded)
                .invoke(connection, loaded.getConstructor().newInstance());
    }

    private static void checkFireDamage(Player player, BeltAndPendantEffects effects, Object handle,
            boolean extinguishes, boolean fireproof) throws ReflectiveOperationException {
        player.setHealth(20);
        player.setNoDamageTicks(0);
        player.setFireTicks(0);
        handle.getClass().getMethod("lavaIgnite").invoke(handle);
        check(player.getFireTicks() > 0, "lava ignition");
        effects.tick(player);
        check((player.getFireTicks() <= 0) == extinguishes, "extinguish on tick");
        handle.getClass().getMethod("lavaHurt").invoke(handle);
        check(player.getHealth() == (fireproof ? 20 : 16), "native lava damage, hp=" + player.getHealth());
        player.setNoDamageTicks(0);
        player.setHealth(20);
        player.damage(1, DamageSource.builder(DamageType.IN_FIRE).build());
        check(player.getHealth() == (fireproof ? 20 : 19), "direct fire damage");
        player.setNoDamageTicks(0);
        double health = player.getHealth();
        player.damage(1, DamageSource.builder(DamageType.CACTUS).build());
        check(player.getHealth() < health, "non-fire damage");
    }

    private static byte[][] ringBytes(Player player) {
        var pdc = player.getPersistentDataContainer().get(
                new NamespacedKey("cebotania", "bauble_rings"), PersistentDataType.TAG_CONTAINER);
        return new byte[][] {pdc.get(new NamespacedKey("cebotania", "ring_0"), PersistentDataType.BYTE_ARRAY),
                pdc.get(new NamespacedKey("cebotania", "ring_1"), PersistentDataType.BYTE_ARRAY)};
    }

    static void forward(Object handle, boolean pressed) throws ReflectiveOperationException {
        var input = Class.forName("net.minecraft.world.entity.player.Input");
        var keys = input.getConstructor(boolean.class, boolean.class, boolean.class, boolean.class, boolean.class,
                                boolean.class, boolean.class)
                           .newInstance(pressed, false, false, false, false, false, false);
        handle.getClass().getMethod("setLastClientInput", input).invoke(handle, keys);
    }

    static void menu(Player p, int... slots) {
        check(Bukkit.dispatchCommand(p, "baubles"), "open menu");
        for (int slot : slots) {
            var click = new InventoryClickEvent(p.getOpenInventory(), InventoryType.SlotType.CONTAINER, slot,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            click.callEvent();
            check(click.isCancelled(), "click " + slot);
        }
        p.closeInventory();
    }

    private static ItemStack item(String id) {
        return BotaniaItems.create(id);
    }
    private static double value(Player p, Attribute a) {
        return p.getAttribute(a).getValue();
    }
    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-5;
    }
    private static void check(boolean yes, String reason) {
        if (!yes)
            throw new IllegalStateException("Belt/pendant check failed: " + reason);
    }
}
