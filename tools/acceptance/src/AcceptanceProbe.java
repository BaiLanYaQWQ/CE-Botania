package acceptance;

import net.bailanya.cebotania.block.AlfheimPortalBehavior;
import net.bailanya.cebotania.block.AlfheimPortalController;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.TerrasteelController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.flower.FlowerType;
import net.bailanya.cebotania.flower.FunctionalFlowers;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Item;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public final class AcceptanceProbe extends JavaPlugin {

    private static final int PORTAL_X = 528;
    private static final int PORTAL_Z = 528;
    private static final int MAX_FLOWER_CHUNKS = 16;
    private static final Key PORTAL_GATE = Key.of("botania:alfheim_portal_block");

    private boolean running;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender)
                || args.length > 1 || (args.length == 1 && !List.of("seed", "verify", "float-place", "float-remove", "wild").contains(args[0]))) {
            return false;
        }
        if (running) {
            getLogger().info("CE_ACCEPT RUNNING");
            return true;
        }

        running = true;
        getLogger().info("CE_ACCEPT START");
        if (Bukkit.getWorlds().isEmpty()) {
            finish("No test world is loaded");
            return true;
        }
        var world = Bukkit.getWorlds().getFirst();
        int blockStates = CraftEngineBlocks.loadedBlocks().entrySet().stream()
                .filter(entry -> "botania".equals(entry.getKey().namespace()))
                .mapToInt(entry -> entry.getValue().variantProvider().states().size())
                .sum();
        getLogger().info("CE_ACCEPT BOTANIA_BLOCK_STATES " + blockStates);
        try {
            if (args.length == 1 && args[0].equals("wild")) {
                new WildReloadChecks(this, world, this::finish).start();
                return true;
            }
            if (args.length == 1 && args[0].startsWith("float-")) {
                require(blockStates == 403, "Furniture changed CE block state count " + blockStates);
                FloatingChecks.run(this, world, args[0].equals("float-place"), this::finish);
                return true;
            }
            if (args.length == 1) {
                if (args[0].equals("verify")) require(blockStates == 403, "Unexpected upgraded registry " + blockStates);
                DecorationChecks.migration(this, world, args[0].equals("seed"), this::finish);
                return true;
            }
            require(blockStates == 403, "Expected 403 Botania states, found " + blockStates);
            FloatingChecks.loadSample(this, world);
            DecorationChecks.registry(this, world);
            GeneratingFlowerChecks.run(world);
            ThirdBatchFlowerChecks.run(world);
            FourthBatchFlowerChecks.run(world);
            GeneratingFlowerChecks.liveTnt(this, world, () -> EcologyChecks.run(this, world, () -> {
                try {
                    MachineBodyChecks.run(this, world,
                            () -> GardenChecks.run(this, world,
                                    () -> ManaPumpChecks.run(this, world,
                                            () -> runDeviceChecks(world), this::finish),
                                    this::finish), this::finish);
                } catch (Exception failure) { finish(failure.toString()); }
            }, this::finish), this::finish);
        } catch (Exception e) {
            getLogger().log(java.util.logging.Level.SEVERE, "Acceptance error", e);
            finish(e.toString());
        }
        return true;
    }

    private void runDeviceChecks(World world) {
        try {
            DeviceChecks.run(this, world, () -> {
                try {
                    RelicRingChecks.run(this, world, () -> runBlockChecks(world), this::finish);
                } catch (Exception failure) { finish(failure.toString()); }
            }, this::finish);
        } catch (Exception failure) {
            finish(failure.toString());
        }
    }

    private void runBlockChecks(World world) {
        try {
            PylonChecks.run(this, world, () -> {
                try {
                    PastureSeedChecks.run(this, world, () -> {
                        try {
                            checkBrokenSupports(world);
                        } catch (Exception failure) {
                            finish(failure.toString());
                        }
                    }, this::finish);
                } catch (Exception failure) {
                    finish(failure.toString());
                }
            }, this::finish);
        } catch (Exception failure) {
            finish(failure.toString());
        }
    }

    private void checkBrokenSupports(World world) throws ReflectiveOperationException {
        FloatingChecks.checkRemoved(this, world);
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(org.bukkit.GameMode.SURVIVAL);
        var blocks = new ArrayList<Block>();
        var ids = List.of("mana_pylon", "mana_pool", "livingwood", "potted_red_mystical_flower", "red_mystical_flower");
        for (int i = 0; i < ids.size(); i++) {
            var pos = new BlockPos(PORTAL_X + 48 + i * 2, 180, PORTAL_Z);
            var soil = world.getBlockAt(pos.x(), pos.y()-1, pos.z());
            soil.setType(Material.DIRT);
            place(world, pos, ids.get(i), blocks);
            require(player.breakBlock(soil), "support not broken for " + ids.get(i));
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                for (int i = 0; i < blocks.size()-1; i++) {
                    var state = CraftEngineBlocks.getCustomBlockState(blocks.get(i));
                    require(state != null && state.owner().value().id().equals(Key.of("botania", ids.get(i))),
                            "breaking support removed " + ids.get(i));
                    CraftEngineBlocks.remove(blocks.get(i));
                }
                require(!CraftEngineBlocks.isCustomBlock(blocks.getLast()), "unsupported planted flower survived");
                getLogger().info("CE_ACCEPT SUPPORT pylon,pool,livingwood,pot=retained ground_flower=removed");
                validatePortalsOnTradeTick(world);
            } catch (Exception e) { finish(e.toString()); }
        }, 3L);
    }

    private void validatePortalsOnTradeTick(World world) {
        // Match the portal controller's five-tick trade cadence.
        if (Bukkit.getCurrentTick() % 5 != 0) {
            Bukkit.getScheduler().runTaskLater(this, () -> validatePortalsOnTradeTick(world), 1L);
            return;
        }
        try {
            GaiaGuardianChecks.run(this, world);
            checkSolidMachines(world);
            checkMarimorphosis(world);
            PoolChecks.run(world);
            getLogger().info("CE_ACCEPT POOLS variants=4 collision=upstream outline=height support=cobweb capacities=1000000,1000000,10000,1000000"
                    + " finite_transfer=both diluted_legacy=true creative_full_charge=tablet,both_rings");
            TabletChecks.run(world);
            var lexicon = ((net.bailanya.cebotania.CeBotaniaPlugin) Bukkit.getPluginManager()
                    .getPlugin("CeBotania")).lexicon();
            getLogger().info("CE_ACCEPT LEXICON " + LexiconChecks.run(lexicon));
            ArmorChecks.run(world);
            CorrectionPixieChecks.run(world);
            BeltPendantChecks.run(world);
            getLogger().info("CE_ACCEPT CLOUD_AMULETS " + CloudAmuletChecks.run(world));
            getLogger().info("CE_ACCEPT WORN_ACCESSORIES " + WornAccessoryChecks.run(world));
            getLogger().info("CE_ACCEPT TRAVEL_SASHES " + TravelSashChecks.run(world));
            getLogger().info("CE_ACCEPT ACCESSORIES legacy=1.0.3 ring_bytes=identical slots=8 persistence=true death=true sash=forward,jump,step,fall,mana girdle=normal,explosion pendants=extinguish,direct_fire,lava,unequip,nonfire");
            getLogger().info("CE_ACCEPT CORRECTION_PIXIE full_inventory=exact_swap native_mining=start,abort glass=offhand both_slots=true pixie_chance=25,82,100,82,57,0 summoned=true unequipped=true");
            getLogger().info("CE_ACCEPT ARMOR pieces=16 discounts=10,10,20,40 repair=true migration=true terra_regen=true skies=true crafting=upgrade,ink,wills critical=true pixie=true");
            getLogger().info("CE_ACCEPT TABLET capacity=500000 rate=1000 directions=both tint=empty,half,full,legacy"
                    + " item_serialization=true direction_persistence=true transfer_bounds=true"
                    + " wand=true dispenser=true despawn=true offhand_repair=true");
            getLogger().info("CE_ACCEPT MANA_RINGS capacities=500000,2000000 directions=both"
                    + " bar_cycle=empty,half,full,half,empty legacy_bar=true equipped_repair=true switching=true inventory_priority=true menu=true craft_mana=true");
            getLogger().info("CE_ACCEPT AURA_RINGS cadence=50,10 packet=5 slots=independent"
                    + " recipient_order=inventory,offhand,equipped unequipped=true full=true");
            UtilityRingChecks.run(world);
            ManaEnchanterChecks.run(world);
            getLogger().info("CE_ACCEPT MINING_RING haste=2 native_mining_speed=true swing_cost=5"
                    + " duplicate_cost=10 split_source=true insufficient=true unequipped=true external_haste_preserved=true");
            getLogger().info("CE_ACCEPT WATER_RING real_water=true conduit=1 dolphins_grace=1 cost_per_tick=3"
                    + " duplicate_cost=3 grace_ticks=60 grace_survives_unequip=true never_sufficient=true"
                    + " leave_water=true unequipped=true temperance=true split_source=true external_conduit_preserved=true"
                    + " mixed_slot_order=true");
            int spreaders = SpreaderChecks.run(world);
            getLogger().info("CE_ACCEPT SPREADERS states=" + spreaders + " collision=upstream model=aim stored=1000,6400");
            StepChecks.run(world);
            PickaxeChecks.run(world);
            ElementiumToolChecks.run(world);
            getLogger().info("CE_ACCEPT ELEMENTIUM_TOOLS craft=axe,shovel,shears heads=enchanting_table,victim_profile,loot,offhand shovel=2x25x2,protection,drops shears=5ticks,12blocks,cancel,wool mana_per_wear=60,60,30 repair=120,120,60");
            getLogger().info("CE_ACCEPT FLOWER_SUPPLIES " + FlowerSupplyChecks.run(world));
            getLogger().info("CE_ACCEPT VITREOUS_PICK uses=125 speed=4.8 tier=wood silk=glass,panes stone=cobblestone final_use=true cancelled_drop=true mana_per_wear=160");
            BowChecks.run(world);
            BreweryChecks.run(world);
            getLogger().info("CE_ACCEPT PRODUCTION " + ProductionChecks.run(world));
            SurvivalSupplyChecks.run(world);
            getLogger().info("CE_ACCEPT SURVIVAL_SUPPLIES end_bottle=hand,dispenser priority=water,breath tiara=crafted"
                    + " lotuses=8000,100000,empty,full,diluted,creative spectranthemum=partial,full,complete");
            HeldRelicChecks.run(world);
            getLogger().info("CE_ACCEPT HELD_RELICS dice=legacy,six,gifts,player_reload fruit=500/tick,named,legacy"
                    + " eye=40ticks,dimension,cost,owner key=partial,resume,20,150_each,launch,hit,terrain_intact,cleanup");
            getLogger().info("CE_ACCEPT BREWERY recipes=20 infusable=15 spreader=true vial=4000,4 flask=8000,6 pendant=40000 speed_II=3/tick insufficient=held,expired unequipped=expired saved=true night_vision=385,305,304 feather_feet=2.5 absolution=cleared bloodthirst=daylight emptiness=priority");
            getLogger().info("CE_ACCEPT BOWS charge=20,10 durability=500 crystal=200,infinity=100 normal_arrow=retained special_ammo=preferred,consumed empty,insufficient,cancelled,legacy,twig_repair=ok");
            getLogger().info("CE_ACCEPT PICKAXES durability=720 speed=6.2,1 harvest=diamond migration=true torches=order,cooldown,offhand,wall,creative,cancel drops=normal,sneaking,silk,ore,last_use");
            getLogger().info("CE_ACCEPT DEVICE_PLACEMENT avatar=4 torch=4 timer=1 wet,dry collision=upstream");
            getLogger().info("CE_ACCEPT STEPS slabs=2 stairs=0 states=12 placement=bottom,top,double drops=2 waterlogged=true");
            var pots = PotChecks.run(world);
            var builder = BreweryChecks.createPlayer(world);
            checkPortal(world, true, builder);
            checkPortal(world, false, builder);
            checkTerrasteelBase(world, builder);
            checkNaturalFlowers(world);
            checkPackThenSparks(world, pots);
        } catch (Exception | LinkageError failure) {
            getLogger().log(Level.WARNING, "Acceptance check failed", failure);
            finish(failure.toString());
        }
    }

    private void checkPackThenSparks(World world, List<Key> pots) {
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                PotChecks.checkGeneratedModels(pots);
                getLogger().info("CE_ACCEPT BOW_MODELS livingwood=3 crystal=5 conditions,thresholds,textures=verified");
                getLogger().info("CE_ACCEPT POTTED_PLANTS count=" + pots.size()
                        + " collision=vanilla visual_models=verified vanilla_interactions=2");
                Bukkit.getScheduler().runTask(this, () -> MovementRingChecks.run(this, world, failure -> {
                    if (failure == null) {
                        MagnetRingChecks.run(this, world, error -> {
                            if (error == null) {
                                checkMirrorThenSparks(world);
                            } else {
                                finish(error);
                            }
                        });
                    } else {
                        finish(failure);
                    }
                }));
            } catch (Exception | LinkageError failure) {
                getLogger().log(Level.WARNING, "Generated plant model check failed", failure);
                Bukkit.getScheduler().runTask(this, () -> finish(failure.toString()));
            }
        });
    }

    private void checkMirrorThenSparks(World world) {
        MirrorChecks.run(this, world, failure -> {
            if (failure == null) {
                SparkChecks.run(this, world, sparkFailure -> {
                    if (sparkFailure != null) {
                        finish(sparkFailure);
                    } else {
                        SparkPlanetChecks.run(this, world, planetFailure -> {
                            if (planetFailure != null) {
                                finish(planetFailure);
                            } else {
                                PrismFlameChecks.run(this, world,
                                        () -> SnowflakeChecks.run(this, world, this::finish), this::finish);
                            }
                        });
                    }
                });
            } else {
                finish(failure);
            }
        });
    }

    private void checkPortal(World world, boolean alongX, BukkitServerPlayer builder) {
        String direction = alongX ? "X" : "Z";
        int y = world.getMaxHeight() - 16;
        var core = new BlockPos(PORTAL_X, y, PORTAL_Z);
        var blocks = new ArrayList<Block>();
        var drops = new ArrayList<Item>();
        try {
            place(world, core, "alfheim_portal", blocks);
            var coreBlock = blockAt(world, core);
            checkPortalCoreCollision(coreBlock, false);
            for (int side = -2; side <= 2; side++) {
                for (int height = 0; height <= 4; height++) {
                    if (isFrameBlock(side, height)) {
                        boolean glimmering = (side == 0 && height == 4)
                                || (Math.abs(side) == 2 && height == 2);
                        place(world, portalCell(core, alongX, side, height),
                                glimmering ? "glimmering_livingwood_log" : "livingwood_log", blocks);
                    }
                }
            }

            var storage = BukkitAdaptor.adapt(world).storageWorld();
            require(storage != null, "CraftEngine storage world is unavailable");
            var coreEntity = storage.getBlockEntityAtIfLoaded(core);
            var controller = coreEntity == null ? null
                    : coreEntity.controller.get(AlfheimPortalController.class, 0);
            require(controller != null, "Portal controller is unavailable");

            var interior = new ArrayList<Block>();
            for (int side = -1; side <= 1; side++) {
                for (int height = 1; height <= 3; height++) {
                    var block = blockAt(world, portalCell(core, alongX, side, height));
                    require(block.getType().isAir(), "Portal interior is occupied at " + block.getLocation());
                    interior.add(block);
                }
            }

            var pools = new ArrayList<ManaPoolController>();
            for (int offset : List.of(-3, 3)) {
                var poolPos = portalCell(core, alongX, offset, 0);
                place(world, poolPos, "mana_pool", blocks);
                place(world, portalCell(core, alongX, offset, 1), "natura_pylon", blocks);
                var pool = storage.getBlockEntityAtIfLoaded(poolPos).controller.get(ManaPoolController.class, 0);
                require(pool != null && pool.insert(150_000) == 150_000, "Portal fixture pool");
                pools.add(pool);
            }
            blocks.addAll(interior);
            require(BreweryChecks.click(builder, coreBlock.getLocation(), BotaniaItems.create(BotaniaItems.WAND))
                            && controller.isOpen(),
                    direction + " illustrated portal did not open with the forest wand");
            require(pools.stream().mapToLong(ManaPoolController::mana).sum() == 100_000,
                    direction + " portal did not consume 200,000 mana");

            for (var block : interior) {
                var state = CraftEngineBlocks.getCustomBlockState(block);
                require(state != null && !state.isEmpty() && PORTAL_GATE.equals(state.owner().value().id()),
                        direction + " portal missing gate block at " + block.getLocation());
                var axis = state.getProperty("along_x");
                require(axis != null && Boolean.valueOf(!alongX).equals(state.get(axis)),
                        direction + " portal has incorrect gate orientation at " + block.getLocation());
                checkCollision(block, false, direction + " portal gate");
            }

            checkPortalCoreCollision(coreBlock, true);
            var preexistingOutput = findTradeOutput(world, core);
            require(preexistingOutput.isEmpty(), "Portal fixture has preexisting dreamwood drops");
            Item inside = drop(world, portalCell(core, alongX, -1, 1), 1, drops);
            Item outside = drop(world, portalCell(core, !alongX, 1, 1), 1, drops);
            controller.serverTick();
            var outputItems = findTradeOutput(world, core);
            drops.addAll(outputItems);
            int output = outputItems.stream().mapToInt(item -> item.getItemStack().getAmount()).sum();
            require(!inside.isValid(),
                    direction + " portal should consume exactly one item from an off-center stack");
            require(outside.isValid() && outside.getItemStack().getAmount() == 1,
                    direction + " portal traded an item outside its plane");
            require(output == 1, direction + " portal produced " + output + " dreamwood, expected one");

            for (String material : List.of("ingot", "block")) {
                var stack = BotaniaItems.create("botania:manasteel_" + material);
                var where = center(world, portalCell(core, alongX, -1, 1));
                Item first = world.dropItem(where, stack);
                drops.add(first);
                controller.serverTick();
                require(!first.isValid(), "first payment still on ground");
                var saved = new net.momirealms.craftengine.libraries.nbt.CompoundTag();
                controller.saveCustomData(saved);
                controller.loadCustomData(saved);
                Item second = world.dropItem(center(world, portalCell(core, alongX, 1, 3)), stack);
                drops.add(second);
                controller.serverTick();
                require(!first.isValid() && !second.isValid(), "split payment not consumed");
                Item three = world.dropItem(where, stack.asQuantity(3));
                drops.add(three);
                controller.serverTick();
                require(!three.isValid(), "stacked portal payment");
                var products = world.getNearbyEntitiesByType(Item.class, where, 4).stream()
                        .filter(e -> BotaniaItems.isAny(e.getItemStack(), "botania:elementium_" + material)).toList();
                require(products.stream().mapToInt(e -> e.getItemStack().getAmount()).sum() == 2, "wrong elementium output");
                Item fourth = world.dropItem(where, stack);
                drops.add(fourth);
                controller.serverTick();
                var withRemainder = world.getNearbyEntitiesByType(Item.class, where, 4).stream()
                        .filter(e -> BotaniaItems.isAny(e.getItemStack(), "botania:elementium_" + material)).toList();
                require(!fourth.isValid() && withRemainder.stream().mapToInt(e -> e.getItemStack().getAmount()).sum() == 3,
                        "buffered odd remainder not credited");
                drops.addAll(withRemainder);
            }
            getLogger().info("CE_ACCEPT PORTAL_" + direction
                    + " wand=true frame=8+3 pools=2_at_distance_3 gates=9 trade=1 elementium_ingot,block=2:1 split,stacked,remainder outside_preserved=true core_collision=closed,open gate_collision=none");
        } finally {
            for (var item : drops) {
                item.remove();
            }
            for (var block : blocks.reversed()) {
                var state = CraftEngineBlocks.getCustomBlockState(block);
                if (state != null && !state.isEmpty()) {
                    CraftEngineBlocks.remove(block);
                }
            }
        }
    }

    private void checkTerrasteelBase(World world, BukkitServerPlayer builder) {
        var plate = new BlockPos(PORTAL_X + 8, world.getMaxHeight() - 16, PORTAL_Z + 8);
        var blocks = new ArrayList<Block>();
        var lapis = new ArrayList<Block>();
        var drops = new ArrayList<Item>();
        try {
            place(world, plate, "terra_plate", blocks);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    var pos = new BlockPos(plate.x() + dx, plate.y() - 1, plate.z() + dz);
                    if ((dx == 0) == (dz == 0)) {
                        place(world, pos, "livingrock", blocks);
                    } else {
                        var block = blockAt(world, pos);
                        require(block.getType().isAir(), "Occupied lapis fixture");
                        block.setType(Material.LAPIS_BLOCK, false);
                        lapis.add(block);
                    }
                }
            }
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var controller = storage.getBlockEntityAtIfLoaded(plate).controller.get(TerrasteelController.class, 0);
            require(controller != null && controller.insert(500_000) == 500_000, "Terrasteel fixture mana");
            var origin = center(world, plate);
            for (String material : List.of("manasteel_ingot", "mana_diamond", "mana_pearl")) {
                drops.add(world.dropItem(origin, BotaniaItems.create("botania:" + material)));
            }
            var centerBlock = world.getBlockAt(plate.x(), plate.y() - 1, plate.z());
            var edgeBlock = lapis.getFirst();
            CraftEngineBlocks.remove(centerBlock, false);
            edgeBlock.setType(Material.AIR, false);
            place(world, new BlockPos(edgeBlock.getX(), edgeBlock.getY(), edgeBlock.getZ()), "livingrock", blocks);
            centerBlock.setType(Material.LAPIS_BLOCK, false);
            lapis.add(centerBlock);

            var held = new ItemStack(Material.STICK);
            var site = blockAt(world, plate).getLocation();
            require(BreweryChecks.click(builder, site, held) && controller.mana() == 500_000
                            && drops.stream().allMatch(Item::isValid),
                    "The plate accepted a swapped center and edge");

            centerBlock.setType(Material.AIR, false);
            lapis.remove(centerBlock);
            CraftEngineBlocks.remove(edgeBlock, false);
            edgeBlock.setType(Material.LAPIS_BLOCK, false);
            place(world, new BlockPos(plate.x(), plate.y() - 1, plate.z()), "livingrock", blocks);

            require(BreweryChecks.click(builder, site, held) && controller.mana() == 0
                            && drops.stream().noneMatch(Item::isValid),
                    "The plate rejected the illustrated base");
            var products = world.getNearbyEntitiesByType(Item.class, origin, 2).stream()
                    .filter(item -> BotaniaItems.isAny(item.getItemStack(), "botania:terrasteel_ingot")).toList();
            drops.addAll(products);
            require(products.size() == 1 && products.getFirst().getItemStack().getAmount() == 1,
                    "The illustrated base did not produce one terrasteel ingot");
            getLogger().info("CE_ACCEPT TERRASTEEL_BASE livingrock=5 lapis=4 swapped_center_and_edge=rejected output=1");
        } finally {
            drops.forEach(Item::remove);
            for (var block : blocks.reversed()) {
                var state = CraftEngineBlocks.getCustomBlockState(block);
                if (state != null && !state.isEmpty()) {
                    CraftEngineBlocks.remove(block, false);
                }
            }
            for (var block : lapis) {
                if (block.getType() == Material.LAPIS_BLOCK) {
                    block.setType(Material.AIR, false);
                }
            }
        }
    }

    private void checkSolidMachines(World world) {
        var fixtures = List.of("mana_pylon", "natura_pylon", "gaia_pylon", "terra_plate");
        int y = world.getMaxHeight() - 16;
        var blocks = new ArrayList<Block>();
        try {
            for (int i = 0; i < fixtures.size(); i++) {
                var id = fixtures.get(i);
                var pos = new BlockPos(PORTAL_X + 8 + i * 2, y, PORTAL_Z);
                place(world, pos, id, blocks);
                var block = blockAt(world, pos);
                var state = CraftEngineBlocks.getCustomBlockState(block);
                require(state != null && !state.isEmpty() && Key.of("botania", id).equals(state.owner().value().id()),
                        "Wrong custom state for " + id + " at " + block.getLocation());
                checkCollision(block, true, id);
            }
            getLogger().info("CE_ACCEPT MACHINE_COLLISIONS mana_pylon,natura_pylon,gaia_pylon,terra_plate");
        } finally {
            for (var block : blocks) {
                CraftEngineBlocks.remove(block);
            }
        }
    }

    private void checkMarimorphosis(World world) {
        var keys = CraftEngineBlocks.loadedBlocks().keySet().stream()
                .filter(key -> key.namespace().equals("botania"))
                .map(Key::value).toList();
        require(keys.stream().noneMatch(id -> id.startsWith("metamorphic_")
                || id.startsWith("chiseled_metamorphic_")), "Removed stone variants remain registered");
        require(keys.stream().filter(id -> id.startsWith("apothecary_")).sorted().toList()
                .equals(List.of("apothecary_default", "apothecary_default_water")), "Apothecary variants remain registered");
        var flower = world.getBlockAt(PORTAL_X + 20, world.getMaxHeight() - 16, PORTAL_Z);
        var target = flower.getRelative(1, 0, 0);
        var outputs = java.util.EnumSet.of(Material.GRANITE, Material.DIORITE, Material.ANDESITE);
        try {
            for (var input : List.of(Material.STONE, Material.DEEPSLATE)) {
                target.setType(input);
                require(FunctionalFlowers.run(world, flower, "marble", FlowerType.byId("marimorphosis")) == 1
                        && outputs.contains(target.getType()), "Marimorphosis failed to convert " + input);
            }
            require(FunctionalFlowers.run(world, flower, "marble", FlowerType.byId("marimorphosis")) == 0,
                    "Marimorphosis repeated a conversion without new input");
        } finally {
            target.setType(Material.AIR);
        }
        getLogger().info("CE_ACCEPT MARIMORPHOSIS vanilla_stone=true retired_blocks_absent=true");
    }

    private static void checkPortalCoreCollision(Block block, boolean open) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        require(state != null && !state.isEmpty() && AlfheimPortalBehavior.KEY.equals(state.owner().value().id()),
                "Portal core is missing at " + block.getLocation());
        var property = state.getProperty("open");
        require(property != null && Boolean.valueOf(open).equals(state.get(property)),
                "Portal core did not switch to open=" + open + " at " + block.getLocation());
        checkCollision(block, true, "portal core open=" + open);
    }

    private static void checkCollision(Block block, boolean expected, String fixture) {
        var boxes = block.getCollisionShape().getBoundingBoxes();
        boolean hasCollision = !boxes.isEmpty();
        require(hasCollision == expected,
                "Unexpected collision for " + fixture + " at " + block.getLocation() + " (" + block.getType()
                        + "), expected " + (expected ? "a solid shape" : "no shape") + ", was " + boxes);
    }

    private void checkNaturalFlowers(World world) {
        int generated = 0;
        for (int probe = 0; probe < MAX_FLOWER_CHUNKS * 2 && generated < MAX_FLOWER_CHUNKS; probe++) {
            int chunkX = 1024 + probe * 8;
            int chunkZ = 1024;
            if (world.isChunkGenerated(chunkX, chunkZ)) {
                continue;
            }
            var chunk = world.getChunkAt(chunkX, chunkZ);
            require(chunk.isGenerated(), "World did not generate chunk " + chunkX + "," + chunkZ);
            generated++;
            int flowers = countNaturalFlowers(world, chunkX, chunkZ);
            if (flowers > 0) {
                getLogger().info("CE_ACCEPT NATURAL_FLOWERS count=" + flowers
                        + " new_chunk=" + chunkX + "," + chunkZ + " checked_chunks=" + generated);
                return;
            }
        }
        throw new IllegalStateException("No naturally generated mystical flowers in "
                + generated + " fresh chunks");
    }

    private static int countNaturalFlowers(World world, int chunkX, int chunkZ) {
        int flowers = 0;
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int x = chunkX * 16 + localX;
                int z = chunkZ * 16 + localZ;
                int surface = Math.min(world.getMaxHeight() - 1,
                        world.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE));
                for (int y = world.getMinHeight() + 1; y <= surface; y++) {
                    if (world.getBlockAt(x, y - 1, z).getType() != Material.GRASS_BLOCK) {
                        continue;
                    }
                    var state = CraftEngineBlocks.getCustomBlockState(world.getBlockAt(x, y, z));
                    if (state != null && !state.isEmpty()) {
                        var id = state.owner().value().id();
                        if ("botania".equals(id.namespace()) && id.value().endsWith("_mystical_flower")) {
                            flowers++;
                        }
                    }
                }
            }
        }
        return flowers;
    }

    private void finish(String failure) {
        BreweryChecks.releasePlayers();
        running = false;
        if (failure == null) {
            getLogger().info("CE_ACCEPT PASS");
        } else {
            getLogger().severe("CE_ACCEPT FAIL " + failure);
        }
    }

    private static boolean isFrameBlock(int side, int height) {
        if (Math.abs(side) == 2) {
            return height >= 1 && height <= 3;
        }
        return height == 4 || (height == 0 && side != 0);
    }

    private static BlockPos portalCell(BlockPos core, boolean alongX, int side, int height) {
        return new BlockPos(core.x() + (alongX ? side : 0), core.y() + height,
                core.z() + (alongX ? 0 : side));
    }

    private static Block blockAt(World world, BlockPos pos) {
        return world.getBlockAt(pos.x(), pos.y(), pos.z());
    }

    private static void place(World world, BlockPos pos, String id, List<Block> blocks) {
        world.getChunkAt(pos.x() >> 4, pos.z() >> 4);
        var block = blockAt(world, pos);
        require(block.getType().isAir(), "Occupied fixture block at " + block.getLocation());
        require(CraftEngineBlocks.place(block.getLocation(), Key.of("botania", id), false),
                "Could not place " + id + " at " + block.getLocation());
        blocks.add(block);
    }

    private static Item drop(World world, BlockPos pos, int amount, List<Item> drops) {
        var stack = BotaniaItems.create("botania:livingwood", amount);
        require(stack != null, "The livingwood item is unavailable");
        var item = world.dropItem(center(world, pos), stack);
        drops.add(item);
        return item;
    }

    private static List<Item> findTradeOutput(World world, BlockPos core) {
        return world.getNearbyEntitiesByType(Item.class, center(world, core), 3, 4, 3).stream()
                .filter(item -> "botania:dreamwood".equals(BotaniaItems.idOf(item.getItemStack())))
                .toList();
    }

    private static Location center(World world, BlockPos pos) {
        return new Location(world, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
    }

    private static void require(boolean condition, String failure) {
        if (!condition) {
            throw new IllegalStateException(failure);
        }
    }
}
