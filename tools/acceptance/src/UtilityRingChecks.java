package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.MiningWaterRings;
import net.bailanya.cebotania.bauble.TemperanceStone;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.plugin.RegisteredListener;

import java.lang.reflect.Method;
import java.util.Arrays;

final class UtilityRingChecks {

    private UtilityRingChecks() {
    }

    static void run(World world) throws ReflectiveOperationException {
        var equipment = new BaubleEquipment();
        var rings = Arrays.stream(EntityPotionEffectEvent.getHandlerList().getRegisteredListeners())
                .map(RegisteredListener::getListener)
                .filter(MiningWaterRings.class::isInstance)
                .map(MiningWaterRings.class::cast)
                .findFirst().orElseThrow(() -> new IllegalStateException("Mining and water ring listener is missing"));
        checkMining(world, equipment, rings);
        checkWater(world, equipment, rings);
    }

    private static void checkMining(World world, BaubleEquipment equipment, MiningWaterRings rings)
            throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
        var handle = handle(player);
        handle.getClass().getMethod("setOnGround", boolean.class).invoke(handle, true);
        var ring = ring("botania:mining_ring");
        var stone = world.getBlockAt(700, world.getMaxHeight() - 24, 700);
        require(stone.isEmpty(), "Mining speed reference block is occupied");
        stone.setType(Material.STONE, false);
        try {
            float baseSpeed = stone.getBreakSpeed(player);
            require(baseSpeed > 0, "Native baseline stone mining speed is zero");
            setMana(player, 20);
            player.getInventory().setItem(5, ring);
            rings.tick(player);
            require(player.getPotionEffect(PotionEffectType.HASTE) == null
                            && near(stone.getBreakSpeed(player), baseSpeed) && mana(player) == 20,
                    "An unequipped mining ring changed mining speed or spent mana");
            player.getInventory().setItem(5, null);

            equipment.set(player, 0, ring);
            rings.tick(player);
            requireEffect(player, PotionEffectType.HASTE, 1, PotionEffect.INFINITE_DURATION);
            require(near(stone.getBreakSpeed(player), baseSpeed * 1.4f) && mana(player) == 20,
                    "Mining ring did not apply the vanilla Haste II speed or charged while idle");

            var swing = swingState(handle);
            var tickSwing = swing.getClass().getMethod("tick");
            advanceSwing(player, handle, swing, tickSwing, rings, 20);
            require(mana(player) == 15, "Mining ring did not spend exactly five mana on a native swing");
            finishSwing(player, swing, tickSwing, rings);
            require(mana(player) == 15, "Mining ring charged twice for one swing");

            equipment.set(player, 1, ring.clone());
            advanceSwing(player, handle, swing, tickSwing, rings, 15);
            require(mana(player) == 5, "Two mining rings did not each spend five mana on one swing");
            finishSwing(player, swing, tickSwing, rings);
            equipment.set(player, 0, null);
            rings.tick(player);
            requireEffect(player, PotionEffectType.HASTE, 1, PotionEffect.INFINITE_DURATION);
            equipment.set(player, 1, null);
            rings.tick(player);
            require(player.getPotionEffect(PotionEffectType.HASTE) == null && near(stone.getBreakSpeed(player), baseSpeed),
                    "Unequipping the last mining ring did not restore vanilla mining speed");

            setMana(player, 4);
            equipment.set(player, 0, ring);
            rings.tick(player);
            require(player.getPotionEffect(PotionEffectType.HASTE) == null && mana(player) == 4
                            && near(stone.getBreakSpeed(player), baseSpeed),
                    "Mining ring applied Haste or spent a partial balance without five mana");

            player.getInventory().setItem(5, tablet(1));
            rings.tick(player);
            requireEffect(player, PotionEffectType.HASTE, 1, PotionEffect.INFINITE_DURATION);
            advanceSwing(player, handle, swing, tickSwing, rings, 4);
            require(mana(player) == 0 && PortableMana.stored(player.getInventory().getItem(5)) == 0,
                    "The mining ring did not draw its exact cost across two mana sources");

            finishSwing(player, swing, tickSwing, rings);
            require(player.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 400, 2)),
                    "Could not apply independent Haste to the mining fixture");
            setMana(player, 5);
            rings.tick(player);
            equipment.set(player, 0, null);
            rings.tick(player);
            requireEffect(player, PotionEffectType.HASTE, 2, 400);
        } finally {
            stone.setType(Material.AIR, false);
        }
    }

    private static void advanceSwing(Player player, Object handle, Object swing, Method tickSwing,
                                     MiningWaterRings rings, long before) throws ReflectiveOperationException {
        player.swingMainHand();
        tickSwing.invoke(swing);
        rings.tick(player);
        require(mana(player) == before, "Mining ring charged before the native swing reached one quarter");
        tickSwing.invoke(swing);
        require(Float.valueOf(0.25f).equals(handle.getClass().getMethod("getSwingAnimation", float.class)
                        .invoke(handle, 1f)),
                "Haste II fixture did not reach one quarter of a native swing");
        rings.tick(player);
    }

    private static void finishSwing(Player player, Object swing, Method tickSwing, MiningWaterRings rings)
            throws ReflectiveOperationException {
        for (int time = 0; time < 6; time++) {
            tickSwing.invoke(swing);
            rings.tick(player);
        }
    }

    private static void checkWater(World world, BaubleEquipment equipment, MiningWaterRings rings)
            throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var ring = ring("botania:water_ring");
        int x = 700;
        int y = world.getMaxHeight() - 24;
        int z = 700;
        var base = world.getBlockAt(x, y, z);
        var top = world.getBlockAt(x, y + 1, z);
        require(base.isEmpty() && top.isEmpty(), "Water fixture blocks are occupied");
        base.setType(Material.WATER, false);
        top.setType(Material.WATER, false);
        try {
            checkWaterEffects(player, equipment, rings, ring, x, y, z);
            checkMixedRings(world, equipment, rings, x, y, z);
        } finally {
            top.setType(Material.AIR, false);
            base.setType(Material.AIR, false);
        }
    }

    private static void checkWaterEffects(Player player, BaubleEquipment equipment, MiningWaterRings rings,
                                          ItemStack ring, int x, int y, int z) throws ReflectiveOperationException {
        equipment.set(player, 0, ring);
        move(player, x + 3.5, y, z + 0.5, false);
        setMana(player, 8);
        rings.tick(player);
        requireNoWaterEffects(player);
        require(mana(player) == 8, "Water ring spent mana in dry air");

        move(player, x + 0.5, y, z + 0.5, true);
        setMana(player, 2);
        for (int time = 0; time < 65; time++) {
            rings.tick(player);
        }
        requireNoWaterEffects(player);
        require(mana(player) == 2, "Water ring spent an insufficient balance");

        equipment.set(player, 0, null);
        player.getInventory().setItem(5, ring);
        setMana(player, 8);
        rings.tick(player);
        requireNoWaterEffects(player);
        require(mana(player) == 8, "An unequipped water ring spent mana");
        player.getInventory().setItem(5, null);
        equipment.set(player, 0, ring);
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        require(mana(player) == 5, "Water ring did not spend exactly three mana on its first tick");
        equipment.set(player, 1, ring.clone());
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        require(mana(player) == 2, "Duplicate water rings spent more than three mana in one tick");

        rings.tick(player);
        requireWaterEffects(player, 60);
        var nativeEffectsTick = Class.forName("net.minecraft.world.entity.LivingEntity")
                .getDeclaredMethod("tickEffects");
        nativeEffectsTick.setAccessible(true);
        var handle = handle(player);
        for (int remaining = 59; remaining >= 1; remaining--) {
            if (remaining == 45) {
                move(player, x + 3.5, y, z + 0.5, false);
            } else if (remaining == 30) {
                equipment.set(player, 0, null);
                equipment.set(player, 1, null);
            } else if (remaining == 15) {
                move(player, x + 0.5, y, z + 0.5, true);
                equipment.set(player, 0, ring);
                equipment.set(player, 1, ring.clone());
            }
            nativeEffectsTick.invoke(handle);
            rings.tick(player);
            requireWaterEffects(player, remaining);
        }
        nativeEffectsTick.invoke(handle);
        rings.tick(player);
        requireNoWaterEffects(player);
        require(mana(player) == 2, "Water ring continued debiting during its grace period");

        setMana(player, 6);
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        move(player, x + 3.5, y, z + 0.5, false);
        rings.tick(player);
        requireNoWaterEffects(player);
        require(mana(player) == 3, "Leaving water continued to spend mana");
        move(player, x + 0.5, y, z + 0.5, true);
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        require(mana(player) == 0, "Water ring did not reactivate after re-entering water");

        setMana(player, 2);
        player.getInventory().setItem(5, tablet(1));
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        require(mana(player) == 0 && PortableMana.stored(player.getInventory().getItem(5)) == 0,
                "The water ring did not draw its exact cost across two mana sources");

        checkTemperance(player, rings, new BlockPos(x, y, z));
        equipment.set(player, 0, null);
        equipment.set(player, 1, null);
        rings.tick(player);
        requireNoWaterEffects(player);

        require(player.addPotionEffect(new PotionEffect(PotionEffectType.CONDUIT_POWER, 400, 1)),
                "Could not apply independent Conduit Power to the water fixture");
        setMana(player, 3);
        equipment.set(player, 0, ring);
        rings.tick(player);
        require(mana(player) == 0, "Independent Conduit Power bypassed the water ring's mana cost");
        equipment.set(player, 0, null);
        rings.tick(player);
        requireEffect(player, PotionEffectType.CONDUIT_POWER, 1, 400);
        require(player.getPotionEffect(PotionEffectType.DOLPHINS_GRACE) == null,
                "Removing the water ring left its Dolphin's Grace active");
    }

    private static void checkMixedRings(World world, BaubleEquipment equipment, MiningWaterRings rings,
                                        int x, int y, int z) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
        move(player, x + 0.5, y, z + 0.5, true);
        setMana(player, 8);
        equipment.set(player, 0, ring("botania:water_ring"));
        equipment.set(player, 1, ring("botania:mining_ring"));
        requireEffect(player, PotionEffectType.HASTE, 1, PotionEffect.INFINITE_DURATION);
        setMana(player, 5);
        var handle = handle(player);
        var swing = swingState(handle);
        var tickSwing = swing.getClass().getMethod("tick");
        player.swingMainHand();
        tickSwing.invoke(swing);
        tickSwing.invoke(swing);
        require(Float.valueOf(0.25f).equals(handle.getClass().getMethod("getSwingAnimation", float.class)
                        .invoke(handle, 1f)),
                "Mixed-ring fixture did not reach one quarter of a native swing");
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        require(mana(player) == 2 && player.getPotionEffect(PotionEffectType.HASTE) == null,
                "First-slot water ring did not spend three mana before the second-slot mining ring's exact check");
    }

    private static void checkTemperance(Player player, MiningWaterRings rings, BlockPos water)
            throws ReflectiveOperationException {
        var stone = BotaniaItems.create("botania:temperance_stone");
        require(stone != null, "Stone of Temperance fixture is unavailable");
        player.getInventory().setItemInMainHand(stone);
        setMana(player, 6);
        TabletChecks.clickAsPlayer(player, water);
        require(TemperanceStone.active(player), "The Stone of Temperance did not activate on right-click");
        rings.tick(player);
        requireEffect(player, PotionEffectType.CONDUIT_POWER, 0, PotionEffect.INFINITE_DURATION);
        require(player.getPotionEffect(PotionEffectType.DOLPHINS_GRACE) == null && mana(player) == 3,
                "Temperance changed Conduit Power or the water ring's mana cost");
        TabletChecks.clickAsPlayer(player, water);
        require(!TemperanceStone.active(player), "A second right-click did not deactivate Temperance");
        rings.tick(player);
        requireWaterEffects(player, PotionEffect.INFINITE_DURATION);
        require(mana(player) == 0, "The water ring did not pay for both effects after Temperance was disabled");
    }

    private static Object handle(Player player) throws ReflectiveOperationException {
        return player.getClass().getMethod("getHandle").invoke(player);
    }

    private static Object swingState(Object handle) throws ReflectiveOperationException {
        var field = Class.forName("net.minecraft.world.entity.LivingEntity").getDeclaredField("swingState");
        field.setAccessible(true);
        return field.get(handle);
    }

    private static void move(Player player, double x, double y, double z, boolean wet)
            throws ReflectiveOperationException {
        var handle = handle(player);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, x, y, z);
        var update = Class.forName("net.minecraft.world.entity.Entity").getDeclaredMethod("updateFluidInteraction");
        update.setAccessible(true);
        update.invoke(handle);
        require(player.isInWater() == wet, "Native player did not enter expected water state: " + wet);
    }

    private static ItemStack ring(String id) {
        var ring = BotaniaItems.create(id);
        require(ring != null && ring.getMaxStackSize() == 1 && BaubleEquipment.isRing(ring),
                "Missing non-stackable bauble " + id);
        return ring;
    }

    private static void setMana(Player player, long mana) {
        player.getInventory().setItemInOffHand(tablet(mana));
    }

    private static ItemStack tablet(long mana) {
        var tablet = BotaniaItems.create("botania:mana_tablet");
        require(tablet != null && PortableMana.setStored(tablet, mana), "Could not seed the fixture tablet");
        return tablet;
    }

    private static long mana(Player player) {
        return PortableMana.stored(player.getInventory().getItemInOffHand());
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1.0E-5F;
    }

    private static void requireWaterEffects(Player player, int duration) {
        requireEffect(player, PotionEffectType.CONDUIT_POWER, 0, duration);
        requireEffect(player, PotionEffectType.DOLPHINS_GRACE, 0, duration);
    }

    private static void requireNoWaterEffects(Player player) {
        require(player.getPotionEffect(PotionEffectType.CONDUIT_POWER) == null
                        && player.getPotionEffect(PotionEffectType.DOLPHINS_GRACE) == null,
                "Water ring left active effects while dry, unequipped or without a paid tick");
    }

    private static void requireEffect(Player player, PotionEffectType type, int amplifier, int duration) {
        var effect = player.getPotionEffect(type);
        require(effect != null && effect.getAmplifier() == amplifier && effect.getDuration() == duration,
                "Expected effect " + type + " amplifier " + amplifier + " duration " + duration + ", got " + effect);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
