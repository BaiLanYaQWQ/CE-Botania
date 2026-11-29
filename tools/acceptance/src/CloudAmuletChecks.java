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
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static acceptance.BeltPendantChecks.menu;

final class CloudAmuletChecks {
    private final Player player;
    private final Object handle;
    private final Object connection;
    private final Object tickPacket;
    private final Method endTick;
    private final Method onGround;
    private final Method fall;
    private final BaubleEquipment equipment = new BaubleEquipment();

    private CloudAmuletChecks(World world) throws ReflectiveOperationException {
        player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        handle = player.getClass().getMethod("getHandle").invoke(player);
        connection = handle.getClass().getField("connection").get(handle);
        var tick = Class.forName("net.minecraft.network.protocol.game.ServerboundClientTickEndPacket");
        tickPacket = tick.getField("INSTANCE").get(null);
        endTick = connection.getClass().getMethod("handleClientTickEnd", tick);
        onGround = handle.getClass().getMethod("setOnGround", boolean.class);
        fall = handle.getClass().getMethod("doCheckFallDamage", double.class, double.class, double.class, boolean.class);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class).invoke(handle, 201.5, 84d, 201.5);
        BeltPendantChecks.clientLoaded(handle);
    }

    static String run(World world) throws ReflectiveOperationException {
        var floor = world.getBlockAt(201, 83, 201);
        floor.getChunk().load();
        var previous = floor.getBlockData();
        try {
            floor.setType(Material.STONE, false);
            var test = new CloudAmuletChecks(world);
            test.sequence(BaubleEquipment.CIRRUS_AMULET, 1);
            test.sequence(BaubleEquipment.NIMBUS_AMULET, 2);
            test.lastMana();
            var results = new ArrayList<String>();
            for (String amulet : List.of(BaubleEquipment.CIRRUS_AMULET, BaubleEquipment.NIMBUS_AMULET)) {
                int multiplier = amulet.equals(BaubleEquipment.CIRRUS_AMULET) ? 2 : 3;
                var damage = new ArrayList<Integer>();
                for (String belt : List.of(BaubleEquipment.TRAVEL_BELT, BaubleEquipment.GLOBETROTTER_BELT,
                        BaubleEquipment.PLANESTRIDER_BELT)) {
                    int buffer = belt.equals(BaubleEquipment.GLOBETROTTER_BELT) ? 4 : 2;
                    damage.add(test.stacking(amulet, multiplier, belt, buffer));
                }
                results.add(amulet.substring(8) + "=" + damage);
            }
            return "extra_jumps=1,2 exhaustion=.3 mana=0 ground_reset=true midair_swap=true fall_16 " + String.join(" ", results);
        } finally {
            floor.setBlockData(previous, false);
        }
    }

    private void equip(String id, int position) {
        player.getInventory().setItem(9, BotaniaItems.create(id));
        menu(player, 9);
        check(id.equals(equipment.equippedId(player, position)), "menu did not equip " + id);
    }

    private void tick(boolean jump) throws ReflectiveOperationException {
        MovementRingChecks.jumpKey(player, jump);
        endTick.invoke(connection, tickPacket);
    }

    private void airborne(boolean firstKeyDown) throws ReflectiveOperationException {
        onGround.invoke(handle, true);
        tick(firstKeyDown);
        onGround.invoke(handle, false);
        tick(firstKeyDown);
    }

    private void tap(boolean shouldJump) throws ReflectiveOperationException {
        tick(false);
        player.setVelocity(new Vector(.1, -.4, -.15));
        player.setFallDistance(5);
        float exhaustion = player.getExhaustion();
        tick(true);
        var velocity = player.getVelocity();
        double power = player.getAttribute(Attribute.JUMP_STRENGTH).getValue();
        near(velocity.getX(), .1, "sideways momentum");
        near(velocity.getZ(), -.15, "forwards momentum");
        near(velocity.getY(), shouldJump ? power : -.4, "air jump impulse");
        near(player.getFallDistance(), shouldJump ? 0 : 5, "fall distance after input");
        near(player.getExhaustion() - exhaustion, shouldJump ? .3 : 0, "exhaustion per extra jump");
    }

    private void sequence(String amulet, int allowed) throws ReflectiveOperationException {
        var tablet = BotaniaItems.create("botania:mana_tablet");
        check(PortableMana.setStored(tablet, 7), "test tablet");
        player.getInventory().setItemInOffHand(tablet);
        equip(amulet, 3);
        player.setExhaustion(0);
        airborne(true);
        tick(true);
        near(player.getExhaustion(), 0, "holding takeoff key spent a jump");
        for (int used = 0; used < allowed; used++) {
            tap(true);
            float exhaustion = player.getExhaustion();
            tick(true);
            near(player.getExhaustion(), exhaustion, "held key repeated a jump");
        }
        tap(false);
        check(PortableMana.stored(player.getInventory().getItemInOffHand()) == 7, "amulet consumed mana");
        check(PortableMana.setStored(tablet, 0), "drain tablet");
        player.getInventory().setItemInOffHand(tablet);
        airborne(false); // walking off a ledge counts as the initial ground jump
        tap(true);
        menu(player, 7);
        tap(false);
        equip(amulet, 3);
        for (int used = 1; used < allowed; used++) tap(true);
        tap(false); // re-equipping midair cannot refill the allowance
        check(PortableMana.stored(player.getInventory().getItemInOffHand()) == 0, "zero mana changed");
        menu(player, 7);
        onGround.invoke(handle, true);
        tick(false);
    }

    private void lastMana() throws ReflectiveOperationException {
        var tablet = BotaniaItems.create("botania:mana_tablet");
        check(PortableMana.setStored(tablet, 1), "one-point tablet");
        player.getInventory().setItemInOffHand(tablet);
        equip(BaubleEquipment.GLOBETROTTER_BELT, 2);
        equip(BaubleEquipment.NIMBUS_AMULET, 3);
        airborne(false);
        tap(true);
        near(player.getVelocity().getY(), .72, "powered sash in midair");
        check(PortableMana.stored(player.getInventory().getItemInOffHand()) == 1, "air jump spent last mana");

        onGround.invoke(handle, true);
        tick(false);
        BeltPendantChecks.forward(handle, true);
        player.setTicksLived(20);
        new BeltAndPendantEffects(equipment).tick(player);
        check(PortableMana.stored(player.getInventory().getItemInOffHand()) == 0, "belt did not exhaust tablet");
        airborne(false);
        tap(true);
        near(player.getVelocity().getY(), .42, "unpowered sash in midair");
        tap(true);
        tap(false);
        menu(player, 7, 1);
        onGround.invoke(handle, true);
        tick(false);
    }

    private int stacking(String amulet, int multiplier, String belt, int buffer) throws ReflectiveOperationException {
        equip(belt, 2);
        equip(amulet, 3);
        airborne(false);
        near(land(), 13 - buffer, "ordinary fall " + belt);
        airborne(false);
        tap(true); // even one Nimbus jump enables the full 3x buffer
        int damage = land();
        near(damage, 13 - buffer * multiplier, "amulet landing " + amulet + " / " + belt);
        airborne(false);
        near(land(), 13 - buffer, "bonus survived landing");
        airborne(false);
        tap(true);
        menu(player, 7);
        tap(false);
        near(land(), 13 - buffer, "bonus survived amulet removal");
        equip(amulet, 3);
        airborne(false);
        tap(true);
        menu(player, 1);
        near(land(), 13, "bonus survived belt removal");
        menu(player, 7);
        return damage;
    }

    private int land() throws ReflectiveOperationException {
        player.setHealth(20);
        player.setNoDamageTicks(0);
        player.setFallDistance(0);
        onGround.invoke(handle, true);
        fall.invoke(handle, 0d, -16d, 0d, true);
        double damage = 20 - player.getHealth();
        tick(false);
        near(damage, Math.rint(damage), "unexpected fractional damage");
        return (int) damage;
    }

    private static void near(double value, double expected, String label) {
        check(Math.abs(value - expected) < 1.0e-5, label + ": expected " + expected + ", got " + value);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new IllegalStateException("Cloud amulet: " + label);
    }
}
