package acceptance;

import com.google.gson.JsonParser;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BeltAndPendantEffects;
import net.bailanya.cebotania.block.BreweryController;
import net.bailanya.cebotania.block.SpreaderController;
import net.bailanya.cebotania.brew.BrewItems;
import net.bailanya.cebotania.brew.NativeBrews;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class BreweryChecks {
    static void run(World world) throws Exception {
        var site = new Location(world, 649, world.getMaxHeight() - 16, 640);
        world.getChunkAt(site);
        var ce = createPlayer(world);
        var player = ce.platformPlayer();
        var origin = site.clone().add(0, 0, 3);
        var def = CraftEngineBlocks.byId(Key.of("botania", "mana_spreader"));
        var north = def.variantProvider().states().stream()
                .filter(s -> s.get(def.getProperty("facing")) == Direction.NORTH).findFirst().orElseThrow();
        check(CraftEngineBlocks.place(site, Key.of("botania", "brewery"), false), "place brewery");
        try {
            check(site.getBlock().getCollisionShape().getBoundingBoxes().isEmpty(), "Brewery obstructs player");
            check(CraftEngineBlocks.place(origin, north, false), "place spreader");
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var entity = storage.getBlockEntityAtIfLoaded(pos(site));
            var brewery = entity.controller.get(BreweryController.class, 0);
            var spreader = storage.getBlockEntityAtIfLoaded(pos(origin)).controller.get(SpreaderController.class, 0);
            check(brewery != null && brewery.insert(5000) == 0 && !brewery.offer(new ItemStack(Material.SUGAR)),
                    "idle or missing vessel accepted");
            check(click(ce, site, BotaniaItems.create("botania:vial")), "hand vessel");
            check(player.getInventory().getItemInMainHand().isEmpty(), "vessel duplicated");
            var wrong = new ItemStack(Material.POTATO);
            wrong.editMeta(meta -> meta.customName(net.kyori.adventure.text.Component.text("withdraw me")));
            check(click(ce, site, wrong) && click(ce, site, ItemStack.empty()) && player.getInventory().containsAtLeast(wrong, 1),
                    "withdraw stack with metadata");
            check(click(ce, site, new ItemStack(Material.REDSTONE, 2)), "redstone input");
            check(player.getInventory().getItemInMainHand().getAmount() == 1, "consumed entire stack");
            var sugar = world.dropItem(site.clone().add(.5,.3,.5), new ItemStack(Material.SUGAR, 2));
            brewery.serverTick();
            check(sugar.getItemStack().getAmount() == 1, "dropped input");
            sugar.remove();
            check(click(ce, site, new ItemStack(Material.NETHER_WART)), "last hand input");
            check(brewery.capacity() == 4000 && brewery.withdraw() == null, "lock recipe");
            spreader.insert(500);
            var wall = site.clone().add(0, 0, 1).getBlock();
            wall.setType(Material.STONE, false);
            spreader.serverTick();
            check(brewery.mana() == 0 && spreader.mana() == 500, "obstructed burst used mana");
            wall.setType(Material.AIR, false);
            spreader.serverTick();
            check(brewery.mana() == 0 && spreader.mana() == 340, "burst credited before hitting brewery");
            var bursts = net.bailanya.cebotania.core.BotaniaRuntime.tickBus().bursts();
            for (int i = 0; i < 20; i++) bursts.tick(List.of());
            check(brewery.mana() > 0 && brewery.mana() + spreader.mana() == 500, "spreader transfer");
            var vial = finish(site, brewery, 4000);
            drink(player, vial, "vial", 4, 32);
            for (String container : List.of("flask", "blood_pendant")) {
                check(brewery.offer(BotaniaItems.create("botania:" + container)), "next vessel");
                for (Material ingredient : List.of(Material.SUGAR, Material.NETHER_WART, Material.REDSTONE))
                    check(brewery.offer(new ItemStack(ingredient)), "next recipe");
                if (container.equals("flask")) drink(player, finish(site, brewery, 8000), container, 6, 24);
                else wear(player, finish(site, brewery, 40000));
            }
            IncenseChecks.run(site, ce, player, brewery);
            check(brewery.offer(BotaniaItems.create(BrewItems.PENDANT)), "blank pendant");
            for (var m : List.of(Material.NETHER_WART, Material.GLISTERING_MELON_SLICE, Material.POTATO))
                check(brewery.offer(new ItemStack(m)), "rejected recipe input");
            check(brewery.capacity() == 0 && brewery.insert(60000) == 0 && brewery.withdraw().getType() == Material.POTATO,
                    "instant brew infused or materials trapped");
            var recipes = BotaniaRuntime.recipes();
            check(recipes.brews().size() == 20 && recipes.brews().values().stream().filter(b -> b.pendant()).count() == 15,
                    "brew catalogue");
            for (var brew : recipes.brews().values()) {
                var inputs = brew.ingredients().stream().map(i -> i.item != null ? i.item : "minecraft:blue_wool").toList();
                check(recipes.matchBrew(inputs, false) == brew
                        && recipes.matchBrew(inputs, true) == (brew.pendant() ? brew : null), "match " + brew.id());
            }
            otherEffects(player);
        } finally {
            CraftEngineBlocks.remove(origin.getBlock(), false);
            CraftEngineBlocks.remove(site.getBlock(), false);
            world.getNearbyEntitiesByType(Item.class, site, 3).forEach(Item::remove);
        }
    }

    // CE holds the player weakly. An unconnected test player has no server roster entry.
    private static final List<Player> fixtures = new java.util.ArrayList<>();
    static void releasePlayers() { fixtures.clear(); }

    static BukkitServerPlayer createPlayer(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var channel = Class.forName("io.netty.channel.Channel", false, BukkitServerPlayer.class.getClassLoader());
        var ce = BukkitServerPlayer.class.getConstructor(BukkitCraftEngine.class, channel)
                .newInstance(BukkitCraftEngine.instance(), null);
        ce.setPlayer(player);
        fixtures.add(player);
        return ce;
    }

    private static BlockPos pos(Location spot) {
        return new BlockPos(spot.getBlockX(), spot.getBlockY(), spot.getBlockZ());
    }

    static boolean click(BukkitServerPlayer player, Location site, ItemStack held) {
        player.platformPlayer().getInventory().setItemInMainHand(held.clone());
        var hit = new BlockHitResult(new Vec3d(site.x()+.5, site.y()+.5, site.z()+.5), Direction.UP, pos(site), false);
        var ctx = new UseOnContext(BukkitAdaptor.adapt(site.getWorld()), player, InteractionHand.MAIN_HAND,
                BukkitAdaptor.adapt(held), hit);
        var state = CraftEngineBlocks.getCustomBlockState(site.getBlock());
        return (held.isEmpty() ? state.behavior().useWithoutItem(ctx, state) : state.behavior().useOnBlock(ctx, state)).success();
    }

    static ItemStack finish(Location site, BreweryController brewery, int cost) {
        check(brewery.capacity() == cost, "mana cost " + cost);
        brewery.insert(cost - 1 - brewery.mana());
        var nbt = new CompoundTag();
        brewery.saveCustomData(nbt);
        brewery.loadCustomData(nbt);
        brewery.serverTick();
        var world = site.getWorld();
        check(brewery.mana() == cost - 1 && world.getNearbyEntitiesByType(Item.class, site, 2).isEmpty(),
                "insufficient brewing mana or reload lost inputs");
        check(brewery.insert(50) == 1, "overcharged");
        brewery.serverTick();
        brewery.serverTick();
        var drops = world.getNearbyEntitiesByType(Item.class, site, 2);
        check(drops.size() == 1 && brewery.mana() == 0 && brewery.capacity() == 0, "duplicate/missing output");
        var entity = drops.iterator().next();
        var result = entity.getItemStack().clone();
        entity.remove();
        check(BrewItems.brew(result).id().equals("botania:speed") && !brewery.offer(result), "brew identity / refill");
        return result;
    }

    private static void drink(Player player, ItemStack drink, String vessel, int sips, int ticks) {
        player.getInventory().setItemInMainHand(drink);
        for (int sip = 0; sip < sips; sip++) {
            player.removePotionEffect(PotionEffectType.SPEED);
            var held = player.getInventory().getItemInMainHand();
            var tint = held.getItemMeta().getCustomModelDataComponent();
            check(tint.getFloats().getFirst() == sip && tint.getColors().getFirst().asRGB() == 0x59B7FF, "fill/tint " + sip);
            check(held.getData(DataComponentTypes.CONSUMABLE).consumeSeconds() * 20 == ticks, "drink time");
            player.startUsingItem(EquipmentSlot.HAND);
            player.completeUsingActiveItem();
            var effect = player.getPotionEffect(PotionEffectType.SPEED);
            check(effect != null && effect.getAmplifier() == 1 && effect.getDuration() == 1800, "native drink " + vessel + " sip " + sip);
        }
        check(BotaniaItems.isAny(player.getInventory().getItemInMainHand(), "botania:" + vessel), "return empty " + vessel);
        player.removePotionEffect(PotionEffectType.SPEED);
    }

    private static void wear(Player player, ItemStack pendant) throws Exception {
        var equipment = new BaubleEquipment();
        var effects = new BeltAndPendantEffects(equipment);
        var inv = player.getInventory();
        inv.clear();
        inv.setItem(9, pendant);
        BeltPendantChecks.menu(player, 9);
        check(equipment.get(player, 3).equals(pendant), "menu necklace");
        var tablet = BotaniaItems.create("botania:mana_tablet");
        PortableMana.setStored(tablet, 8);
        inv.setItem(2, tablet);
        effects.tick(player);
        var speed = player.getPotionEffect(PotionEffectType.SPEED);
        check(speed != null && speed.getAmplifier() == 1 && speed.getDuration() == 80
                && PortableMana.stored(inv.getItem(2)) == 5, "wear speed II");
        effects.tick(player);
        check(PortableMana.stored(inv.getItem(2)) == 2, "debit between refreshes");
        var tick = Class.forName("net.minecraft.world.entity.LivingEntity").getDeclaredMethod("tickEffects");
        tick.setAccessible(true);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        for (int i = 0; i < 80; i++) {
            tick.invoke(handle);
            effects.tick(player);
        }
        check(!player.hasPotionEffect(PotionEffectType.SPEED) && PortableMana.stored(inv.getItem(2)) == 2, "short supply");
        PortableMana.setStored(tablet, 12);
        inv.setItem(2, tablet);
        effects.tick(player);
        BeltPendantChecks.menu(player, 7);
        for (int i = 0; i < 80; i++) {
            tick.invoke(handle);
            effects.tick(player);
        }
        check(!player.hasPotionEffect(PotionEffectType.SPEED) && PortableMana.stored(inv.getItem(2)) == 9,
                "unequip expiry");
    }

    private static void otherEffects(Player player) throws Exception {
        var book = BotaniaRuntime.recipes().brews();
        var eq = new BaubleEquipment();
        var effects = new BeltAndPendantEffects(eq);
        var inv = player.getInventory();
        inv.clear();
        var tablet = BotaniaItems.create("botania:mana_tablet");
        PortableMana.setStored(tablet, 30);
        inv.setItem(2, tablet);
        eq.set(player, 3, BrewItems.fill(BrewItems.PENDANT, book.get("botania:night_vision")));
        effects.tick(player);
        check(player.getPotionEffect(PotionEffectType.NIGHT_VISION).getDuration() == 385
                && PortableMana.stored(inv.getItem(2)) == 28, "night vision initial");
        var tick = Class.forName("net.minecraft.world.entity.LivingEntity").getDeclaredMethod("tickEffects");
        tick.setAccessible(true);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        for (int i = 0; i < 80; i++) tick.invoke(handle);
        effects.tick(player);
        check(player.getPotionEffect(PotionEffectType.NIGHT_VISION).getDuration() == 305, "night vision early refresh");
        tick.invoke(handle);
        effects.tick(player);
        check(player.getPotionEffect(PotionEffectType.NIGHT_VISION).getDuration() == 385, "night vision refresh at 304");
        eq.set(player, 3, BrewItems.fill(BrewItems.PENDANT, book.get("botania:feather_feet")));
        effects.tick(player);
        player.setFallDistance(12);
        effects.tick(player);
        check(player.getFallDistance() == 2.5f && PortableMana.stored(inv.getItem(2)) == 4, "feather feet effect/debit");
        eq.set(player, 3, null);
        var clear = BrewItems.fill("botania:vial", book.get("botania:clear"));
        inv.setItemInMainHand(clear);
        player.startUsingItem(EquipmentSlot.HAND);
        player.completeUsingActiveItem();
        player.setFallDistance(12);
        effects.tick(player);
        check(!player.hasPotionEffect(PotionEffectType.NIGHT_VISION) && player.getFallDistance() == 12, "absolution");

        // Exercise the native spawn predicate at an illuminated candidate with and without the brew.
        var world = player.getWorld();
        var loc = new Location(world, 648.5, world.getMaxHeight() - 18, 641.5);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, loc.x(), loc.y(), loc.z());
        SnowflakeChecks.connect(player);
        long time = world.getTime();
        try (var rules = new NativeBrews()) {
            world.setTime(6000);
            var placements = Class.forName("net.minecraft.world.entity.SpawnPlacements");
            var method = java.util.Arrays.stream(placements.getMethods())
                    .filter(m -> m.getName().equals("checkSpawnRules")).findFirst().orElseThrow();
            var level = world.getClass().getMethod("getHandle").invoke(world);
            Class<?>[] params = method.getParameterTypes();
            var zombie = Class.forName("net.minecraft.world.entity.EntityTypes").getField("ZOMBIE").get(null);
            var natural = params[2].getField("NATURAL").get(null);
            var pos = params[3].getConstructor(int.class, int.class, int.class)
                    .newInstance(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            var random = params[4].getMethod("create", long.class).invoke(null, 264L);
            check(!(boolean) method.invoke(null, zombie, level, natural, pos, random), "daylight control");
            eq.set(player, 3, BrewItems.fill(BrewItems.PENDANT, book.get("botania:bloodthirst")));
            PortableMana.setStored(tablet, 40);
            inv.setItem(2, tablet);
            effects.tick(player);
            check((boolean) method.invoke(null, zombie, level, natural, pos, random)
                    && PortableMana.stored(inv.getItem(2)) == 33, "bloodthirst daylight");
            eq.set(player, 3, BrewItems.fill(BrewItems.PENDANT, book.get("botania:emptiness")));
            effects.tick(player);
            check(!(boolean) method.invoke(null, zombie, level, natural, pos, random), "emptiness precedence");
        } finally {
            world.setTime(time);
            SnowflakeChecks.disconnect(player);
        }
    }

    static void checkModels(Path root) throws Exception {
        // CE writes transparent carriers as empty models. Each glass needs its own display item.
        for (String glass : List.of("elf_glass", "mana_glass", "bifrost", "bifrost_perm")) {
            var path = root.resolve("assets/botania/items/render/" + glass + ".json");
            check(Files.readString(path).contains("botania:block/" + glass), "Invisible glass " + glass);
        }
        var modelDir = root.resolve("assets/botania/models");
        for (var expected : java.util.Map.of("brewery", 9, "avatar", 6, "bellows", 4,
                "hourglass", 5, "teru_teru_bozu", 3).entrySet()) {
            var id = expected.getKey();
            var model = JsonParser.parseString(Files.readString(modelDir.resolve("block/" + id + ".json"))).getAsJsonObject();
            var elements = model.getAsJsonArray("elements");
            check(elements.size() == expected.getValue(), "Missing geometry " + id);
            check(Files.readString(modelDir.resolve("item/" + id + ".json")).contains("botania:block/" + id), "Flat icon " + id);
            for (var element : elements) {
                var box = element.getAsJsonObject();
                check(box.getAsJsonArray("from").get(1).getAsDouble() >= 0, "Buried geometry " + id);
                check(box.getAsJsonObject("faces").size() == 6, "Open geometry " + id);
                for (var face : box.getAsJsonObject("faces").entrySet()) {
                    for (var uv : face.getValue().getAsJsonObject().getAsJsonArray("uv")) {
                        check(uv.getAsDouble() >= 0 && uv.getAsDouble() <= 16, "Invalid UV " + id);
                    }
                }
            }
        }
        Path items = root.resolve("assets/botania/items");
        for (String id : List.of("brew_vial", "brew_flask", "blood_pendant", "incense_stick")) {
            var model = JsonParser.parseString(Files.readString(items.resolve(id + ".json")))
                    .getAsJsonObject().getAsJsonObject("model");
            if (id.equals("blood_pendant") || id.equals("incense_stick")) {
                check(model.getAsJsonArray("tints").get(1).getAsJsonObject().get("default").getAsInt() == (id.equals("incense_stick") ? 0x989898 : 0xC6000E),
                        "blank tint " + id);
                continue;
            }
            var stages = model.getAsJsonArray("entries");
            check(stages.size() == (id.equals("brew_vial") ? 3 : 5), "sip model count");
            for (int i = 0; i < stages.size(); i++) {
                var stage = stages.get(i).getAsJsonObject();
                var tinted = stage.getAsJsonObject("model");
                check(stage.get("threshold").getAsInt() == i+1
                        && tinted.get("model").getAsString().equals("botania:item/" + id + "_" + (i+1))
                        && tinted.getAsJsonArray("tints").size() == 2, "sip model " + i);
            }
        }
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Brewery check failed: " + reason);
    }
}
