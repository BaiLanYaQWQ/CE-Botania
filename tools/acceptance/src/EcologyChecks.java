package acceptance;

import net.bailanya.cebotania.block.*;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.*;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static acceptance.DeviceChecks.*;

final class EcologyChecks {
    private final JavaPlugin plugin;
    private final World world;
    private final Location base;
    private final Runnable next;
    private final Consumer<String> fail;
    private Player bot;
    private ForestEyeController eye;
    private EnderOverseerController overseer;
    private LifeImbuerController claw;
    private Block wire, output, cage;
    private int before;

    private EcologyChecks(JavaPlugin plugin, World world, Runnable next, Consumer<String> fail) {
        this.plugin = plugin;
        this.world = world;
        this.next = next;
        this.fail = fail;
        base = new Location(world, 952, world.getMaxHeight() - 36, 952);
    }

    static void run(JavaPlugin plugin, World world, Runnable next, Consumer<String> fail) {
        var test = new EcologyChecks(plugin, world, next, fail);
        for (int x = 58; x <= 60; x++) for (int z = 58; z <= 64; z++) world.setChunkForceLoaded(x, z, true);
        test.later(6, test::start);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Ecology: " + reason);
    }

    private interface Step { void run() throws Exception; }

    private void later(int delay, Step action) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try { action.run(); }
            catch (Throwable t) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Ecology checks", t);
                fail.accept(t.toString());
            }
        }, delay);
    }

    private Location at(int x, int y, int z) { return base.clone().add(x, y, z); }
    private Block block(int x, int y, int z) { return at(x,y,z).getBlock(); }

    private <T extends Mob> T spawn(int x, int z, Class<T> type) {
        return world.spawn(at(x,0,z).add(.5,0,.5), type, false, mob -> {
            mob.setAI(false);
            mob.setGravity(false);
            mob.setRemoveWhenFarAway(false);
            if (mob instanceof Animals animal) animal.setAdult();
        });
    }

    static void verifyUpgrade(JavaPlugin plugin, Location origin) throws Exception {
        for (int i = 0; i < 3; i++) AutomationChecks.restored(origin.clone().add(i*2,0,0), DrumController.class);
        var eye = AutomationChecks.restored(origin.clone().add(6,0,0), ForestEyeController.class);
        AutomationChecks.restored(origin.clone().add(8,0,0), EnderOverseerController.class);
        var claw = AutomationChecks.restored(origin.clone().add(10,0,0), LifeImbuerController.class);
        var marker = origin.getWorld().getWorldFolder().toPath().resolve("ecology.saved");
        if (java.nio.file.Files.notExists(marker)) {
            check(claw.mana() == 0 && claw.insert(231) == 231, "legacy imbuer");
            var dispenser = origin.clone().add(6,0,1).getBlock();
            dispenser.setType(Material.DISPENSER);
            var facing = (Directional)dispenser.getBlockData();
            facing.setFacing(BlockFace.NORTH);
            dispenser.setBlockData(facing);
            var event = new BlockDispenseEvent(dispenser, BotaniaItems.create(BotaniaItems.WAND), new Vector());
            event.callEvent();
            check(event.isCancelled(), "legacy eye");
            dispenser.setType(Material.AIR);
            java.nio.file.Files.createFile(marker);
        }
        var tag = new net.momirealms.craftengine.libraries.nbt.CompoundTag();
        eye.saveCustomData(tag);
        check("ADULTS".equals(tag.getCompound("cebotania:forest_eye").getString("mode", "")) && claw.mana() == 231,
                "restore eye / imbuer");
        plugin.getLogger().info("CE_ACCEPT ECOLOGY_SAVE devices=6 eye=ADULTS mana=231");
    }

    private void clearMobs() {
        world.getNearbyEntities(base, 20, 8, 20, e -> e instanceof Mob || e instanceof Item).forEach(Entity::remove);
    }

    private long count(Material material) {
        return world.getNearbyEntitiesByType(Item.class, base, 20).stream().map(Item::getItemStack)
                .filter(stack -> stack.getType() == material).mapToInt(ItemStack::getAmount).sum();
    }

    private void start() throws Exception {
        var mute = at(-6, 0, 0);
        block(-6, -1, 0).setType(Material.DIRT);
        place(mute, "bergamute", FlowerController.class).serverTick();
        place(base, "drum_wild", DrumController.class);
        for (int x : new int[]{-2,-1,12,13}) {
            block(x,-1,0).setType(Material.DIRT);
            block(x,0,0).setType(Material.DANDELION);
        }
        block(12,2,2).setType(Material.DIRT);
        block(12,3,2).setType(Material.POPPY);
        block(12,3,3).setType(Material.DIRT);
        block(12,4,3).setType(Material.POPPY);
        block(3,-1,0).setType(Material.DIRT);
        check(CraftEngineBlocks.place(at(3,0,0), Key.of("botania:red_mystical_flower"), false), "mystical flower");
        var preview = spreader(at(0,0,3), "mana_spreader");
        preview.insert(160);
        preview.serverTick();
        check(preview.mana() == 160 && !block(12,0,0).isEmpty(), "preview triggered drum");
        removeSpreader(at(0,0,3));
        burst(base);
        check(!block(-2,0,0).isEmpty() && block(-1,0,0).isEmpty(), "bergamute 4/5");
        check(block(12,0,0).isEmpty() && !block(13,0,0).isEmpty()
                && block(12,3,2).isEmpty() && !block(12,4,3).isEmpty(), "wild 12/13 and 3/4");
        check(block(3,0,0).isEmpty() && dropCount(at(3,0,0), "botania:red_mystical_flower") == 1, "mystical drop");
        block(-6,-1,0).setType(Material.REDSTONE_BLOCK);
        burst(base);
        check(block(-2,0,0).isEmpty(), "bergamute powered");
        CraftEngineBlocks.remove(mute.getBlock(), false);
        for (int x = 1; x <= 9; x++) for (int z = 1; z <= 4; z++) {
            block(x,-1,z).setType(Material.DIRT);
            block(x,0,z).setType(Material.SHORT_GRASS);
        }
        burst(base);
        int grass = 0;
        for (int x = 1; x <= 9; x++) for (int z = 1; z <= 4; z++) if (!block(x,0,z).isEmpty()) grass++;
        check(grass == 4, "wild limit, remaining " + grass);
        CraftEngineBlocks.remove(base.getBlock(), false);
        place(base, "drum_canopy", DrumController.class);
        for (int x : new int[]{9,10}) for (int y : new int[]{7,8}) block(x,y,0).setType(Material.OAK_LEAVES, false);
        burst(base);
        check(block(9,7,0).isEmpty() && !block(9,8,0).isEmpty() && !block(10,7,0).isEmpty(), "canopy range");
        for (int x = 1; x <= 9; x++) for (int z = 1; z <= 6; z++) block(x,5,z).setType(Material.OAK_LEAVES, false);
        burst(base);
        int leaves = 0;
        for (int x = 1; x <= 9; x++) for (int z = 1; z <= 6; z++) if (!block(x,5,z).isEmpty()) leaves++;
        check(leaves == 6, "canopy limit, remaining " + leaves);
        CraftEngineBlocks.remove(base.getBlock(), false);
        clearMobs();
        gathering();
        setupEyes();
        setupCage();
        later(5, this::checkInitial);
    }

    private void gathering() throws Exception {
        place(base, "drum_gathering", DrumController.class);
        var sheep = new ArrayList<Sheep>();
        for (int i = 1; i <= 6; i++) sheep.add(spawn(i, -2, Sheep.class));
        var cow = spawn(-3,3,Cow.class);
        world.dropItem(cow.getLocation(), ItemStack.of(Material.BUCKET, 2));
        var brown = spawn(-3, -3, MushroomCow.class);
        brown.setVariant(MushroomCow.Variant.BROWN);
        brown.addEffectToNextStew(PotionEffectType.SPEED.createEffect(80, 0), true);
        world.dropItem(brown.getLocation(), ItemStack.of(Material.BOWL, 3));
        var outside = spawn(11, 0, Chicken.class);
        var hen = spawn(10, 0, Chicken.class);
        var hen2 = spawn(-2, 0, Chicken.class);
        var armadillo = spawn(-3, 1, Armadillo.class);
        var nativeMob = armadillo.getClass().getMethod("getHandle").invoke(armadillo);
        var timer = nativeMob.getClass().getField("scuteTime");
        timer.setInt(nativeMob, 1200);
        outside.setEggLayTime(1500);
        hen.setEggLayTime(1500);
        hen2.setEggLayTime(199);
        burst(base);
        check(timer.getInt(nativeMob) == 580, "scute timer");
        check(sheep.stream().filter(Sheep::isSheared).count() == 5, "shearing limit");
        check(brown.isValid() && !brown.hasEffectsForNextStew() && count(Material.SUSPICIOUS_STEW) == 1
                && count(Material.MUSHROOM_STEW) == 2 && count(Material.MILK_BUCKET) == 2
                && count(Material.BUCKET) == 0 && count(Material.BOWL) == 0, "drum containers");
        check(hen.getEggLayTime() == 750 && hen2.getEggLayTime() == 1 && outside.getEggLayTime() == 1500, "egg timers");
        plugin.getLogger().info("CE_ACCEPT DRUMS wild=12x3:32 canopy=9x7:48 mute=4,powered gathering=10 sheep=5 milk=2 stew=2+1 eggs=750,1 scute=580");
        CraftEngineBlocks.remove(base.getBlock(), false);
        clearMobs();
    }

    private void setupEyes() {
        eye = place(base, "forest_eye", ForestEyeController.class);
        block(1,-1,0).setType(Material.STONE);
        var comparator = (Directional) Material.COMPARATOR.createBlockData();
        comparator.setFacing(BlockFace.WEST);
        block(1,0,0).setBlockData(comparator);
        block(2,-1,0).setType(Material.STONE);
        output = block(2,0,0);
        output.setType(Material.REDSTONE_WIRE);
        spawn(-6, 0, Sheep.class);
        spawn(-7, 0, Sheep.class);
        spawn(-3, 0, Cow.class);
        spawn(-4, 0, Cow.class).setBaby();
        overseer = place(at(0,0,8), "ender_eye_block", EnderOverseerController.class);
        block(1,-1,8).setType(Material.STONE);
        wire = block(1,0,8);
        wire.setType(Material.REDSTONE_WIRE);
    }

    private void setupCage() {
        cage = block(0,0,-8);
        cage.setType(Material.SPAWNER);
        var state = (CreatureSpawner)cage.getState();
        state.setSpawnedType(EntityType.PIG);
        state.setSpawnRange(2);
        state.setRequiredPlayerRange(5);
        state.setSpawnCount(4);
        state.setDelay(30);
        state.update(true);
        for (int x = -3; x <= 3; x++) for (int z = -11; z <= -5; z++) block(x,-1,z).setType(Material.GRASS_BLOCK);
        claw = place(at(0,1,-8), "spawner_claw", LifeImbuerController.class);
        burst(at(0,1,-8));
        check(claw.mana() == 160 && claw.room() == 0 && claw.insert(500) == 320 && claw.mana() == 480, "soft/hard cap");
        claw.extract(457);
        before = delay();
    }

    private int delay() { return ((CreatureSpawner)cage.getState()).getDelay(); }

    private Location aim(double distance) {
        return at(0,-1,8).add(.5,0,.5 + distance);
    }

    private void checkInitial() throws Exception {
        check(before - delay() == 3 && claw.mana() == 5, "no player ticks " + before + " -> " + delay() + " mana=" + claw.mana());
        check(eye.comparatorSignal() == 3 && power(output) == 3, "all animals " + eye.comparatorSignal() + "/" + power(output));
        check(power(wire) == 0, "overseer idle");
        var creator = Class.forName("org.leavesmc.leaves.entity.bot.BotCreator");
        bot = (Player)creator.getMethod("spawn").invoke(creator.getMethod("of", String.class, Location.class)
                .invoke(null,"CeEyeCheck", aim(64)));
        bot.setGameMode(GameMode.SURVIVAL);
        bot.setGravity(false);
        var user = BreweryChecks.createPlayer(world).platformPlayer();
        user.setSneaking(true);
        MachineBodyChecks.use(user, MachineBodyChecks.body(base, "forest_eye"), BotaniaItems.create(BotaniaItems.WAND));
        check(eye.comparatorSignal() == 2, "adult mode " + eye.comparatorSignal() + " sneaking=" + user.isSneaking());
        user.setSneaking(false);
        bot.teleport(aim(64));
        bot.setRotation(180, 0);
        before = delay();
        later(5, this::checkGaze);
    }

    // Leaves ServerBotGameMode ignores all change requests. Set the fixture's readback value
    // only, then assert what the plugin actually observes through the Player API.
    private void mode(GameMode desired) throws ReflectiveOperationException {
        botMode(bot, desired);
    }

    static void botMode(org.bukkit.entity.Player bot, GameMode desired) throws ReflectiveOperationException {
        Object handle = bot.getClass().getMethod("getHandle").invoke(bot);
        Object game = handle.getClass().getField("gameMode").get(handle);
        var field = Class.forName("net.minecraft.server.level.ServerPlayerGameMode").getDeclaredField("gameModeForPlayer");
        field.setAccessible(true);
        field.set(game, field.getType().getField(desired.name()).get(null));
        check(bot.getGameMode() == desired, "bot game mode " + desired);
    }

    private void checkGaze() {
        check(delay() == before && claw.mana() == 5, "insufficient mana");
        check(power(output) == 2, "adult comparator " + power(output));
        check(power(wire) == 15 && overseer.signal(0) == 15, "64 blocks " + bot.getEyeLocation() + " power=" + power(wire));
        var dispenser = block(0,0,1);
        dispenser.setType(Material.DISPENSER);
        var facing = (Directional)dispenser.getBlockData();
        facing.setFacing(BlockFace.NORTH);
        dispenser.setBlockData(facing);
        var event = new BlockDispenseEvent(dispenser, BotaniaItems.create(BotaniaItems.WAND), new Vector());
        event.callEvent();
        check(event.isCancelled() && eye.comparatorSignal() == 1, "dispenser baby mode");
        bot.getInventory().setHelmet(ItemStack.of(Material.CARVED_PUMPKIN));
        later(5, () -> {
            check(power(output) == 1 && power(wire) == 0, "baby comparator / pumpkin");
            bot.getInventory().setHelmet(null);
            block(0,0,12).setType(Material.STONE);
            later(3, () -> {
                check(power(wire) == 0, "wall");
                block(0,0,12).setType(Material.GLASS);
                later(3, () -> {
                    check(power(wire) == 15, "glass");
                    mode(GameMode.SPECTATOR);
                    later(4, () -> {
                        check(power(wire) == 0, "spectator");
                        mode(GameMode.SURVIVAL);
                        bot.teleport(aim(65));
                        bot.setRotation(180, 0);
                        later(4, this::nearPlayer);
                    });
                });
            });
        });
    }

    private void nearPlayer() {
        check(power(wire) == 0, "65 blocks");
        for (int i=0; i<16; i++) spawn(-2, -1, Cow.class).setBaby();
        eye.serverTick();
        check(eye.comparatorSignal() == 15, "counter cap");
        clearMobs();
        bot.teleport(at(2,0,-8).add(.5,0,.5));
        claw.insert(475);
        before = delay();
        later(5, () -> {
            check(claw.mana() == 480 && delay() < before, "near player double charge " + claw.mana() + "/" + delay());
            plugin.getLogger().info("CE_ACCEPT EYES comparator=3,2,1,15 wand,dispenser gaze=64:15,65:0 wall=0 glass=15 pumpkin=0 spectator=0");
            Class.forName("org.leavesmc.leaves.entity.bot.Bot").getMethod("remove", boolean.class).invoke(bot, false);
            world.setTime(1000);
            var state = (CreatureSpawner)cage.getState();
            state.setDelay(1);
            state.update(true);
            later(20, this::finish);
        });
    }

    private void finish() {
        var pigs = world.getNearbyEntitiesByType(Pig.class, cage.getLocation(), 5);
        check(!pigs.isEmpty(), "no remote spawn, delay=" + delay() + ", mana=" + claw.mana());
        check(pigs.stream().allMatch(pig -> pig.getPersistentDataContainer().has(
                new org.bukkit.NamespacedKey("cebotania","slow_despawn"))), "despawn tag");
        check(((CreatureSpawner)cage.getState()).getRequiredPlayerRange() == 5, "activation range modified");
        cage.setType(Material.AIR);
        long stored = claw.mana();
        claw.serverTick();
        check(stored > 0 && claw.mana() == stored, "charged without spawner");
        plugin.getLogger().info("CE_ACCEPT IMBUER caps=160,480 no_player=23->5:3ticks nearby=free insufficient=stop removed=stop range=5 slow_spawn=" + pigs.size());
        clearMobs();
        for (var site : List.of(base, at(0,0,8),at(0,1,-8))) CraftEngineBlocks.remove(site.getBlock(), false);
        for (int x = 58; x <= 60; x++) for (int z = 58; z <= 64; z++) world.setChunkForceLoaded(x, z, false);
        next.run();
    }
}
