package acceptance;

import net.bailanya.cebotania.block.CrateController;
import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.block.ManaBlockController;
import net.bailanya.cebotania.block.ManaDetectorController;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.ManaRouterController;
import net.bailanya.cebotania.block.SpreaderController;
import net.bailanya.cebotania.block.TurntableController;
import net.bailanya.cebotania.flower.FlowerLogic;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Hopper;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.function.Consumer;

import static acceptance.BreweryChecks.click;
import static acceptance.DeviceChecks.*;

final class AutomationChecks {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new IllegalStateException("Automation: " + msg);
    }

    private static Location off(Location origin, int x, int y, int z) {
        return origin.clone().add(x, y, z);
    }

    static void run(JavaPlugin plugin, BukkitServerPlayer ce, World world, Runnable next, Consumer<String> failure)
            throws Exception {
        var origin = new Location(world, 751, world.getMaxHeight() - 26, 744);
        for (int x : new int[]{46,47}) world.setChunkForceLoaded(x, 46, true);
        SpreaderChecks.placement(plugin, ce, off(origin, 5, 0, 2));
        ApothecaryChecks.run(plugin, ce, off(origin, -6, 0, 0));
        FlowerParticleChecks.run(plugin, off(origin, -6, 0, -4));
        crates(plugin, ce, off(origin, -9, 0, 0));
        turntable(plugin, ce, off(origin, 7, 0, 0));
        var divider = place(origin, "mana_distributor", ManaRouterController.class);
        var above = place(off(origin, 0, 1, 0), "mana_pool", ManaPoolController.class);
        var at = off(origin, 0, 0, 2);
        place(at, "mana_detector", ManaDetectorController.class);
        var wire = at.getBlock().getRelative(1, 0, 0);
        wire.getRelative(0,-1,0).setType(Material.STONE);
        wire.setType(Material.REDSTONE_WIRE);
        var source = spreader(off(origin, 0, 0, 5), "mana_spreader");
        source.insert(160);
        source.serverTick();
        check(divider.room() == 0 && above.mana() == 0 && source.mana() == 160, "vertical or no pool");
        var west = place(off(origin, -1, 0, 0), "diluted_pool", ManaPoolController.class);
        var east = place(off(origin, 1, 0, 0), "mana_pool", ManaPoolController.class);
        var starAt = off(origin, 2, 0, 0);
        starAt.getBlock().getRelative(0,-1,0).setType(Material.GRASS_BLOCK);
        var star = place(starAt, "manastar", FlowerController.class);
        star.serverTick();
        check(star.type() != null && star.manaTrend() == 0, "star baseline");
        source.serverTick();
        check(source.mana() == 0 && power(wire) == 0, "preview tripped detector or did not launch");
        fly();
        check(power(wire) == 15 && west.mana() == 80 && east.mana() == 80 && above.mana() == 0,
                "real burst " + power(wire) + "/" + west.mana() + "/" + east.mana());
        var north = place(off(origin, 0, 0, -1), "mana_pool", ManaPoolController.class);
        divider.insert(160);
        check(north.mana() == 53 && east.mana() == 133 && west.mana() == 133 && divider.mana() == 0, "three shares");
        west.setMana(west.capacity());
        divider.insert(160);
        check(north.mana() == 133 && east.mana() == 213 && west.room() == 0, "full exclusion");
        north.setMana(north.capacity());
        east.setMana(east.capacity());
        check(divider.room() == 0 && divider.insert(160) == 0, "all full");
        east.setMana(213);
        var extra = place(off(starAt, 1, 0, 0), "mana_pool", ManaPoolController.class);
        var normal = off(origin, -10, 0, -5);
        var powered = off(normal, 6, 0, 0);
        fuel(normal, false);
        fuel(powered, true);
        long begin = world.getGameTime();
        // Align checks with the flower's 4-tick sampling and 60-tick baseline refresh.
        long baseline = begin + 6 + 60 - (begin + 6) % 60;
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            try {
                long now = world.getGameTime(), dt = now - begin;
                if (dt <= 6) check(power(wire) == (dt < 4 ? 15 : 0), "pulse at tick " + dt + " strength " + power(wire));
                if (dt == 2) {
                    burst(at);
                    check(east.mana() == 373, "second burst did not pass powered detector " + east.mana());
                }
                if (now == baseline + 1) east.setMana(500);
                if (now == baseline + 5) {
                    check(star.manaTrend() == 1, "no positive trend " + star.manaTrend());
                    east.setMana(10);
                }
                if (now == baseline + 9) {
                    check(star.manaTrend() == -1, "no negative trend");
                    extra.setMana(363); // 10 + 363 equals the baseline after the second burst.
                }
                if (now == baseline + 13) {
                    check(star.manaTrend() == 0 && star.mana() == 0,
                            "unchanged total " + east.mana() + "+" + extra.mana() + " trend=" + star.manaTrend());
                }
                if (dt == 59 || dt == 60 || dt == 61 || dt == 259 || dt == 260 || dt == 261) {
                    // 定时任务在实体刻之前运行，物品 tickCount 比经过的世界刻少 1。
                    check((FlowerLogic.findFuelItem(world,normal.getBlock(),2) != null) == (dt >= 61), "normal lifetime " + dt);
                    check((FlowerLogic.findFuelItem(world,powered.getBlock(),2) != null) == (dt >= 260), "powered lifetime " + dt);
                }
                if (dt < 261) return;
                for (var loc : List.of(normal, powered)) {
                    check(take(loc, "minecraft:coal") == 1, "coal lost");
                    CraftEngineBlocks.remove(loc.getBlock(), false);
                }
                plugin.getLogger().info("CE_ACCEPT CRATE_LIFETIME endoflame=61 powered=260 extra=200");
                task.cancel();
                for (var loc : List.of(at, origin, starAt, off(origin,0,1,0), off(origin,-1,0,0),
                        off(origin,1,0,0), off(origin,0,0,-1), off(starAt,1,0,0))) {
                    CraftEngineBlocks.remove(loc.getBlock(), false);
                }
                var sink = place(origin, "mana_void", ManaRouterController.class);
                source.insert(160);
                ticks(source, 11);
                fly();
                check(source.mana() == 0 && sink.mana() == 0 && sink.insert(160) == 160 && sink.extract(160) == 0, "void");
                CraftEngineBlocks.remove(origin.getBlock(), false);
                removeSpreader(off(origin,0,0,5));
                for (int x : new int[]{46,47}) world.setChunkForceLoaded(x, 46, false);
                plugin.getLogger().info("CE_ACCEPT MANA_ROUTING preview=off detector=15x4 retrigger=no splitter=80x2,53x3 horizontal across_chunks full=skip void=sink manastar=blue,red,neutral");
                next.run();
            } catch (Exception e) {
                task.cancel();
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Automation tick", e);
                failure.accept(e.toString());
            }
        }, 1L, 1L);
    }

    static <T extends ManaBlockController> T restored(Location site, Class<T> type) {
        var storage = BukkitAdaptor.adapt(site.getWorld()).storageWorld();
        var pos = new BlockPos(site.getBlockX(), site.getBlockY(), site.getBlockZ());
        var entity = storage.getBlockEntityAtIfLoaded(pos, false);
        check(entity != null && entity.controller.get(type, 0) != null, "missing migrated " + type.getSimpleName());
        return entity.controller.get(type, 0);
    }

    static void verifyUpgrade(World world, Location site) throws Exception {
        int n = 0;
        for (var name : List.of("mana_spreader", "redstone_spreader", "elven_spreader", "gaia_spreader")) {
            var at = off(site, 3 * n++, 0, 9);
            var old = placedSpreader(at);
            check(old != null && CraftEngineBlocks.getCustomBlockState(at.getBlock()).owner().value().id().value().equals(name)
                    && old.mana() == 900 + n && old.aim().getX() == -1,
                    "legacy migration " + name + " got " + (old == null ? "nothing" :
                    old.mana() + "/" + old.aim() + "/" + at.getBlock().getType()));
        }
        restored(site, ManaDetectorController.class);
        restored(off(site,2,0,0), ManaRouterController.class);
        restored(off(site,4,0,0), ManaRouterController.class);
        var base = off(site,6,0,0);
        var table = restored(base, TurntableController.class);
        var spreader = placedSpreader(off(base,0,1,0));
        check(spreader != null && CraftEngineBlocks.isCustomBlock(off(base,0,1,0).getBlock()), "missing restored spreader");
        restored(off(site,8,0,0), CrateController.class);
        var boxAt = off(site,10,0,0);
        var box = restored(boxAt, CrateController.class);
        var star = restored(off(site,12,0,0), FlowerController.class);
        check(star.type()!=null && star.ticks()>0, "old manastar did not tick");
        var flag = off(site,0,0,2).getBlock();
        if (flag.isEmpty()) {
            var ce = BreweryChecks.createPlayer(world);
            click(ce, base, BotaniaItems.create(BotaniaItems.WAND));
            var power = off(base,0,-1,0).getBlock();
            power.setType(Material.STONE);
            ticks(table,21);
            power.setType(Material.REDSTONE_BLOCK);
            click(ce,boxAt,BotaniaItems.create("botania:pattern_1_2"));
            var top = off(boxAt,0,1,0).getBlock();
            top.setType(Material.HOPPER);
            feed(top,BotaniaItems.create("botania:livingwood"));
            top.setType(Material.AIR);
            box.serverTick();
            flag.setType(Material.STONE);
        }
        check(table.step()==2 && spreader.rotationOffset()==42, "turntable after restart " + table.step() + "/" + spreader.rotationOffset());
        check(box.comparatorSignal()==3 && BotaniaItems.isAny(box.contents(0),"botania:livingwood"), "saved pattern or custom ingredient");
    }

    private static void turntable(JavaPlugin plugin, BukkitServerPlayer ce, Location origin) {
        var table = place(origin, "turntable", TurntableController.class);
        var at = off(origin,0,1,0);
        var source = spreader(at, "mana_spreader");
        var wand = BotaniaItems.create(BotaniaItems.WAND);
        for (int i=1; i<=6; i++) {
            check(table.step()==i && click(ce, origin, wand), "speed " + i);
        }
        ticks(table, 45);
        check(source.rotationOffset() == 45, "turntable angle " + source.rotationOffset());
        var targetAt = off(at,4,0,-4); // Positive yaw turns north towards east.
        var pool = place(targetAt, "mana_pool", ManaPoolController.class);
        source.insert(160);
        source.serverTick();
        fly();
        check(pool.mana() == 160, "diagonal trajectory " + source.aim() + " got " + pool.mana());
        var center = at.clone().add(.5,.5,.5);
        var models = origin.getWorld().getNearbyEntitiesByType(ItemDisplay.class, center, .45);
        check(models.size()==1, "spreader model count " + models.size());
        var front = models.iterator().next().getTransformation().getLeftRotation().transform(new org.joml.Vector3f(0,0,1));
        check(Math.abs(front.x-source.aim().getX())<1e-4 && Math.abs(front.z-source.aim().getZ())<1e-4, "model vs aim");
        var switchBlock = off(origin,1,0,0).getBlock();
        switchBlock.setType(Material.REDSTONE_BLOCK);
        ticks(table,10);
        check(source.rotationOffset()==45,"powered stop");
        switchBlock.setType(Material.AIR);
        ce.platformPlayer().setSneaking(true);
        try { check(click(ce, origin, wand) && table.step()==-1, "reverse"); }
        finally { ce.platformPlayer().setSneaking(false); }
        var settings = save(table);
        var rotation = new CompoundTag();
        source.saveCustomData(rotation);
        ticks(table,45);
        check(source.rotationOffset()==0, "reverse yaw");
        click(ce, origin, wand);
        table.loadCustomData(settings);
        source.loadCustomData(rotation);
        check(source.rotationOffset()==45 && table.step()==-1, "turntable persistence");
        removeSpreader(at);
        for (var site: List.of(origin,targetAt)) CraftEngineBlocks.remove(site.getBlock(), false);
        check(origin.getWorld().getNearbyEntitiesByType(ItemDisplay.class,center,.45).isEmpty(),"orphan spreader display");
        plugin.getLogger().info("CE_ACCEPT TURNTABLE speed=1..6 reverse pause saved angle=45_NE model=aim mana=160");
    }

    private static CompoundTag save(ManaBlockController block) {
        var tag = new CompoundTag();
        block.saveCustomData(tag);
        return tag;
    }

    private static void fuel(Location at, boolean powered) throws Exception {
        var crate = place(at, "open_crate", CrateController.class);
        off(at, 0, -2, 0).getBlock().setType(Material.STONE);
        var upper = off(at, 0, 1, 0).getBlock();
        upper.setType(Material.HOPPER);
        feed(upper, new ItemStack(Material.COAL));
        upper.setType(Material.AIR);
        if (powered) off(at, 1, 0, 0).getBlock().setType(Material.REDSTONE_BLOCK);
        crate.serverTick();
    }

    private static void feed(Block upper, ItemStack stack) throws Exception {
        var inventory = ((Hopper)upper.getState()).getInventory();
        inventory.setItem(0, stack);
        for (int i=0;i<30 && !inventory.isEmpty();i++) IncenseChecks.hopperTick(upper);
        check(inventory.isEmpty(),"input rejected " + BotaniaItems.idOf(stack));
    }

    private static int take(Location at, String id) {
        int n = 0;
        for (var drop: at.getWorld().getNearbyEntitiesByType(Item.class,at,1.5)) {
            if (BotaniaItems.isAny(drop.getItemStack(),id)) {
                n += drop.getItemStack().getAmount();
                drop.remove();
            }
        }
        return n;
    }

    private static void crates(JavaPlugin plugin, BukkitServerPlayer ce, Location at) throws Exception {
        var above = off(at,0,1,0).getBlock();
        var below = off(at,0,-1,0).getBlock();
        var open = place(at, "open_crate", CrateController.class);
        above.setType(Material.HOPPER);
        below.setType(Material.STONE);
        feed(above, new ItemStack(Material.COAL));
        open.serverTick();
        check(open.contents(0) != null, "blocked outlet");
        below.setType(Material.HOPPER);
        IncenseChecks.hopperTick(below);
        check(((Hopper)below.getState()).getInventory().isEmpty(), "hopper extracted");
        below.setType(Material.AIR);
        var power = off(at,1,0,0).getBlock();
        power.setType(Material.REDSTONE_BLOCK);
        open.serverTick();
        var drops = at.getWorld().getNearbyEntitiesByType(Item.class,at,1.5);
        check(drops.size()==1, "open crate drop");
        var item = drops.iterator().next();
        check(item.getLocation().distanceSquared(at.clone().add(.5,-.25,.5)) < 1e-6
                && item.getVelocity().lengthSquared() < 1e-7, "off-centre ejection");
        check(FlowerLogic.findFuelItem(at.getWorld(), at.getBlock(), 2) == null, "early flower pickup");
        item.remove();
        power.setType(Material.AIR);
        CraftEngineBlocks.remove(at.getBlock(),false);

        var box = place(at, "crafty_crate", CrateController.class);
        for (int i=0;i<9;i++) feed(above,new ItemStack(Material.IRON_INGOT));
        check(box.contents(8)!=null && box.contents(0).getAmount()==1, "stacked instead of filling");
        below.setType(Material.STONE);
        box.serverTick();
        check(box.comparatorSignal()==9 && box.contents(0)!=null, "obstructed craft");
        below.setType(Material.AIR);
        box.serverTick();
        check(take(at,"minecraft:iron_block")==1 && box.contents(0)==null,"automatic iron block");
        for (var material: List.of(Material.MILK_BUCKET,Material.MILK_BUCKET,Material.MILK_BUCKET,
                Material.SUGAR, Material.EGG, Material.SUGAR, Material.WHEAT, Material.WHEAT, Material.WHEAT))
            feed(above,new ItemStack(material));
        box.serverTick();
        check(take(at,"minecraft:cake")==1 && take(at,"minecraft:bucket")==3, "cake and buckets");
        for (int i=0;i<9;i++) feed(above, i==4 ? BotaniaItems.create("botania:placeholder") : new ItemStack(Material.OAK_PLANKS));
        box.serverTick();
        check(take(at,"minecraft:chest")==1 && take(at,"botania:placeholder")==1, "placeholder");
        feed(above, new ItemStack(Material.DIAMOND));
        feed(above, new ItemStack(Material.DIRT));
        box.serverTick();
        check(box.comparatorSignal()==2 && box.contents(0)!=null, "partial fill");
        var wand = BotaniaItems.create(BotaniaItems.WAND);
        click(ce,at,wand);
        check(take(at,"minecraft:diamond")==1 && take(at,"minecraft:dirt")==1, "invalid manual return");
        feed(above,new ItemStack(Material.OAK_LOG));
        click(ce,at,wand);
        check(take(at,"minecraft:oak_planks")==4, "partial recipe");
        for (int i=0;i<3;i++) feed(above,new ItemStack(Material.COBBLESTONE));
        click(ce,at,BotaniaItems.create("botania:pattern_1_2"));
        check(take(at,"minecraft:cobblestone")==2 && box.comparatorSignal()==3,"eject locked");
        click(ce,at,wand);
        take(at,"minecraft:cobblestone");
        feed(above,new ItemStack(Material.OAK_PLANKS));
        var saved = save(box);
        click(ce,at,BotaniaItems.create("botania:pattern_3_1"));
        box.loadCustomData(saved);
        feed(above,new ItemStack(Material.OAK_PLANKS));
        check(box.contents(3)!=null, "slot mask reload");
        box.serverTick();
        check(take(at,"minecraft:stick")==4, "vertical template");
        click(ce,at,BotaniaItems.create("botania:pattern_3_1"));
        for (int i=0;i<3;i++) feed(above,BotaniaItems.create("botania:livingwood"));
        box.serverTick();
        check(take(at,"botania:livingwood_slab")==6,"CraftEngine recipe");
        var patterns = List.of("1_1","1_2","1_3","2_1","2_2","2_3","3_2","3_1","donut");
        int[] masks = {1,9,73,3,27,219,63,7,495};
        for (int i=0; i<patterns.size(); i++) {
            String pattern = patterns.get(i);
            check(click(ce, at, BotaniaItems.create("botania:pattern_" + pattern)), "pattern " + pattern);
            int count = Integer.bitCount(masks[i]);
            for (int j=0; j<count; j++) feed(above, new ItemStack(Material.BEDROCK));
            box.serverTick();
            check(box.comparatorSignal()==9, "invalid recipe not retained " + pattern);
            for (int j=0; j<9; j++) {
                check((box.contents(j)!=null) == ((masks[i] & 1 << j)!=0), "pattern " + pattern + " slot " + j);
            }
            var display = at.getWorld().getNearbyEntitiesByType(ItemDisplay.class, at.clone().add(.5,.5,.5), .45);
            check(display.size()==1 && BotaniaItems.isAny(display.iterator().next().getItemStack(),
                    "botania:render/crafty_crate_" + pattern), "pattern model " + pattern);
            click(ce, at, wand);
            check(take(at, "minecraft:bedrock")==count, "pattern refund " + pattern);
        }
        feed(above,new ItemStack(Material.EMERALD));
        above.setType(Material.AIR);
        CraftEngineBlocks.remove(at.getBlock(),false);
        check(take(at,"minecraft:emerald")==1, "break inventory return");
        plugin.getLogger().info("CE_ACCEPT CRATES hopper=in,no_pull vertical delayed blocked auto=iron,cake,CE buckets=3 placeholder patterns=9 wand comparator save break");
    }
}
