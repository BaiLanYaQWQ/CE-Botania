package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.DodgeRing;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.function.Consumer;
import java.util.logging.Level;

final class MovementRingChecks {
    private static final String DODGE = "botania:dodge_ring";
    private static final String REACH = "botania:reach_ring";
    private static final NamespacedKey DODGE_COOLDOWN = new NamespacedKey("cebotania", "dodge_cooldown");

    private final JavaPlugin plugin;
    private final Consumer<String> done;
    private final BaubleEquipment equipment = new BaubleEquipment();
    private final DodgeRing dodge = new DodgeRing(equipment);

    private MovementRingChecks(JavaPlugin plugin, Consumer<String> done) {
        this.plugin = plugin;
        this.done = done;
    }

    static void run(JavaPlugin plugin, World world, Consumer<String> done) {
        var checks = new MovementRingChecks(plugin, done);
        checks.guard(() -> {
            checks.checkReach(world);
            checks.checkDodge(world);
        });
    }

    private void checkReach(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var reach = item(REACH);
        require(BaubleEquipment.isRing(reach), "Reach ring does not fit in the bauble slots");
        var blockRange = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        var entityRange = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        require(blockRange != null && entityRange != null, "Player interaction attributes are unavailable");
        double basalBlock = blockRange.getValue();
        double basalEntity = entityRange.getValue();
        var handle = handle(player);
        int x = 662;
        int y = world.getMaxHeight() - 20;
        int z = 662;
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, x + 0.5, y, z + 0.5);
        player.getInventory().setItem(0, reach);
        require(near(blockRange.getValue(), basalBlock) && !withinRange(handle, x + 7, y + 1, z),
                "An inventory reach ring changed survival block reach");

        equipment.set(player, 0, reach);
        require(near(blockRange.getValue(), basalBlock + 3.5) && near(entityRange.getValue(), basalEntity)
                        && withinRange(handle, x + 7, y + 1, z) && !withinRange(handle, x + 10, y + 1, z),
                "One equipped ring did not extend survival block range by 3.5 only");
        var tablet = item("botania:mana_tablet");
        require(PortableMana.setStored(tablet, 4), "Could not seed the reach fixture tablet");
        player.getInventory().setItemInOffHand(tablet);
        equipment.set(player, 1, reach.clone());
        require(near(blockRange.getValue(), basalBlock + 7) && near(entityRange.getValue(), basalEntity)
                        && withinRange(handle, x + 10, y + 1, z)
                        && PortableMana.stored(player.getInventory().getItemInOffHand()) == 4,
                "Two reach rings did not add independent block range or changed stored mana");

        equipment.set(player, 0, null);
        require(near(blockRange.getValue(), basalBlock + 3.5) && !withinRange(handle, x + 10, y + 1, z),
                "Removing one reach ring removed the wrong range bonus");
        equipment.set(player, 1, null);
        require(near(blockRange.getValue(), basalBlock) && near(entityRange.getValue(), basalEntity)
                        && !withinRange(handle, x + 7, y + 1, z),
                "Removing the last reach ring did not restore survival range");
        plugin.getLogger().info("CE_ACCEPT REACH_RING block_range=+3.5 stacking=2 entity_range=unchanged"
                + " native_survival_range=true zero_mana=true partial_mana_preserved=true unequipped=true");
    }

    private void checkDodge(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var ring = item(DODGE);
        require(BaubleEquipment.isRing(ring), "Dodge ring does not fit in the bauble slots");
        player.setExhaustion(0);
        player.getInventory().setItem(0, ring);
        setGrounded(player, true);
        tap(player, Direction.FORWARD, 1, () -> {
            expectStill(player, 0, "An unequipped dodge ring moved the player");
            equipment.set(player, 0, ring);
            player.getInventory().setItem(0, null);
            tap(player, Direction.LEFT, 5, () -> {
                expectStill(player, 0, "Two taps five ticks apart triggered a dodge");
                input(player, Direction.NONE);
                later(1, () -> {
                    input(player, Direction.LEFT);
                    expectDodge(player, 1.25, 0, 0.3, "Dodge with no portable mana");
                    require(cooldown(player) == 20, "Dodge cooldown did not start at 20 ticks");
                    checkCooldown(player);
                });
            });
        });
    }

    private void checkCooldown(Player player) throws ReflectiveOperationException {
        player.setVelocity(new Vector());
        tap(player, Direction.RIGHT, 1, () -> {
            expectStill(player, 0.3, "Dodge ignored the cooldown");
            var ring = equipment.get(player, 0);
            equipment.set(player, 0, null);
            player.getInventory().setItem(0, ring);
            tap(player, Direction.FORWARD, 1, () -> {
                expectStill(player, 0.3, "Unequipping a used dodge ring left dodge active");
                checkInventoryCooldown(player, 21);
            });
        });
    }

    private void checkInventoryCooldown(Player player, int remaining) throws ReflectiveOperationException {
        dodge.tick(player);
        if (remaining > 1) {
            later(1, () -> checkInventoryCooldown(player, remaining - 1));
            return;
        }
        var ring = player.getInventory().getItem(0);
        require(ring != null && storedCooldown(ring) == 20, "Unequipped dodge ring cooldown did not stay paused");
        equipment.set(player, 0, ring);
        player.getInventory().setItem(0, null);
        require(cooldown(player) == 20, "Dodge ring lost its cooldown when re-equipped");
        for (int tick = 0; tick < 19; tick++) {
            dodge.tick(player);
        }
        require(cooldown(player) == 1, "Worn cooldown did not count down once per tick");
        dodge.tick(player);
        require(cooldown(player) == 0, "Worn cooldown did not expire after 20 ticks");
        var tablet = item("botania:mana_tablet");
        require(PortableMana.setStored(tablet, 4), "Could not seed the dodge fixture tablet");
        player.getInventory().setItemInOffHand(tablet);
        tap(player, Direction.BACKWARD, 1, () -> {
            expectDodge(player, 0, -1.25, 0.6, "Dodge after the 20-tick cooldown");
            require(PortableMana.stored(player.getInventory().getItemInOffHand()) == 4,
                    "Dodge consumed mana from a partially charged tablet");
            checkGroundAndFlight(player.getWorld());
        });
    }

    private void checkGroundAndFlight(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        equipment.set(player, 0, item(DODGE));
        setGrounded(player, false);
        player.setExhaustion(0);
        tap(player, Direction.FORWARD, 1, () -> {
            expectStill(player, 0, "An airborne player dodged");
            setGrounded(player, true);
            player.setAllowFlight(true);
            player.setFlying(true);
            tap(player, Direction.LEFT, 1, () -> {
                expectStill(player, 0, "A flying player dodged");
                plugin.getLogger().info("CE_ACCEPT DODGE_RING native_double_tap=true window=<5"
                        + " speed=1.25 exhaustion=0.3 cooldown=20 grounded_only=true flying=false"
                        + " unequipped=true cooldown_pauses=true zero_mana=true partial_mana_preserved=true");
                done.accept(null);
            });
        });
    }

    private void tap(Player player, Direction direction, long delay, CheckedStep then)
            throws ReflectiveOperationException {
        input(player, Direction.NONE);
        input(player, direction);
        input(player, direction);
        input(player, Direction.NONE);
        later(delay, () -> {
            input(player, direction);
            then.run();
        });
    }

    private int cooldown(Player player) {
        var ring = equipment.get(player, 0);
        require(ring != null, "Dodge cooldown ring disappeared");
        return storedCooldown(ring);
    }

    private static int storedCooldown(ItemStack ring) {
        return ring.getPersistentDataContainer().getOrDefault(DODGE_COOLDOWN, PersistentDataType.INTEGER, 0);
    }

    private static boolean withinRange(Object handle, int x, int y, int z) throws ReflectiveOperationException {
        var pos = Class.forName("net.minecraft.core.BlockPos");
        var block = pos.getConstructor(int.class, int.class, int.class).newInstance(x, y, z);
        return Boolean.TRUE.equals(handle.getClass().getMethod("isWithinBlockInteractionRange", pos, double.class)
                .invoke(handle, block, 0.0));
    }

    static void jumpKey(Player player, boolean pressed) throws ReflectiveOperationException {
        input(player, pressed ? Direction.JUMP : Direction.NONE);
    }

    private static void input(Player player, Direction direction) throws ReflectiveOperationException {
        var inputType = Class.forName("net.minecraft.world.entity.player.Input");
        var nativeInput = inputType.getConstructor(boolean.class, boolean.class, boolean.class, boolean.class,
                        boolean.class, boolean.class, boolean.class)
                .newInstance(direction == Direction.FORWARD, direction == Direction.BACKWARD,
                        direction == Direction.LEFT, direction == Direction.RIGHT, direction == Direction.JUMP, false, false);
        var packetType = Class.forName("net.minecraft.network.protocol.game.ServerboundPlayerInputPacket");
        var packet = packetType.getConstructor(inputType).newInstance(nativeInput);
        var handle = handle(player);
        var connection = handle.getClass().getField("connection").get(handle);
        connection.getClass().getMethod("handlePlayerInput", packetType).invoke(connection, packet);
    }

    private static Object handle(Player player) throws ReflectiveOperationException {
        return player.getClass().getMethod("getHandle").invoke(player);
    }

    private static void setGrounded(Player player, boolean grounded) throws ReflectiveOperationException {
        var handle = handle(player);
        handle.getClass().getMethod("setOnGround", boolean.class).invoke(handle, grounded);
        player.setRotation(0f, 0f);
        handle.getClass().getMethod("setYHeadRot", float.class).invoke(handle, 0f);
        require(near(player.getYaw(), 0), "Could not set the native fixture yaw to zero");
    }

    private static void expectStill(Player player, double exhaustion, String message) {
        require(near(player.getVelocity().lengthSquared(), 0) && near(player.getExhaustion(), exhaustion), message);
    }

    private static void expectDodge(Player player, double x, double z, double exhaustion, String message) {
        Vector velocity = player.getVelocity();
        require(near(velocity.getX(), x) && near(velocity.getY(), 0) && near(velocity.getZ(), z)
                        && near(player.getExhaustion(), exhaustion),
                message + " had unexpected velocity or exhaustion: " + velocity + ", " + player.getExhaustion());
    }

    private static ItemStack item(String id) {
        var stack = BotaniaItems.create(id);
        require(stack != null && stack.getMaxStackSize() == 1, "Missing non-stackable item " + id);
        return stack;
    }

    private void later(long ticks, CheckedStep step) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(step), ticks);
    }

    private void guard(CheckedStep step) {
        try {
            step.run();
        } catch (Exception | LinkageError failure) {
            plugin.getLogger().log(Level.WARNING, "Movement ring check failed", failure);
            done.accept(failure.toString());
        }
    }

    private static boolean near(double value, double expected) {
        return Math.abs(value - expected) < 1.0E-5;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private enum Direction { NONE, FORWARD, BACKWARD, LEFT, RIGHT, JUMP }

    @FunctionalInterface
    private interface CheckedStep {
        void run() throws ReflectiveOperationException;
    }
}
