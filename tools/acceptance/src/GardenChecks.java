package acceptance;

import net.bailanya.cebotania.block.CellController;
import net.bailanya.cebotania.block.FlowerController;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.function.Consumer;

final class GardenChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Gardens: " + message);
    }

    private static FlowerController plant(Location at, String name) {
        at.getBlock().getRelative(0, -1, 0).setType(Material.GRASS_BLOCK);
        return DeviceChecks.place(at, name, FlowerController.class);
    }

    private static void shulkers(JavaPlugin plugin, Location site) {
        var world = site.getWorld();
        var center = site.clone().toCenterLocation();
        var flower = plant(site, "shulk_me_not");
        var shulker = world.spawn(center.clone().add(2, 0, 0), Shulker.class, e -> e.setAI(false));
        var enemy = world.spawn(center.clone().add(8, 0, 0), Zombie.class, e -> e.setAI(false));
        shulker.setTarget(enemy);
        check(shulker.getTarget() == enemy, "shulker target");
        var floatEffect = new PotionEffect(PotionEffectType.LEVITATION, 1200, 0);
        enemy.addPotionEffect(floatEffect);
        flower.serverTick();
        check(flower.mana() == 0 && enemy.isValid(), "victim exactly eight");
        enemy.teleport(center.clone().add(7.99, 0, 0));
        enemy.removePotionEffect(PotionEffectType.LEVITATION);
        flower.serverTick();
        check(flower.mana() == 0, "no levitation");
        enemy.addPotionEffect(floatEffect);
        shulker.setTarget(null);
        flower.serverTick();
        check(flower.mana() == 0, "unrelated victim");
        var cow = world.spawn(center.clone().add(3, 0, 0), org.bukkit.entity.Cow.class, e -> e.setAI(false));
        cow.addPotionEffect(floatEffect);
        shulker.setTarget(cow);
        flower.serverTick();
        check(cow.isValid() && flower.mana() == 0, "passive mob");
        cow.remove();
        var distant = world.spawn(center.clone().add(9, 0, 0), Shulker.class, e -> e.setAI(false));
        distant.setTarget(enemy);
        shulker.setTarget(null);
        flower.serverTick();
        check(distant.isValid() && flower.mana() == 0, "shulker out of range");
        distant.remove();
        shulker.setTarget(enemy);
        flower.insert(1);
        flower.serverTick();
        check(flower.mana() == 1 && shulker.isValid() && enemy.isValid(), "partial room");
        flower.extract(1);
        flower.serverTick();
        check(!shulker.isValid() && !enemy.isValid() && flower.mana() == 75000, "pair " + flower.mana());
        flower.extract(75000);
        var self = world.spawn(center.clone().add(2, 0, 0), Shulker.class, e -> e.setAI(false));
        self.setTarget(self);
        self.addPotionEffect(floatEffect);
        check(self.getTarget() == self && self.hasPotionEffect(PotionEffectType.LEVITATION), "潜影贝自锁准备失败");
        flower.serverTick();
        check(!self.isValid() && flower.mana() == 75000, "自锁目标未按上游结算");
        check(world.getNearbyEntitiesByType(Item.class, center, 9).isEmpty(), "loot");
        CraftEngineBlocks.remove(site.getBlock(), false);
        plugin.getLogger().info("CE_ACCEPT SHULK_ME_NOT victim=7.99/8 levitation,target,room=required mana=75000 drops=0 self=true");
    }

    private static Slime slime(Location at, int size, SpawnReason reason) {
        return at.getWorld().spawn(at, Slime.class, reason, false, e -> {
            e.setSize(size);
            e.setAI(false);
            e.setGravity(false);
            e.setRemoveWhenFarAway(false);
        });
    }

    private static CellController cell(Location at) {
        var p = new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        var entity = BukkitAdaptor.adapt(at.getWorld()).storageWorld().getBlockEntityAtIfLoaded(p, false);
        return entity == null ? null : entity.controller.get(CellController.class, 0);
    }

    private static void put(Location site, int generation) {
        check(CraftEngineBlocks.place(site, Key.of("botania:cell_block"), false), "cell placement " + site);
        var c = cell(site);
        check(c != null, "missing cell controller");
        if (generation != 0) {
            var tag = new CompoundTag();
            var data = new CompoundTag();
            data.putInt("generation", generation);
            tag.put("cebotania:cell", data);
            c.loadCustomData(tag);
        }
    }

    private static FlowerController garden(Location at, int radius) {
        var flower = plant(at, "dandelifeon");
        var tag = new CompoundTag();
        var data = new CompoundTag();
        data.putInt("radius", radius);
        tag.put("cebotania:flower", data);
        flower.loadCustomData(tag);
        var saved = new CompoundTag();
        flower.saveCustomData(saved);
        check(saved.getCompound("cebotania:flower").getInt("radius", 12) == radius, "半径存档 " + radius);
        return flower;
    }

    private static void passengers(Location origin) {
        var world = origin.getWorld();
        var root = world.spawn(origin, org.bukkit.entity.Cow.class, e -> e.setAI(false));
        var middle = world.spawn(origin, org.bukkit.entity.Chicken.class, e -> e.setAI(false));
        var rider = slime(origin, 2, SpawnReason.CUSTOM);
        var config = org.bukkit.Bukkit.getPluginManager().getPlugin("CeBotania").getConfig();
        String key = "flowers.narslimmus.garden_of_glass";
        Object previous = config.get(key);
        try {
            check(root.addPassenger(middle) && middle.addPassenger(rider), "多层乘客准备失败");
            var listener = new net.bailanya.cebotania.flower.MobFlowers();
            listener.naturalSpawn(new org.bukkit.event.entity.CreatureSpawnEvent(root, SpawnReason.NATURAL));
            rider.leaveVehicle();
            rider.teleport(origin);
            config.set(key, true);
            check(net.bailanya.cebotania.flower.MobFlowers.eatSlime(origin.getBlock(), 1200) == 1200
                    && !rider.isValid() && middle.isValid() && root.isValid(), "乘客标记或四分之一产量");
        } finally {
            config.set(key, previous);
            if (rider.isValid()) rider.remove();
            middle.remove();
            root.remove();
        }
    }

    static void loot(JavaPlugin plugin, Player player, Location site) {
        var tool = new ItemStack(Material.DIAMOND_PICKAXE);
        for (int i = 0; i < 2; i++) {
            if (i == 1) tool.addEnchantment(Enchantment.SILK_TOUCH, 1);
            player.getInventory().setItemInMainHand(tool);
            put(site, 0);
            check(player.breakBlock(site.getBlock()) && cell(site) == null, "cell break");
            var drops = site.getWorld().getNearbyEntitiesByType(Item.class, site, 2);
            check(drops.size() == i && DeviceChecks.dropCount(site, "botania:cell_block") == i, "cell loot " + i);
            drops.forEach(Item::remove);
        }
        player.getInventory().setItemInMainHand(null);
        plugin.getLogger().info("CE_ACCEPT CELL_LOOT normal=0 silk=1");
    }

    static void verifyUpgrade(JavaPlugin plugin, Location at) throws Exception {
        var c = cell(at);
        check(c != null, "legacy cell missing");
        var marker = at.getWorld().getWorldFolder().toPath().resolve("cell.saved");
        var pos = c.blockEntity().pos;
        var parent = pos.offset(-5, 0, 0);
        if (java.nio.file.Files.notExists(marker)) {
            check(c.generation() == 0 && c.parent() == null, "legacy default");
            var root = new CompoundTag();
            var data = new CompoundTag();
            data.putInt("generation", 42);
            data.putLong("parent", parent.asLong());
            data.putLong("original", pos.asLong());
            root.put("cebotania:cell", data);
            c.loadCustomData(root);
            c.blockEntity().world.blockEntityChanged(pos);
            java.nio.file.Files.createFile(marker);
        } else {
            check(c.generation() == 42 && parent.equals(c.parent()), "restore owner/generation");
        }
        plugin.getLogger().info("CE_ACCEPT CELL_SAVE generation=" + c.generation() + " parent=" + c.parent());
    }

    static void run(JavaPlugin plugin, World world, Runnable next, Consumer<String> failed) {
        var base = new Location(world, 864, world.getMaxHeight() - 44, 864);
        for (int x = 53; x <= 56; x++) for (int z = 53; z <= 55; z++) world.setChunkForceLoaded(x, z, true);
        shulkers(plugin, base.clone().add(4, 8, 4));
        Location from = null, other = null;
        for (int n = 0; n < 64 && (from == null || other == null); n++) {
            var candidate = base.clone().add(6 + (n % 8) * 16, 11, 6 + (n / 8) * 16);
            if (candidate.getChunk().isSlimeChunk()) from = candidate;
            else other = candidate;
        }
        check(from != null && other != null, "slime fixtures");
        var slimeSite = from;
        slimeSite.getChunk().setForceLoaded(true);
        var origin = from.clone().toCenterLocation();
        passengers(origin);
        var eater = plant(slimeSite, "narslimmus");
        var fake = slime(origin, 1, SpawnReason.SPAWNER);
        var child = slime(origin, 1, SpawnReason.SLIME_SPLIT);
        var outsider = slime(other.clone().toCenterLocation(), 1, SpawnReason.NATURAL);
        outsider.teleport(origin);
        var moved = slime(origin, 1, SpawnReason.NATURAL);
        moved.teleport(origin.clone().add(3, 0, 0));
        // Botania's dandelifeon_transfer fixture. Two radius-9 gardens, age-90 spaceship and still life.
        var left = base.clone().add(10, 0, 11);
        var right = base.clone().add(29, 0, 11);
        var target = garden(left, 9);
        var sender = garden(right, 9);
        var wide = base.clone().add(10, 15, 11);
        garden(wide, 16);
        put(wide.clone().add(16, 0, 0), 0);
        put(wide.clone().add(17, 0, 0), 0);
        wide.getBlock().getRelative(0, 1, 0).setType(Material.REDSTONE_BLOCK);
        var zero = base.clone().add(10, 19, 11);
        garden(zero, 0);
        put(zero.clone().add(1, 0, 0), 0);
        zero.getBlock().getRelative(0, 1, 0).setType(Material.REDSTONE_BLOCK);
        var paused = plant(base.clone().add(10, 4, 11), "dandelifeon");
        put(base.clone().add(14, 4, 11), 0);
        for (var pos : new int[][]{{23,9},{23,10},{23,11},{24,9},{24,12},{25,9},{26,9},{27,10},{27,12}}) {
            put(base.clone().add(pos[0], 0, pos[1]), 90);
        }
        for (int x = 32; x <= 33; x++) for (int z = 11; z <= 12; z++) put(base.clone().add(x, 0, z), 0);
        put(base.clone().add(22, 4, 11), 0);
        put(base.clone().add(23, 4, 11), 0);
        long start = world.getGameTime();
        new BukkitRunnable() {
            long powered = -1;
            int stage;
            Slime intended;
            long last;
            @Override public void run() {
                try {
                    long time = world.getGameTime();
                    if (time - start > 300) throw new IllegalStateException("garden timeout");
                    if (stage == 0 && time - start >= 6) {
                        check(eater.mana() == 0 && moved.isValid() && fake.isValid() && child.isValid() && outsider.isValid(),
                                "slime spawn provenance or radius");
                        moved.teleport(origin.clone().add(2.5, 0, 0));
                        intended = moved;
                        stage = 1;
                    }
                    if (stage > 0 && stage <= 4 && eater.mana() > 0) {
                        int[] values = {0, 2400, 4800, 19200, 19200};
                        check(!intended.isValid() && eater.mana() == values[stage] && (stage == 1 || time - last == 5),
                                "slime stage " + stage + " mana=" + eater.mana() + " gap=" + (time - last));
                        last = time;
                        if (stage < 4) eater.extract(19200);
                        stage++;
                        if (stage <= 4) intended = slime(origin, 1 << (stage - 1), SpawnReason.NATURAL);
                        else intended = slime(origin, 1, SpawnReason.NATURAL);
                    }
                    if (stage == 5 && time - last >= 5) {
                        check(!intended.isValid() && eater.mana() == 19200, "full buffer");
                        stage++;
                        check(fake.isValid() && child.isValid() && outsider.isValid()
                                && world.getNearbyEntitiesByType(Item.class, origin, 3).isEmpty(), "slime byproducts");
                        fake.remove();
                        child.remove();
                        outsider.remove();
                        CraftEngineBlocks.remove(slimeSite.getBlock(), false);
                        plugin.getLogger().info("CE_ACCEPT NARSLIMMUS sizes=1/2/4/8 mana=2400/4800/19200/19200 interval=5 natural_only=true full=eat");
                    }
                    if (powered < 0 && time % 10 == 7) {
                        left.getBlock().getRelative(0,1,0).setType(Material.REDSTONE_BLOCK);
                        right.getBlock().getRelative(0,1,0).setType(Material.REDSTONE_BLOCK);
                        powered = time;
                    }
                    if (powered >= 0 && time - powered == 20) {
                        check(paused.mana() == 0 && cell(base.clone().add(14,4,11)).generation() == 0, "unpowered simulation");
                        base.clone().add(10, 5, 11).getBlock().setType(Material.REDSTONE_BLOCK);
                    }
                    if (powered < 0 || time - powered < 240) return;
                    check(stage == 6, "slime not consumed stage=" + stage + " mana=" + eater.mana());
                    check(cell(wide.clone().add(16, 0, 0)) == null && cell(wide.clone().add(17, 0, 0)) != null
                            && cell(zero.clone().add(1, 0, 0)) != null, "自定义半径 0/16 边界");
                    check(target.mana() == 2460 && sender.mana() == 0, "transfer mana " + target.mana() + " / " + sender.mana());
                    check(paused.mana() == 0 && cell(base.clone().add(14,4,11)) == null
                            && cell(base.clone().add(22,4,11)) == null && cell(base.clone().add(23,4,11)) != null, "default radius");
                    for (int x = 1; x <= 19; x++) for (int z = 2; z <= 20; z++)
                        check(cell(base.clone().add(x,0,z)) == null, "wipe " + x + " " + z);
                    for (int x = 32; x <= 33; x++) for (int z = 11; z <= 12; z++) {
                        var stable = cell(base.clone().add(x,0,z));
                        check(stable != null && stable.generation() == 24 && stable.parent().equals(sender.position()), "still life");
                    }
                    check(world.getNearbyEntitiesByType(Item.class, right, 24).isEmpty(), "simulation dropped items");
                    plugin.getLogger().info("CE_ACCEPT DANDELIFEON radius=9+9 ticks=240 cross_chunk=true mana=2460 wipe=1 stable=4 generation=24 paused=true default=12/13");
                    cancel();
                    for (int x = 53; x <= 56; x++) for (int z = 53; z <= 55; z++) world.setChunkForceLoaded(x, z, false);
                    slimeSite.getChunk().setForceLoaded(false);
                    next.run();
                } catch (Throwable error) {
                    cancel();
                    plugin.getLogger().log(java.util.logging.Level.SEVERE, "Garden checks", error);
                    failed.accept(error.toString());
                }
            }
        }.runTaskTimer(plugin, 1, 1);
    }
}
