package acceptance;

import net.bailanya.cebotania.block.BreweryController;
import net.bailanya.cebotania.block.IncensePlateController;
import net.bailanya.cebotania.brew.BrewItems;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;
import java.util.Set;

final class IncenseChecks {
    static void run(Location brewerySite, BukkitServerPlayer ce, Player player, BreweryController brewery) throws Exception {
        var brews = BotaniaRuntime.recipes().brews();
        var banned = Set.of("botania:healing", "botania:clear", "botania:overload", "botania:absorption");
        for (var brew : brews.values())
            check(brew.incense() == !banned.contains(brew.id()), "eligibility " + brew.id());
        var world = player.getWorld();
        var grid = new ItemStack[9];
        grid[2] = ItemStack.of(Material.GHAST_TEAR);
        grid[4] = ItemStack.of(Material.BLAZE_POWDER);
        grid[6] = BotaniaItems.create("botania:livingwood_twig");
        var blank = Bukkit.craftItem(grid, world, player);
        check(BotaniaItems.isAny(blank, BrewItems.INCENSE), "blank incense craft");
        check(BreweryChecks.click(ce, brewerySite, blank), "insert incense");
        for (var m : List.of(Material.NETHER_WART, Material.GLISTERING_MELON_SLICE, Material.POTATO))
            check(BreweryChecks.click(ce, brewerySite, ItemStack.of(m)), "offer healing");
        check(brewery.insert(60000) == 0 && brewery.capacity() == 0, "instant brew locked");
        for (int i = 0; i < 4; i++) check(brewery.withdraw() != null, "lost rejected recipe inputs");
        check(brewery.offer(blank), "reinsert incense");
        for (var m : List.of(Material.SUGAR, Material.REDSTONE, Material.NETHER_WART))
            check(BreweryChecks.click(ce, brewerySite, ItemStack.of(m)), "speed ingredient");
        var infused = BreweryChecks.finish(brewerySite, brewery, 40000);
        check(BotaniaItems.isAny(infused, BrewItems.INCENSE), "wrong infused item");

        var plateSite = brewerySite.clone().add(0, -36, 5);
        shapes(plateSite.clone().add(2, 0, 0));
        var pos = new BlockPos(plateSite.getBlockX(), plateSite.getBlockY(), plateSite.getBlockZ());
        grid = new ItemStack[9];
        grid[0] = BotaniaItems.create("botania:livingwood_slab");
        grid[1] = grid[0].clone();
        grid[2] = BotaniaItems.create("botania:livingwood_log");
        check(BotaniaItems.isAny(Bukkit.craftItem(grid, world, player), "botania:incense_plate"), "plate craft");
        check(CraftEngineBlocks.place(plateSite, Key.of("botania:incense_plate"), false), "place plate");
        Player inner = TabletChecks.createPlayer(world), outer = TabletChecks.createPlayer(world);
        var center = plateSite.getBlock().getLocation().toCenterLocation();
        at(inner, center.clone().add(31.9, 31.9, 31.9));
        at(outer, center.clone().add(32.5, 0, 0));
        SnowflakeChecks.connect(inner);
        SnowflakeChecks.connect(outer);
        try {
            var plate = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos).controller.get(IncensePlateController.class, 0);
            check(!BreweryChecks.click(ce, plateSite, blank) && plate.signal() == 0, "empty incense accepted");
            hopper(plateSite, infused, blank, plate);
            check(BreweryChecks.click(ce, plateSite, ItemStack.empty()) && player.getInventory().containsAtLeast(infused, 1), "take unlit");
            check(BreweryChecks.click(ce, plateSite, infused), "reload plate");
            check(BreweryChecks.click(ce, plateSite, ItemStack.of(Material.FLINT_AND_STEEL)) && plate.signal() == 2, "ignite");
            check(((org.bukkit.inventory.meta.Damageable) player.getInventory().getItemInMainHand().getItemMeta()).getDamage() == 1, "flint wear");
            plate.serverTick();
            var saved = new CompoundTag();
            plate.saveCustomData(saved);
            check(saved.getCompound("cebotania:incense_plate").getInt("remaining", 0) == 108000 - 1, "fuel duration");
            plate.loadCustomData(saved);
            check(plate.signal() == 2, "save and restore");
            check(inner.hasPotionEffect(PotionEffectType.SPEED) && !outer.hasPotionEffect(PotionEffectType.SPEED), "cube diagonal / outside");
            at(outer, center.clone().add(32.2, 0, 0));
            plate.serverTick();
            var speed = outer.getPotionEffect(PotionEffectType.SPEED);
            check(speed != null && speed.getDuration() == 80 && speed.getAmplifier() == 1, "player bounds overlap");
            flood(plateSite, pos);
            plate.serverTick();
            plate.serverTick();
            check(plate.signal() == 0, "water failed to consume burning stick");
            inner.removePotionEffect(PotionEffectType.SPEED);
            plate.serverTick();
            check(!inner.hasPotionEffect(PotionEffectType.SPEED), "effect reapplied after extinguish");
            var night = BrewItems.fill(BrewItems.INCENSE, brews.get("botania:night_vision"));
            check(BreweryChecks.click(ce, plateSite, night) && BreweryChecks.click(ce, plateSite, ItemStack.of(Material.FIRE_CHARGE))
                    && plate.signal() == 1 && player.getInventory().getItemInMainHand().isEmpty(), "wet plate relit");
            CraftEngineBlocks.remove(plateSite.getBlock(), false);
            plateSite.getBlock().setType(Material.AIR);
            check(CraftEngineBlocks.place(plateSite, Key.of("botania:incense_plate"), false), "replace plate");
            plate = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos).controller.get(IncensePlateController.class, 0);
            check(BreweryChecks.click(ce, plateSite, night), "load night vision");
            projectile(plateSite, player);
            check(plate.signal() == 2, "flaming projectile");
            for (int ticks : List.of(205, 204)) {
                inner.removePotionEffect(PotionEffectType.NIGHT_VISION);
                inner.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, ticks, 0));
                plate.serverTick();
                check(inner.getPotionEffect(PotionEffectType.NIGHT_VISION).getDuration() == (ticks == 205 ? 205 : 285), "night refresh " + ticks);
            }
        } finally {
            SnowflakeChecks.disconnect(inner);
            SnowflakeChecks.disconnect(outer);
            CraftEngineBlocks.remove(plateSite.getBlock(), false);
        }
        merges(player);
        Bukkit.getLogger().info("CE_ACCEPT INCENSE eligible=16/20 speed=39999+1 burn=108000 box=diagonal,32.2,32.5 wet=extinguished night=205,204->285 merge=both_orders,overflow,empties,three,mixed_rejected");
    }

    private static void shapes(Location site) {
        var def = CraftEngineBlocks.byId(Key.of("botania:incense_plate"));
        for (var state : def.variantProvider().states()) {
            check(CraftEngineBlocks.place(site, state, false), "place shape variant");
            var facing = state.get(def.getProperty("facing"));
            boolean z = facing == net.momirealms.craftengine.core.util.Direction.EAST
                    || facing == net.momirealms.craftengine.core.util.Direction.WEST;
            var expected = z ? new org.bukkit.util.BoundingBox(6/16d, 0, 2/16d, 10/16d, 1/16d, 14/16d)
                    : new org.bukkit.util.BoundingBox(2/16d, 0, 6/16d, 14/16d, 1/16d, 10/16d);
            var boxes = site.getBlock().getCollisionShape().getBoundingBoxes();
            check(boxes.size() == 1 && boxes.contains(expected), "collision " + state + " " + boxes);
            CraftEngineBlocks.remove(site.getBlock(), false);
            site.getBlock().setType(Material.AIR);
        }
    }

    private static void hopper(Location site, ItemStack infused, ItemStack blank, IncensePlateController plate) throws Exception {
        var upper = site.getBlock().getRelative(org.bukkit.block.BlockFace.UP);
        var lower = site.getBlock().getRelative(org.bukkit.block.BlockFace.DOWN);
        upper.setType(Material.HOPPER);
        lower.setType(Material.HOPPER);
        try {
            var input = ((org.bukkit.block.Hopper) upper.getState()).getInventory();
            input.setItem(0, blank.clone());
            hopperTick(upper);
            check(plate.signal() == 0 && blank.equals(input.getItem(0)), "hopper accepted blank");
            input.setItem(0, infused.clone());
            for (int i = 0; i < 12 && plate.signal() == 0; i++) hopperTick(upper);
            check(plate.signal() == 1 && input.isEmpty(), "hopper failed to insert infused incense");
            hopperTick(lower);
            check(plate.signal() == 1 && ((org.bukkit.block.Hopper) lower.getState()).getInventory().isEmpty(), "hopper extracted incense");
        } finally {
            upper.setType(Material.AIR);
            lower.setType(Material.AIR);
        }
    }

    private static void hopperTick(org.bukkit.block.Block block) throws Exception {
        var level = block.getWorld().getClass().getMethod("getHandle").invoke(block.getWorld());
        var pos = LocationUtils.toBlockPos(new BlockPos(block.getX(), block.getY(), block.getZ()));
        var posType = Class.forName("net.minecraft.core.BlockPos");
        var state = level.getClass().getMethod("getBlockState", posType).invoke(level, pos);
        var hopper = level.getClass().getMethod("getBlockEntity", posType).invoke(level, pos);
        var tick = java.util.Arrays.stream(hopper.getClass().getMethods()).filter(m -> m.getName().equals("pushItemsTick")).findFirst().orElseThrow();
        tick.invoke(null, level, pos, state, hopper);
    }

    private static void projectile(Location site, Player player) throws Exception {
        var arrow = site.getWorld().spawn(site.clone().add(0, 2, 0), org.bukkit.entity.Arrow.class);
        try {
            arrow.setFireTicks(100);
            arrow.setShooter(player);
            var hitClass = Class.forName("net.minecraft.world.phys.BlockHitResult");
            var pos = new BlockPos(site.getBlockX(), site.getBlockY(), site.getBlockZ());
            var hit = TabletChecks.blockHit(pos, hitClass);
            var custom = CraftEngineBlocks.getCustomBlockState(site.getBlock());
            var level = site.getWorld().getClass().getMethod("getHandle").invoke(site.getWorld());
            var state = custom.customBlockState().minecraftState();
            state.getClass().getMethod("onProjectileHit", Class.forName("net.minecraft.world.level.Level"),
                    Class.forName("net.minecraft.world.level.block.state.BlockState"), hitClass,
                    Class.forName("net.minecraft.world.entity.projectile.Projectile")).invoke(state, level, state, hit,
                    arrow.getClass().getMethod("getHandle").invoke(arrow));
        } finally { arrow.remove(); }
    }

    private static void flood(Location site, BlockPos pos) throws Exception {
        var state = CraftEngineBlocks.getCustomBlockState(site.getBlock()).customBlockState().minecraftState();
        var liquid = Class.forName("net.minecraft.world.level.block.LiquidBlockContainer");
        var level = site.getWorld().getClass().getMethod("getHandle").invoke(site.getWorld());
        var method = java.util.Arrays.stream(liquid.getMethods()).filter(m -> m.getName().equals("placeLiquid")).findFirst().orElseThrow();
        check((boolean) method.invoke(BlockStateUtils.getBlockOwner(state), level, LocationUtils.toBlockPos(pos), state,
                FluidsProxy.WATER$defaultState), "native waterlogging");
    }

    private static void at(Player player, Location at) throws Exception {
        player.getWorld().getChunkAt(at);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class).invoke(handle, at.x(), at.y(), at.z());
    }

    private static ItemStack bottle(Player p, String vessel, String brew, int target) {
        var stack = BrewItems.fill("botania:" + vessel, BotaniaRuntime.recipes().brews().get("botania:" + brew));
        p.getInventory().setItemInMainHand(stack);
        for (int count = doses(stack); count > target; count--) {
            p.startUsingItem(EquipmentSlot.HAND);
            p.completeUsingActiveItem();
        }
        return p.getInventory().getItemInMainHand().clone();
    }
    private static int doses(ItemStack stack) {
        return stack.getPersistentDataContainer().getOrDefault(new NamespacedKey("cebotania", "sips"), PersistentDataType.INTEGER, 0);
    }
    private static void merges(Player p) throws Exception {
        check(Bukkit.getRecipe(new NamespacedKey("botania", "dynamic/merge_vial")) != null, "upstream recipe ID");
        var small = bottle(p, "vial", "speed", 2);
        small.editMeta(meta -> meta.customName(net.kyori.adventure.text.Component.text("test vial")));
        var big = bottle(p, "flask", "speed", 3);
        for (boolean smallFirst : List.of(true, false)) {
            var grid = new ItemStack[9];
            grid[1] = smallFirst ? small : big;
            grid[7] = smallFirst ? big : small;
            var result = Bukkit.craftItemResult(grid, p.getWorld(), p);
            var out = result.getResult();
            var rest = result.getResultingMatrix();
            check(BotaniaItems.isAny(out, smallFirst ? "botania:brew_vial" : "botania:brew_flask")
                    && doses(out) == (smallFirst ? 4 : 5), "merge result " + smallFirst + " " + out);
            if (smallFirst) check(out.getItemMeta().customName().equals(small.getItemMeta().customName()), "renamed vial lost");
            check(rest[1].isEmpty() && BotaniaItems.isAny(rest[7], smallFirst ? "botania:brew_flask" : "botania:vial")
                    && doses(rest[7]) == (smallFirst ? 1 : 0) && result.getOverflowItems().isEmpty(), "merge remainder " + smallFirst);
        }
        var grid = new ItemStack[9];
        grid[0] = small;
        grid[2] = bottle(p, "flask", "speed", 2);
        grid[5] = big;
        var result = Bukkit.craftItemResult(grid, p.getWorld(), p);
        var rest = result.getResultingMatrix();
        check(doses(result.getResult()) == 4 && BotaniaItems.isAny(rest[2], "botania:flask")
                && big.equals(rest[5]), "three bottles / flask return");
        grid[5] = bottle(p, "vial", "night_vision", 4);
        check(Bukkit.craftItem(grid, p.getWorld(), p).isEmpty(), "mixed brew accepted");
        check(doses(small) == 2 && doses(big) == 3, "preview changed originals");

        // Take both outputs through vanilla's result slot, including the shift-click loop.
        p.getInventory().clear();
        for (boolean shift : List.of(false, true)) {
            var view = p.openWorkbench(p.getLocation(), true);
            try {
                var table = (org.bukkit.inventory.CraftingInventory) view.getTopInventory();
                table.setItem(1, shift ? big.clone() : small.clone());
                table.setItem(2, shift ? small.clone() : big.clone());
                var handle = p.getClass().getMethod("getHandle").invoke(p);
                var menu = handle.getClass().getField("containerMenu").get(handle);
                var input = Class.forName("net.minecraft.world.inventory.ContainerInput");
                check(doses(table.getResult()) == (shift ? 5 : 4), "workbench preview " + shift);
                menu.getClass().getMethod("clicked", int.class, int.class, input,
                        Class.forName("net.minecraft.world.entity.player.Player")).invoke(menu, 0, 0,
                        input.getField(shift ? "QUICK_MOVE" : "PICKUP").get(null), handle);
                var matrix = table.getMatrix();
                check(matrix[0] == null || matrix[0].isEmpty(), "first bottle stayed in workbench");
                check(BotaniaItems.isAny(matrix[1], shift ? "botania:vial" : "botania:brew_flask")
                        && doses(matrix[1]) == (shift ? 0 : 1), "workbench donor slot");
                if (shift) {
                    check(java.util.Arrays.stream(p.getInventory().getStorageContents())
                            .anyMatch(stack -> BotaniaItems.isAny(stack, "botania:brew_flask") && doses(stack) == 5),
                            "shift-click output");
                } else check(doses(p.getItemOnCursor()) == 4, "cursor output");
            } finally {
                p.setItemOnCursor(ItemStack.empty());
                p.closeInventory();
            }
        }
    }
    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("Incense: " + message);
    }
}
