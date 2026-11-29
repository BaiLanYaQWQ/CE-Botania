package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BeltAndPendantEffects;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Locale;

import static acceptance.BeltPendantChecks.forward;
import static acceptance.BeltPendantChecks.menu;
import static net.bailanya.cebotania.bauble.BaubleEquipment.GLOBETROTTER_BELT;
import static net.bailanya.cebotania.bauble.BaubleEquipment.PLANESTRIDER_BELT;
import static net.bailanya.cebotania.bauble.BaubleEquipment.TRAVEL_BELT;

final class TravelSashChecks {
    private final Player player;
    private final Object handle;
    private final BaubleEquipment equipment = new BaubleEquipment();
    private final BeltAndPendantEffects effects = new BeltAndPendantEffects(equipment);

    private TravelSashChecks(World world) throws ReflectiveOperationException {
        player = TabletChecks.createPlayer(world);
        handle = player.getClass().getMethod("getHandle").invoke(player);
        world.getChunkAt(12, 12).load();
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, 198.5, 84d, 198.5);
        player.setGameMode(GameMode.SURVIVAL);
        player.setRotation(0, 0);
        BeltPendantChecks.clientLoaded(handle);
        forward(handle, true);
    }

    static String run(World world) throws ReflectiveOperationException {
        var test = new TravelSashChecks(world);
        var results = new ArrayList<String>();
        test.compare(results, TRAVEL_BELT, .035, .2, 2);
        test.compare(results, GLOBETROTTER_BELT, .085, .3, 4);
        test.compare(results, PLANESTRIDER_BELT, 0, .2, 2);
        test.stride();
        return String.join(" ", results) + " stride_cap=.25 stop_threshold=.001 swap=ok mana=ok";
    }

    private void equip(ItemStack sash) {
        player.getInventory().setItem(9, sash);
        menu(player, 9);
        check(BotaniaItems.idOf(sash).equals(equipment.equippedId(player, 2)), "belt menu");
    }

    private void charge(int amount) {
        var tablet = BotaniaItems.create("botania:mana_tablet");
        check(PortableMana.setStored(tablet, amount), "tablet charge");
        player.getInventory().setItemInOffHand(tablet);
    }

    private long mana() {
        return PortableMana.stored(player.getInventory().getItemInOffHand());
    }

    private void ground(boolean grounded) throws ReflectiveOperationException {
        handle.getClass().getMethod("setOnGround", boolean.class).invoke(handle, grounded);
    }

    private double impulse(int age) {
        player.setVelocity(new Vector());
        player.setTicksLived(age);
        effects.tick(player);
        return player.getVelocity().getZ();
    }

    private void compare(ArrayList<String> results, String id, double speed, double jump, int buffer)
            throws ReflectiveOperationException {
        charge(1);
        equip(BotaniaItems.create(id));
        double jumpBase = player.getAttribute(Attribute.JUMP_STRENGTH).getBaseValue();
        double stepBase = player.getAttribute(Attribute.STEP_HEIGHT).getBaseValue();
        ground(true);
        near(impulse(29), speed, id + " starting speed");
        // Move the native entity through the test world using that tick's forward impulse.
        double before = player.getZ();
        var mover = Class.forName("net.minecraft.world.entity.MoverType");
        var velocity = handle.getClass().getMethod("getDeltaMovement").invoke(handle);
        handle.getClass().getMethod("move", mover, velocity.getClass()).invoke(handle, mover.getField("SELF").get(null), velocity);
        double distance = player.getZ() - before;
        near(distance, speed, id + " forward displacement");
        check(mana() == 1, "out-of-cadence movement consumed mana");
        ground(true);
        player.setVelocity(new Vector());
        handle.getClass().getMethod("jumpFromGround").invoke(handle);
        double jumpVelocity = player.getVelocity().getY();
        near(jumpVelocity - jumpBase, jump, id + " jump");
        int damage = fallDamage();
        check(damage == 6 - buffer, id + " 9-block fall " + damage);
        ground(true);
        near(impulse(30), id.equals(PLANESTRIDER_BELT) ? .00035 : speed, "last mana impulse");
        check(mana() == 0, "movement must spend exactly one mana");
        near(impulse(31), 0, "empty tablet still accelerates");
        near(player.getAttribute(Attribute.JUMP_STRENGTH).getValue(), jumpBase, "jump persisted without mana");
        near(player.getAttribute(Attribute.STEP_HEIGHT).getValue(), stepBase, "step persisted without mana");
        check(fallDamage() == damage, "fall buffer needs mana");
        menu(player, 1);
        check(equipment.get(player, 2) == null && fallDamage() == 6, "removal did not restore fall damage");
        results.add(String.format(Locale.ROOT, "%s=%.3f/%.2f/%d", id.substring(8), distance, jumpVelocity, damage));
    }

    private int fallDamage() throws ReflectiveOperationException {
        player.setNoDamageTicks(0);
        player.setHealth(20);
        var sources = handle.getClass().getMethod("damageSources").invoke(handle);
        var fall = sources.getClass().getMethod("fall").invoke(sources);
        handle.getClass().getMethod("causeFallDamage", double.class, float.class, fall.getClass())
                .invoke(handle, 9d, 1f, fall);
        double damage = 20 - player.getHealth();
        check(damage == Math.rint(damage), "unexpected fractional fall damage: " + damage);
        return (int) damage;
    }

    private void stride() throws ReflectiveOperationException {
        charge(80);
        equip(BotaniaItems.create(PLANESTRIDER_BELT));
        ground(true);
        float expected = 0;
        for (int tick = 1; tick <= 720; tick++) {
            near(impulse(tick), expected, "ramp tick " + tick);
            expected = Math.min(.25f, expected + .00035f);
        }
        check(mana() == 8, "720 forward ticks should consume 72 mana");
        near(impulse(721), .25, "capped impulse");

        // Releasing forward while coasting retains speed. A stationary powered tick clears it.
        forward(handle, false);
        moveY(.002);
        near(impulse(730), 0, "coasting applied impulse");
        forward(handle, true);
        near(impulse(731), .25, "coasting lost charge");
        forward(handle, false);
        moveY(.0009);
        impulse(740);
        forward(handle, true);
        near(impulse(741), 0, "stationary threshold");
        near(impulse(742), .00035, "restart from rest");
        check(mana() == 8, "idle mana debit");

        // Move the charged item through the GUI, try a fresh copy, then reload the saved stack.
        int destination = player.getInventory().firstEmpty();
        menu(player, 1);
        var saved = player.getInventory().getItem(destination);
        check(PLANESTRIDER_BELT.equals(BotaniaItems.idOf(saved)), "removed item");
        byte[] bytes = saved.serializeAsBytes();
        player.getInventory().setItem(destination, null);
        equip(BotaniaItems.create(PLANESTRIDER_BELT));
        near(impulse(743), 0, "fresh belt inherited momentum");
        menu(player, 1);
        equip(ItemStack.deserializeBytes(bytes));
        near(impulse(744), .00070, "same sash lost its stored speed");

        charge(1);
        near(impulse(750), .00105, "last mana");
        near(impulse(751), 0, "unpowered movement");
        forward(handle, false);
        impulse(752);
        charge(1);
        forward(handle, true);
        near(impulse(753), .0014, "unpowered ticks changed stored speed");
        ground(false);
        moveY(.02);
        near(impulse(760), 0, "airborne acceleration");
        ground(true);
        near(impulse(761), .00175, "airborne movement lost stride");
        check(mana() == 1, "airborne mana debit");
        var water = player.getLocation().getBlock();
        var previous = water.getBlockData();
        try {
            water.setType(Material.WATER, false);
            UtilityRingChecks.move(player, water.getX() + .5, water.getY(), water.getZ() + .5, true);
            ground(true);
            near(impulse(770), 0, "water acceleration");
            check(mana() == 1, "water mana debit");
        } finally {
            water.setBlockData(previous, false);
        }
        UtilityRingChecks.move(player, water.getX() + .5, water.getY() + 2, water.getZ() + .5, false);
        player.setAllowFlight(true);
        player.setFlying(true);
        ground(false);
        near(impulse(780), .00210, "flight should accelerate using existing stride");
        check(mana() == 0, "flight mana debit");
        player.setFlying(false);
        player.setAllowFlight(false);
        menu(player, 1);
    }

    private void moveY(double distance) throws ReflectiveOperationException {
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, player.getX(), player.getY() + distance, player.getZ());
    }

    private static void near(double actual, double expected, String label) {
        check(Math.abs(actual - expected) < .000001, label + " expected " + expected + ", got " + actual);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Travel sash: " + message);
    }
}
