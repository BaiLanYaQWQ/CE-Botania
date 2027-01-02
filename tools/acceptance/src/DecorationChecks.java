package acceptance;

import com.google.gson.JsonParser;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.type.Gate;
import org.bukkit.block.data.type.Slab;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Seed a real CE world with the old registry, then exercise the same save on two cold starts. */
final class DecorationChecks {
    static final List<String> QUARTZ = List.of("blaze", "dark", "elf", "lavender", "mana", "red", "sunny");
    private static final UUID PLAYER = UUID.fromString("0ea9c4e0-1870-4e3d-9a4d-640a6ee549d9");
    private static final BlockPos POOL = new BlockPos(768, 100, 768);
    private static final List<String> CARRIED = List.of("azulejo_5", "mana_glass_pane",
            "dreamwood_fence_gate", "potted_endoflame", "mana_quartz_slab", "potted_red_mystical_flower");

    private static Map<String, String> replacements(JavaPlugin plugin) throws Exception {
        var ids = new TreeMap<String, String>();
        try (var reader = new InputStreamReader(plugin.getResource("fixtures/retired_blocks.json"), StandardCharsets.UTF_8)) {
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(group ->
                group.getValue().getAsJsonArray().forEach(name -> {
                    String old = "botania:" + name.getAsString();
                    check(ids.put(old, group.getKey()) == null, "Duplicate migration " + old);
                }));
        }
        return ids;
    }

    static void registry(JavaPlugin plugin, World world) throws Exception {
        var removed = replacements(plugin);
        var blocks = CraftEngineBlocks.loadedBlocks();
        check(blocks.keySet().stream().filter(k -> k.namespace().equals("botania")).count() == 280,
                "Wrong Botania block count");
        check(blocks.keySet().stream().noneMatch(k -> k.namespace().equals("botania") && k.value().contains("floating_")),
                "Unexpected floating flower in lightweight pack");
        for (var id : removed.keySet()) {
            check(!blocks.containsKey(Key.of(id)) && CraftEngineItems.byId(id) == null, "Retired ID registered " + id);
        }
        // Snapshot the actual CE registry for tools/audit_blocks.py, including variant carriers.
        var snapshot = new TreeMap<String, List<String>>();
        blocks.forEach((key, definition) -> {
            if (!key.namespace().equals("botania")) return;
            snapshot.put(key.asString(), definition.variantProvider().states().stream()
                    .map(state -> state.visualBlockState().getAsString()).sorted().toList());
        });
        Files.writeString(java.nio.file.Path.of("cebotania-blocks.json"), new com.google.gson.Gson().toJson(snapshot));
        for (var id : List.of("elf_glass", "mana_glass", "bifrost", "bifrost_perm")) {
            var glass = blocks.get(Key.of("botania", id)).variantProvider().states().iterator().next();
            check(glass.visualBlockState().getAsString().contains("azalea_leaves[")
                    && "FALSE".equalsIgnoreCase(glass.settings().canOcclude().toString()), "Opaque glass " + id);
        }
        for (var sample : Map.of("elf_glass", 15, "white_shiny_flower", 15, "red_mushroom", 3,
                "glimmering_livingwood", 12, "glimmering_stripped_livingwood", 8, "prism", 15).entrySet()) {
            var state = blocks.get(Key.of("botania", sample.getKey())).variantProvider().states().iterator().next();
            check(state.settings().luminance() == sample.getValue(), "Wrong luminance " + sample.getKey());
            if (sample.getKey().equals("prism")) {
                var prismStates = blocks.get(Key.of("botania", "prism")).variantProvider().states();
                check(prismStates.stream().anyMatch(s -> s.settings().luminance() == 15)
                        && prismStates.stream().anyMatch(s -> s.visualBlockState().getAsString().contains("sugar_cane")),
                        "Opaque prism");
            }
        }
        var soil = blocks.get(Key.of("botania:enchanted_soil")).variantProvider().states().iterator().next();
        var sounds = soil.settings().sounds();
        for (var event : List.of("place", "break", "step", "fall", "hit")) {
            // 26.9.2 returns SoundData, newer CE versions return Optional<SoundData>.
            Object sound = sounds.getClass().getMethod(event + "Sound").invoke(sounds);
            if (sound instanceof java.util.Optional<?> option) sound = option.orElseThrow();
            check(sound.getClass().getMethod("id").invoke(sound).toString().equals("minecraft:block.grass." + event),
                    "Wrong soil sound " + sound);
        }
        plugin.getLogger().info("CE_ACCEPT GLASS transparent=4 enchanted_soil=grass");
        var player = TabletChecks.createPlayer(world);
        var wood = BotaniaItems.create("botania:livingwood");
        var rock = BotaniaItems.create("botania:livingrock");
        var wooden = Bukkit.craftItem(new ItemStack[]{wood, wood, wood, null, null, null, null, null, null}, world, player);
        var stone = Bukkit.craftItem(new ItemStack[]{rock, rock, rock, null, null, null, null, null, null}, world, player);
        check(wooden.getAmount() == 6 && BotaniaItems.isAny(wooden, "botania:livingwood_slab"), "Livingwood slab recipe");
        check(stone.getAmount() == 6 && BotaniaItems.isAny(stone, "botania:livingrock_slab"), "Livingrock slab recipe");
        var pool = Bukkit.craftItem(new ItemStack[]{stone, null, stone, stone, stone, stone, null, null, null}, world, player);
        check(BotaniaItems.isAny(pool, "botania:diluted_pool"), "Diluted pool recipe");
        var bellows = Bukkit.craftItem(new ItemStack[]{wooden, wooden, wooden, BotaniaItems.create("botania:rune_air"),
                new ItemStack(Material.LEATHER), null, wooden, wooden, wooden}, world, player);
        check(BotaniaItems.isAny(bellows, "botania:bellows"), "Bellows recipe");
        for (var kind : QUARTZ) {
            var quartz = BotaniaItems.create("botania:quartz_" + (kind.equals("elf") ? "elven" : kind));
            var block = Bukkit.craftItem(new ItemStack[]{quartz, quartz, null, quartz, quartz, null, null, null, null}, world, player);
            check(BotaniaItems.isAny(block, "botania:" + kind + "_quartz"), "Quartz block " + kind);
        }
        var glass = BotaniaItems.create("botania:mana_glass");
        var pane = Bukkit.craftItem(new ItemStack[]{glass, glass, glass, glass, glass, glass, null, null, null}, world, player);
        check(pane.isEmpty(), "Retired pane recipe still active");
        plugin.getLogger().info("CE_ACCEPT DECORATIONS blocks=280 retired=" + removed.size()
                + " recipes=slabs,pool,bellows,7_quartz pane=absent");
    }

    private static void seedFurniture(org.bukkit.Location site, String id, String variant, CompoundTag data) {
        var furniture = CraftEngineFurniture.place(site.clone().add(.5, 0, .5), Key.of("botania", id), variant, false);
        check(furniture != null, "旧家具放置 " + id);
        furniture.controller.loadCustomData(data);
        furniture.setUnsaved();
    }

    static void migration(JavaPlugin plugin, World world, boolean seed, Consumer<String> finish) throws Exception {
        check(world.getName().equals("acceptance"), "Migration fixtures require the disposable acceptance world");
        var mapping = replacements(plugin);
        var file = world.getWorldFolder().toPath().resolve("decorations.txt");
        var ids = seed ? mapping.keySet().stream().filter(k -> CraftEngineBlocks.byId(Key.of(k)) != null).toList()
                : Files.readAllLines(file);
        check(ids.isEmpty() || ids.size() == 164 || ids.size() == 330, "Unexpected baseline registry " + ids.size());
        if (seed) {
            Files.write(file, ids, StandardOpenOption.CREATE_NEW);
            // This chunk loads before CeBotania next starts. Other fixtures load on demand.
            world.setChunkForceLoaded(48, 48, true);
        }
        check(world.isChunkForceLoaded(48, 48), "Missing startup chunk ticket");
        for (int x = 48; x <= 51; x++) {
            for (int z = 48; z <= 50; z++) world.addPluginChunkTicket(x, z, plugin);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                if (ids.isEmpty()) {
                    // Recent lightweight test installations have already removed every retired ID.
                    var at = new org.bukkit.Location(world, 48*16 + 1, world.getMaxHeight() - 26, 48*16 + 3);
                    if (seed) {
                        int index = 0;
                        for (var id : List.of("drum_wild", "drum_canopy", "drum_gathering", "forest_eye", "ender_eye_block", "spawner_claw")) {
                            check(CraftEngineBlocks.place(at.clone().add(index++ * 2, 0, 3), Key.of("botania", id), false),
                                    "legacy " + id);
                        }
                        var fixtures = List.of("hourglass", "avatar", "animated_torch", "red_double_flower", "red_double_flower");
                        for (int i = 0; i < fixtures.size(); i++) {
                            var b = at.getBlock().getRelative(i*2, 0, 0);
                            b.getRelative(0, -1, 0).setType(Material.DIRT);
                            check(CraftEngineBlocks.place(b.getLocation(), Key.of("botania:" + fixtures.get(i)), false), "legacy device");
                        }
                        at.getBlock().getRelative(8, 1, 0).setType(Material.STONE);
                        var machines = List.of("mana_detector", "mana_distributor", "mana_void", "turntable",
                                "open_crate", "crafty_crate", "manastar");
                        for (int i = 0; i < machines.size(); i++) {
                            var block = at.getBlock().getRelative(i * 2, 0, 6);
                            block.getRelative(0, -1, 0).setType(i == 3 ? Material.REDSTONE_BLOCK : Material.DIRT);
                            check(CraftEngineBlocks.place(block.getLocation(), Key.of("botania:" + machines.get(i)), false),
                                    "legacy " + machines.get(i));
                        }
                        boolean furniture = CraftEngineFurniture.byId(Key.of("botania:mana_spreader")) != null;
                        var rotating = at.clone().add(6, 1, 6);
                        if (furniture) seedFurniture(rotating, "mana_spreader", "ground", new CompoundTag());
                        else check(CraftEngineBlocks.place(rotating, Key.of("botania:mana_spreader"), false), "legacy rotating spreader");
                        // Use only 1.0.8 entry points while the probe runs on the old plugin.
                        check(CraftEngineBlocks.place(at.clone().add(6, 0, 11), Key.of("botania:cell_block"), false), "legacy cell");
                        // Keep the charged spark out of transfer range of the altar and spreaders.
                        var poolAt = at.clone().add(10, 9, 11);
                        check(CraftEngineBlocks.place(poolAt, Key.of("botania:mana_pool"), false), "legacy pool");
                        var pool = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(
                                new BlockPos(poolAt.getBlockX(), poolAt.getBlockY(), poolAt.getBlockZ())).controller
                                .get(ManaPoolController.class, 0);
                        pool.setMana(23456);
                        pool.toggleTransferMode();
                        pool.installSpark();
                        var altarAt = at.clone().add(13, 0, 11);
                        check(CraftEngineBlocks.place(altarAt, Key.of("botania:runic_altar"), false), "legacy altar");
                        var altar = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(
                                new BlockPos(altarAt.getBlockX(), altarAt.getBlockY(), altarAt.getBlockZ())).controller
                                .get(net.bailanya.cebotania.block.RunicAltarController.class, 0);
                        for (var id : List.of("rune_earth", "rune_winter", "mana_diamond", "mana_diamond")) {
                            check(altar.addItem(BotaniaItems.create("botania:" + id)), "legacy ingredient");
                        }
                        check(altar.insert(5001) == 5001, "legacy altar charge");
                        var dry = at.clone().add(0, 0, 11);
                        var wet = dry.clone().add(2, 0, 0);
                        var contents = new CompoundTag();
                        var petals = new CompoundTag();
                        petals.putByte("water", (byte) 1);
                        petals.putString("items", "botania:white_petal,botania:red_petal");
                        contents.put("cebotania:apothecary", petals);
                        if (furniture) {
                            seedFurniture(dry, "apothecary_default", "ground", new CompoundTag());
                            seedFurniture(wet, "apothecary_default", "water", contents);
                        } else {
                            check(CraftEngineBlocks.place(dry, Key.of("botania:apothecary_default"), false), "legacy basin");
                            check(CraftEngineBlocks.place(wet, Key.of("botania:apothecary_default_water"), false), "legacy water");
                            var basin = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(
                                    new BlockPos(wet.getBlockX(), wet.getBlockY(), wet.getBlockZ())).controller
                                    .get(net.bailanya.cebotania.block.ManaBlockController.class, 0);
                            basin.loadCustomData(contents);
                            basin.blockEntity().world.blockEntityChanged(basin.blockEntity().pos);
                        }
                        int n = 0;
                        for (var name : List.of("mana_spreader", "redstone_spreader", "elven_spreader", "gaia_spreader")) {
                            var site = at.clone().add(3 * n++, 0, 15);
                            // 隔开发射器，避免加载期间正常接力改变待核对的缓存。
                            site.getBlock().getRelative(-1, 0, 0).setType(Material.STONE);
                            var tag = new CompoundTag();
                            var data = new CompoundTag();
                            data.putString("bound", "1,2,3");
                            tag.put("cebotania:spreader", data);
                            if (furniture) {
                                data.putString("facing", "WEST");
                                data.putLong("mana", 900 + n);
                                seedFurniture(site, name, "ground", tag);
                                continue;
                            }
                            var def = CraftEngineBlocks.byId(Key.of("botania", name));
                            var west = def.variantProvider().states().stream()
                                    .filter(s -> s.get(def.getProperty("facing")) == net.momirealms.craftengine.core.util.Direction.WEST)
                                    .findFirst().orElseThrow();
                            check(CraftEngineBlocks.place(site, west, false), "legacy " + name);
                            var device = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(
                                    new BlockPos(site.getBlockX(), site.getBlockY(), site.getBlockZ())).controller
                                    .get(net.bailanya.cebotania.block.ManaBlockController.class, 0);
                            device.loadCustomData(tag);
                            check(device.insert(900 + n) == 900 + n, "legacy charge " + name);
                        }
                    } else {
                        EcologyChecks.verifyUpgrade(plugin, at.clone().add(0,0,3));
                        MachineBodyChecks.verifyUpgrade(plugin, at);
                        GardenChecks.verifyUpgrade(plugin, at.clone().add(6, 0, 11));
                        ApothecaryChecks.verifyUpgrade(plugin, at.clone().add(0, 0, 11));
                        DeviceChecks.verifyUpgrade(world, at);
                        AutomationChecks.verifyUpgrade(world, at.clone().add(0, 0, 6));
                        plugin.getLogger().info("CE_ACCEPT AUTOMATION_SAVE restored=7 crate=pattern,stack turntable=speed,angle");
                    }
                    plugin.getLogger().info("CE_ACCEPT DEVICE_SAVE mode=" + (seed ? "seed" : "verify"));
                    finish.accept(null);
                    return;
                }
                exerciseSave(world, ids, mapping, seed);
                plugin.getLogger().info("CE_ACCEPT DECORATION_SAVE mode=" + (seed ? "seed" : "verify")
                        + " placed=" + ids.size() + " stored=" + ids.size() + " player=" + CARRIED.size()
                        + " ender=1 forced=true gate=east,open slab=top,waterlogged pots=16 pool=12345");
                finish.accept(null);
            } catch (Exception | LinkageError ex) {
                plugin.getLogger().log(Level.SEVERE, "Decoration upgrade check failed", ex);
                finish.accept(ex.toString());
            }
        }, 12L);
    }

    private static void exerciseSave(World world, List<String> ids, Map<String, String> mapping, boolean seed)
            throws Exception {
        var player = TabletChecks.createPlayer(world, PLAYER);
        if (!seed) {
            player.loadData();
            // The saved player has no network login. Dispatch through this plugin's registered join handlers.
            var join = new PlayerJoinEvent(player, (Component) null);
            for (var listener : join.getHandlers().getRegisteredListeners()) {
                if (listener.getPlugin().getName().equals("CeBotania")) listener.callEvent(join);
            }
        }
        for (int i = 0; i < CARRIED.size(); i++) {
            var id = "botania:" + CARRIED.get(i);
            if (seed) {
                var stack = BotaniaItems.create(id, i + 2);
                stack.editMeta(meta -> meta.customName(Component.text(id)));
                player.getInventory().setItem(i, stack);
            } else {
                var stack = player.getInventory().getItem(i);
                check(BotaniaItems.isAny(stack, mapping.getOrDefault(id, id)) && stack.getAmount() == i + 2
                        && Component.text(id).equals(stack.getItemMeta().customName()), "Player stack " + id + " -> " + stack);
            }
        }
        var ender = player.getEnderChest();
        if (seed) ender.setItem(17, BotaniaItems.create("botania:dreamwood_fence", 29));
        else {
            var stack = ender.getItem(17);
            check(BotaniaItems.isAny(stack, mapping.get("botania:dreamwood_fence")) && stack.getAmount() == 29,
                    "Lost ender chest stack " + stack);
        }
        player.saveData();
        for (int start = 0; start < ids.size(); start += 27) {
            Block barrel = world.getBlockAt(770 + start / 27, 100, 768);
            if (seed) barrel.setType(Material.BARREL, false);
            var inventory = ((Container) barrel.getState()).getInventory();
            if (!seed) player.openInventory(inventory);
            for (int slot = 0; slot < 27 && start + slot < ids.size(); slot++) {
                var id = ids.get(start + slot);
                if (seed) inventory.setItem(slot, BotaniaItems.create(id, slot + 1));
                else {
                    var stack = inventory.getItem(slot);
                    var expected = id.endsWith("_buried_petals") ? id.replace("_buried_petals", "_petal") : mapping.get(id);
                    check(BotaniaItems.isAny(stack, expected) && stack.getAmount() == slot + 1,
                            "Barrel stack " + id + " -> " + stack);
                }
            }
            if (!seed) player.closeInventory();
        }
        for (int i = 0; i < ids.size(); i++) {
            var id = ids.get(i);
            var b = world.getBlockAt(768 + i % 24 * 2, 100, 772 + i / 24 * 2);
            if (seed) {
                b.getRelative(0, -1, 0).setType(Material.STONE, false);
                var state = CraftEngineBlocks.byId(Key.of(id)).variantProvider().states().stream()
                        .filter(s -> !id.equals("botania:mana_quartz_slab") ||
                                (s.getPropertiesAsString().contains("type=top") && s.getPropertiesAsString().contains("waterlogged=true")))
                        .filter(s -> !id.equals("botania:livingwood_fence_gate") ||
                                (s.getPropertiesAsString().contains("facing=east") && s.getPropertiesAsString().contains("open=true")
                                        && s.getPropertiesAsString().contains("powered=false")))
                        .findFirst().orElseThrow();
                check(b.getType().isAir() && CraftEngineBlocks.place(b.getLocation(), state, false), "Place " + id);
            }
            verifyBlock(b, seed ? id : mapping.get(id), id);
            if (!seed && id.equals("botania:mana_quartz_slab")) {
                var slab = (Slab) b.getBlockData();
                check(slab.getType() == Slab.Type.TOP && slab.isWaterlogged(), "Lost slab state " + slab);
            }
            if (!seed && id.equals("botania:livingwood_fence_gate")) {
                var gate = (Gate) b.getBlockData();
                check(gate.getFacing() == org.bukkit.block.BlockFace.EAST && gate.isOpen(), "Lost gate state " + gate);
            }
        }
        for (var color : org.bukkit.DyeColor.values()) {
            String id = "botania:potted_" + color.name().toLowerCase(java.util.Locale.ROOT) + "_mystical_flower";
            var b = world.getBlockAt(784 + color.ordinal(), 100, 768);
            if (seed) {
                b.getRelative(0, -1, 0).setType(Material.STONE, false);
                check(CraftEngineBlocks.place(b.getLocation(), Key.of(id), false), "Place " + id);
            }
            verifyBlock(b, id, id);
        }
        var pool = world.getBlockAt(POOL.x(), POOL.y(), POOL.z());
        if (seed) check(CraftEngineBlocks.place(pool.getLocation(), Key.of("botania:mana_pool"), false), "Place pool");
        var entity = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(POOL);
        var controller = entity.controller.get(ManaPoolController.class, 0);
        if (seed) controller.setMana(12345);
        check(controller.mana() == 12345, "Mana pool balance lost");
    }

    private static void verifyBlock(Block block, String expected, String old) {
        var state = BukkitAdaptor.adapt(block.getWorld()).storageWorld().getBlockStateAtIfLoaded(
                new BlockPos(block.getX(), block.getY(), block.getZ()));
        String actual = state == null || state.isEmpty() ? block.getType().getKey().asString() : state.owner().value().id().asString();
        check(expected.equals(actual), old + " expected " + expected + ", got " + actual + " at " + block.getLocation());
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
