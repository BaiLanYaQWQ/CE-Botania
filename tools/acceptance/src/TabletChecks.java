package acceptance;

import net.bailanya.cebotania.bauble.AuraRings;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.ManaTablet;
import net.bailanya.cebotania.platform.PortableMana;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class TabletChecks {
    private static final String TABLET = "botania:mana_tablet";
    private static final long TABLET_CAPACITY = 500_000;
    private static final long TRANSFER_RATE = 1_000;
    private static final String MANA_RING = "botania:mana_ring";
    private static final String GREATER_MANA_RING = "botania:mana_ring_greater";

    private TabletChecks() {
    }

    static void run(World world) throws ReflectiveOperationException {
        checkStorage();
        var spot = new Location(world, 656, world.getMaxHeight() - 16, 656);
        var block = spot.getBlock();
        world.getChunkAt(spot);
        require(block.isEmpty() && CraftEngineBlocks.place(spot, Key.of("botania:mana_pool"), false),
                "Could not place tablet transfer pool");
        var items = new ArrayList<Item>();
        try {
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
            var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos);
            var pool = entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
            require(pool != null, "Tablet transfer pool is missing its controller");
            checkWand(pool, spot, pos);
            checkDispenser(pool, spot);
            checkTransfers(pool, spot, items);
            checkModePersistence(pool);
            items.forEach(Item::remove);
            items.clear();
            checkRingTransfers(pool, spot, items, MANA_RING, 500_000);
            checkRingTransfers(pool, spot, items, GREATER_MANA_RING, 2_000_000);
        } finally {
            items.forEach(Item::remove);
            CraftEngineBlocks.remove(block, false);
        }
    }

    private static void checkStorage() {
        var tablet = tablet();
        expectTint(tablet, 0xffffff);
        var half = tablet(TABLET_CAPACITY / 2);
        expectTint(ItemStack.deserializeBytes(half.serializeAsBytes()), 0x7fe9ff);
        var legacy = half.clone();
        legacy.resetData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA);
        require(ManaTablet.refreshTint(legacy) && !ManaTablet.refreshTint(legacy)
                        && ManaTablet.stored(legacy) == TABLET_CAPACITY / 2, "Legacy tablet tint migration");
        expectTint(legacy, 0x7fe9ff);
        require(ManaTablet.CAPACITY == TABLET_CAPACITY, "Unexpected tablet capacity");
        require(tablet.getMaxStackSize() == 1, "Mana tablets must be non-stackable");
        require(ManaTablet.stored(tablet) == 0, "A fresh tablet must have zero mana");
        require(ManaTablet.setStored(tablet, Long.MAX_VALUE), "Could not charge tablet");
        expectTint(tablet, 0x00d4ff);
        require(ManaTablet.stored(tablet) == TABLET_CAPACITY, "Tablet charge did not clamp to capacity");
        require(ManaTablet.setStored(tablet, 1_234) && ManaTablet.setStored(tablet, TABLET_CAPACITY),
                "Could not update tablet mana lore");
        var lore = tablet.getItemMeta().lore();
        var plainText = PlainTextComponentSerializer.plainText();
        require(lore != null && lore.stream().map(plainText::serialize)
                        .filter(line -> line.endsWith(" / 500000")).toList().equals(List.of("500000 / 500000")),
                "Tablet has stale, missing or duplicated mana lore");
        var restored = ItemStack.deserializeBytes(tablet.serializeAsBytes());
        require(TABLET.equals(BotaniaItems.idOf(restored)) && ManaTablet.stored(restored) == TABLET_CAPACITY,
                "Tablet identity or charge was lost during item serialization");
        require(ManaTablet.setStored(restored, Long.MIN_VALUE), "Could not discharge tablet");
        expectTint(restored, 0xffffff);
        require(ManaTablet.stored(restored) == 0 && ManaTablet.stored(tablet) == TABLET_CAPACITY,
                "Discharge did not clamp to zero or changed another tablet");
        var stone = new ItemStack(Material.STONE);
        require(!ManaTablet.isTablet(stone) && !ManaTablet.setStored(stone, 100)
                        && ManaTablet.stored(stone) == 0,
                "Non-tablet item accepted mana");
    }

    private static void checkWand(ManaPoolController pool, Location spot, BlockPos pos)
            throws ReflectiveOperationException {
        // Leaves suppresses PlayerEvent dispatch for its bots, including block clicks and item damage.
        // A native player with a local connection exercises the production event path without a client.
        var player = createPlayer(spot.getWorld());
        var wand = BotaniaItems.create(BotaniaItems.WAND);
        require(wand != null, "The Wand of the Forest is unavailable");
        player.getInventory().setItemInMainHand(wand);
        clickAsPlayer(player, pos);
        require(!pool.isOutputting(), "Plain wand click changed the transfer direction");
        player.setSneaking(true);
        clickAsPlayer(player, pos);
        require(pool.isOutputting(), "Sneaking wand click did not switch the transfer direction");
        clickAsPlayer(player, pos);
        require(!pool.isOutputting(), "Second sneaking wand click did not restore the transfer direction");
        checkManaRepair(player);
        checkRingRepair(player);
        checkRingCrafting(player);
        checkAuraRings(player);
    }

    static Player createPlayer(World world) throws ReflectiveOperationException {
        return createPlayer(world, UUID.randomUUID());
    }

    static Player createPlayer(World world, UUID uuid) throws ReflectiveOperationException {
        var craftServer = Bukkit.getServer();
        var server = craftServer.getClass().getMethod("getServer").invoke(craftServer);
        var level = world.getClass().getMethod("getHandle").invoke(world);
        var serverClass = Class.forName("net.minecraft.server.MinecraftServer");
        var levelClass = Class.forName("net.minecraft.server.level.ServerLevel");
        var playerClass = Class.forName("net.minecraft.server.level.ServerPlayer");
        var profileClass = Class.forName("com.mojang.authlib.GameProfile");
        var infoClass = Class.forName("net.minecraft.server.level.ClientInformation");
        var profile = profileClass.getConstructor(UUID.class, String.class)
                .newInstance(uuid, "CeTabletCheck");
        var info = infoClass.getMethod("createDefault").invoke(null);
        var player = playerClass.getConstructor(serverClass, levelClass, profileClass, infoClass)
                .newInstance(server, level, profile, info);
        var connectionClass = Class.forName("net.minecraft.network.Connection");
        var flowClass = Class.forName("net.minecraft.network.protocol.PacketFlow");
        var connection = connectionClass.getConstructor(flowClass).newInstance(flowClass.getField("SERVERBOUND").get(null));
        var cookieClass = Class.forName("net.minecraft.server.network.CommonListenerCookie");
        var cookie = cookieClass.getMethod("createInitial", profileClass, boolean.class).invoke(null, profile, false);
        var listenerClass = Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl");
        var listener = listenerClass.getConstructor(serverClass, connectionClass, playerClass, cookieClass)
                .newInstance(server, connection, player, cookie);
        playerClass.getField("connection").set(player, listener);
        return (Player) playerClass.getMethod("getBukkitEntity").invoke(player);
    }

    static void clickAsPlayer(Player player, BlockPos pos) throws ReflectiveOperationException {
        var serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
        var playerGameMode = Class.forName("net.minecraft.server.level.ServerPlayerGameMode");
        var level = Class.forName("net.minecraft.world.level.Level");
        var stack = Class.forName("net.minecraft.world.item.ItemStack");
        var hand = Class.forName("net.minecraft.world.InteractionHand");
        var hit = Class.forName("net.minecraft.world.phys.BlockHitResult");
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        var gameMode = serverPlayer.getField("gameMode").get(handle);
        var nativeLevel = serverPlayer.getMethod("level").invoke(handle);
        var mainHand = hand.getField("MAIN_HAND").get(null);
        var held = serverPlayer.getMethod("getItemInHand", hand).invoke(handle, mainHand);
        playerGameMode.getMethod("useItemOn", serverPlayer, level, stack, hand, hit)
                .invoke(gameMode, handle, nativeLevel, held, mainHand, blockHit(pos, hit));
    }

    static Object blockHit(BlockPos pos, Class<?> hitClass) throws ReflectiveOperationException {
        var positionClass = Class.forName("net.minecraft.core.BlockPos");
        var directionClass = Class.forName("net.minecraft.core.Direction");
        var vectorClass = Class.forName("net.minecraft.world.phys.Vec3");
        var position = positionClass.getConstructor(int.class, int.class, int.class)
                .newInstance(pos.x(), pos.y(), pos.z());
        var hit = vectorClass.getConstructor(double.class, double.class, double.class)
                .newInstance(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
        return hitClass.getConstructor(vectorClass, directionClass, positionClass, boolean.class)
                .newInstance(hit, directionClass.getField("UP").get(null), position, false);
    }

    private static void checkDispenser(ManaPoolController pool, Location spot) {
        var block = spot.clone().add(1, 0, 0).getBlock();
        require(block.isEmpty(), "Dispenser fixture location is occupied");
        block.setType(Material.DISPENSER, false);
        try {
            var facing = (Directional) block.getBlockData();
            facing.setFacing(BlockFace.WEST);
            block.setBlockData(facing, false);
            var dispenser = (Dispenser) block.getState();
            var wand = BotaniaItems.create(BotaniaItems.WAND);
            require(wand != null, "The dispenser test wand is unavailable");
            dispenser.getInventory().setItem(4, wand);
            require(dispenser.dispense() && pool.isOutputting(),
                    "Dispenser did not switch the pool to charging tablets");
            require(wand.equals(dispenser.getInventory().getItem(4)),
                    "Dispenser did not keep the wand after switching pool direction");
            require(dispenser.dispense() && !pool.isOutputting(),
                    "Second dispenser use did not restore the transfer direction");
        } finally {
            if (block.getState() instanceof Dispenser dispenser) {
                dispenser.getInventory().clear();
            }
            block.setType(Material.AIR, false);
        }
    }

    private static void checkManaRepair(Player player) {
        var inventory = player.getInventory();
        var pickaxe = BotaniaItems.create("botania:manasteel_pick");
        require(pickaxe != null, "The manasteel pickaxe is unavailable");
        inventory.setItemInMainHand(pickaxe);
        inventory.setItemInOffHand(tablet(11));
        var prevented = new PlayerItemDamageEvent(player, inventory.getItemInMainHand(), 2, 2);
        Bukkit.getPluginManager().callEvent(prevented);
        require(prevented.getDamage() == 0 && ManaTablet.stored(inventory.getItemInOffHand()) == 1,
                "Off-hand tablet mana did not absorb manasteel durability damage");
        inventory.setItemInOffHand(tablet(7));
        var partial = new PlayerItemDamageEvent(player, inventory.getItemInMainHand(), 2, 2);
        Bukkit.getPluginManager().callEvent(partial);
        require(partial.getDamage() == 1 && ManaTablet.stored(inventory.getItemInOffHand()) == 2,
                "Off-hand tablet did not partially absorb manasteel durability damage");
    }

    private static void checkRingRepair(Player player) {
        var inventory = player.getInventory();
        inventory.setItemInOffHand(null);
        var equipment = new BaubleEquipment();
        var ring = chargedRing(MANA_RING, 11);
        var greater = chargedRing(GREATER_MANA_RING, 14);
        require(BaubleEquipment.isRing(ring) && BaubleEquipment.isRing(greater),
                "Mana rings are unavailable to the bauble slots");
        inventory.setItem(9, ring);
        require(Bukkit.dispatchCommand(player, "baubles")
                        && player.getOpenInventory().getTopInventory().getSize() == 9,
                "Could not open the bauble menu");
        var click = new InventoryClickEvent(player.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                9, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        Bukkit.getPluginManager().callEvent(click);
        require(click.isCancelled() && inventory.getItem(9) == null
                        && PortableMana.stored(equipment.get(player, 0)) == 11,
                "Bauble menu did not move the charged mana ring into the first slot");
        equipment.set(player, 1, greater);
        require(equipment.hasEquipped(player, MANA_RING) && equipment.hasEquipped(player, GREATER_MANA_RING),
                "Equipping a mana ring did not update the slot identity");
        inventory.setItemInOffHand(tablet(4));
        require(damage(player, 2) == 0 && ManaTablet.stored(inventory.getItemInOffHand()) == 0,
                "Durability repair did not use inventory tablet mana before equipped mana");
        require(PortableMana.stored(equipment.get(player, 0)) == 5
                        && PortableMana.stored(equipment.get(player, 1)) == 14,
                "Durability repair wrote the wrong bauble balance");

        var switchedOut = equipment.get(player, 0);
        equipment.set(player, 0, null);
        require(damage(player, 1) == 0 && PortableMana.stored(equipment.get(player, 1)) == 9,
                "Greater mana ring in the second bauble slot did not absorb durability damage");
        var reequipped = equipment.get(player, 1);
        equipment.set(player, 1, null);
        equipment.set(player, 0, reequipped);
        require(!equipment.hasEquipped(player, MANA_RING) && equipment.hasEquipped(player, GREATER_MANA_RING),
                "Changing the equipped mana ring left stale slot identity");
        require(damage(player, 3) == 2 && PortableMana.stored(equipment.get(player, 0)) == 4,
                "Greater mana ring did not partially absorb durability damage after the slot change");
        require(PortableMana.stored(switchedOut) == 5,
                "Changing rings lost the unequipped item's stored mana");
        equipment.set(player, 0, null);
        require(damage(player, 1) == 1, "An unequipped mana ring still supplied mana");
        inventory.setItemInOffHand(switchedOut);
        require(damage(player, 1) == 0 && PortableMana.stored(inventory.getItemInOffHand()) == 0,
                "A mana ring moved from a bauble slot into inventory did not supply mana");
    }

    private static void checkAuraRings(Player player) {
        var equipment = new BaubleEquipment();
        var aura = new AuraRings(equipment);
        var inventory = player.getInventory();
        inventory.clear();
        var standard = BotaniaItems.create("botania:aura_ring");
        var greater = BotaniaItems.create("botania:aura_ring_greater");
        require(standard != null && greater != null && BaubleEquipment.isRing(standard)
                        && BaubleEquipment.isRing(greater),
                "Aura rings are unavailable to the bauble slots");
        require(PortableMana.capacity(standard) == 0 && PortableMana.capacity(greater) == 0,
                "Aura rings should generate mana for separate storage items");

        inventory.setItem(0, tablet());
        inventory.setItem(1, standard);
        inventory.setItem(2, greater);
        tickAura(aura, player, 10);
        require(PortableMana.stored(inventory.getItem(0)) == 0, "An unequipped aura ring supplied mana");
        inventory.setItem(1, null);
        inventory.setItem(2, null);

        equipment.set(player, 0, standard);
        tickAura(aura, player, 49);
        require(PortableMana.stored(inventory.getItem(0)) == 0, "Aura ring charged one tick early");
        tickAura(aura, player, 50);
        tickAura(aura, player, 51);
        require(PortableMana.stored(inventory.getItem(0)) == 5,
                "Aura ring should give five mana every 50 player ticks");

        equipment.set(player, 0, null);
        equipment.set(player, 1, greater);
        tickAura(aura, player, 59);
        require(PortableMana.stored(inventory.getItem(0)) == 5, "Greater aura ring charged one tick early");
        tickAura(aura, player, 60);
        tickAura(aura, player, 61);
        require(PortableMana.stored(inventory.getItem(0)) == 10,
                "Greater aura ring should give five mana every 10 player ticks");

        equipment.set(player, 0, standard);
        inventory.setItem(0, tablet(TABLET_CAPACITY - 7));
        inventory.setItem(1, chargedRing(MANA_RING, 0));
        inventory.setItemInOffHand(chargedRing(GREATER_MANA_RING, 0));
        tickAura(aura, player, 100);
        require(PortableMana.stored(inventory.getItem(0)) == TABLET_CAPACITY - 2
                        && PortableMana.stored(inventory.getItem(1)) == 5
                        && PortableMana.stored(inventory.getItemInOffHand()) == 0,
                "Both aura ring slots should supply separate five-mana packets to inventory in slot order");

        equipment.set(player, 1, chargedRing(MANA_RING, 0));
        inventory.setItem(1, chargedRing(MANA_RING, TABLET_CAPACITY - 3));
        tickAura(aura, player, 150);
        require(PortableMana.stored(inventory.getItem(0)) == TABLET_CAPACITY - 2
                        && PortableMana.stored(inventory.getItem(1)) == TABLET_CAPACITY - 3
                        && PortableMana.stored(inventory.getItemInOffHand()) == 5
                        && PortableMana.stored(equipment.get(player, 1)) == 0,
                "Aura ring should skip small gaps and use the off-hand storage before equipped storage");

        inventory.setItemInOffHand(chargedRing(GREATER_MANA_RING, 2_000_000 - 4));
        tickAura(aura, player, 200);
        require(PortableMana.stored(inventory.getItemInOffHand()) == 2_000_000 - 4
                        && PortableMana.stored(equipment.get(player, 1)) == 5,
                "Aura ring did not supply an equipped mana ring when available");

        inventory.setItem(0, tablet(TABLET_CAPACITY));
        inventory.setItem(1, chargedRing(MANA_RING, TABLET_CAPACITY));
        inventory.setItemInOffHand(chargedRing(GREATER_MANA_RING, 2_000_000));
        equipment.set(player, 1, chargedRing(MANA_RING, TABLET_CAPACITY));
        tickAura(aura, player, 250);
        require(PortableMana.stored(inventory.getItem(0)) == TABLET_CAPACITY
                        && PortableMana.stored(inventory.getItem(1)) == TABLET_CAPACITY
                        && PortableMana.stored(inventory.getItemInOffHand()) == 2_000_000
                        && PortableMana.stored(equipment.get(player, 1)) == TABLET_CAPACITY,
                "Aura ring changed a full mana container");
    }

    private static void tickAura(AuraRings aura, Player player, int tick) {
        player.setTicksLived(tick);
        aura.tick(player);
    }

    private static void checkRingCrafting(Player player) {
        var tablet = tablet(123_456);
        var steel = BotaniaItems.create("botania:manasteel_ingot");
        var terra = BotaniaItems.create("botania:terrasteel_ingot");
        require(steel != null && terra != null, "Missing ring recipe ingredients");
        var band = Bukkit.craftItem(new ItemStack[]{
                tablet, steel.clone(), null,
                steel.clone(), null, steel.clone(),
                null, steel.clone(), null
        }, player.getWorld(), player);
        expectCraftedRing(band, MANA_RING, 123_456);
        require(ManaTablet.stored(tablet) == 123_456, "Recipe assembly changed the tablet input");

        var greater = Bukkit.craftItem(new ItemStack[]{
                terra, null, null,
                null, null, null,
                null, null, band
        }, player.getWorld(), player);
        expectCraftedRing(greater, GREATER_MANA_RING, 123_456);
        require(PortableMana.stored(band) == 123_456, "Recipe assembly changed the ring input");
    }

    private static void expectCraftedRing(ItemStack result, String id, long mana) {
        require(id.equals(BotaniaItems.idOf(result)) && result.getAmount() == 1 && PortableMana.stored(result) == mana,
                id + " craft did not preserve the source mana (" + BotaniaItems.idOf(result)
                        + ", " + PortableMana.stored(result) + ")");
    }

    static int damage(Player player, int amount) {
        var event = new PlayerItemDamageEvent(player, player.getInventory().getItemInMainHand(), amount, amount);
        Bukkit.getPluginManager().callEvent(event);
        return event.getDamage();
    }

    private static void checkRingTransfers(ManaPoolController pool, Location spot, List<Item> items,
                                           String id, long capacity) {
        var ring = chargedRing(id, Long.MAX_VALUE);
        require(PortableMana.capacity(ring) == capacity && PortableMana.stored(ring) == capacity,
                id + " did not clamp to its expected capacity " + capacity);
        require(ring.getMaxStackSize() == 1, id + " must be non-stackable");
        require(PortableMana.stored(ItemStack.deserializeBytes(ring.serializeAsBytes())) == capacity,
                id + " lost its mana during item serialization");

        // The tablet persistence check leaves the pool charging dropped items.
        require(pool.isOutputting(), "Pool should be charging dropped items before checking " + id);
        pool.setMana(2_500);
        var inside = drop(spot.clone().add(0.5, 0.125, 0.5), chargedRing(id, 0), items);
        pool.serverTick();
        expectRing(pool, inside, id, 1_500, 1_000);
        inside.setItemStack(chargedRing(id, capacity - 7));
        pool.serverTick();
        expectRing(pool, inside, id, 1_493, capacity);
        pool.serverTick();
        expectRing(pool, inside, id, 1_493, capacity);

        pool.toggleTransferMode();
        pool.setMana(0);
        pool.serverTick();
        expectRing(pool, inside, id, 1_000, capacity - 1_000);
        pool.setMana(pool.capacity() - 13);
        pool.serverTick();
        expectRing(pool, inside, id, pool.capacity(), capacity - 1_013);
        pool.serverTick();
        expectRing(pool, inside, id, pool.capacity(), capacity - 1_013);
        // Run a complete charge/discharge cycle using the same dropped item and pool tick path.
        pool.toggleTransferMode();
        inside.setItemStack(chargedRing(id, 0));
        for (int direction = 0; direction < 2; direction++) {
            long moved = 0;
            while (moved < capacity) {
                long batch = Math.min(pool.capacity(), capacity - moved);
                pool.setMana(direction == 0 ? batch : 0);
                for (long n = 0; n < batch; n += TRANSFER_RATE) {
                    pool.serverTick();
                    moved += TRANSFER_RATE;
                    if (moved == capacity / 2) expectRingBar(inside.getItemStack(), 7, 0xffff00);
                }
                expectRing(pool, inside, id, direction == 0 ? 0 : batch,
                        direction == 0 ? moved : capacity - moved);
            }
            expectRingBar(inside.getItemStack(), direction == 0 ? 13 : 0, direction == 0 ? 0x00ff00 : 0xff0000);
            pool.toggleTransferMode();
        }
        var legacy = ring.clone();
        legacy.resetData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA);
        require(PortableMana.refreshDisplay(legacy) && !PortableMana.refreshDisplay(legacy), "Ring migration " + id);
        expectRingBar(ItemStack.deserializeBytes(legacy.serializeAsBytes()), 13, 0x00ff00);
        inside.remove();
    }

    private static void expectRingBar(ItemStack ring, int width, int rgb) {
        var sent = (net.momirealms.craftengine.bukkit.item.BukkitItem) BukkitAdaptor.adapt(ring.clone())
                .toClientSide(null, net.momirealms.craftengine.core.item.network.ItemPacketSource.CONTAINER);
        var data = sent.getBukkitItem().getData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA);
        int pixels = data == null || data.floats().size() < 2 ? 0 : Math.round(data.floats().get(1));
        int tint = data == null || data.colors().isEmpty() ? 0xff0000 : data.colors().getFirst().asRGB();
        require(pixels == width && tint == rgb, "Unexpected client ring bar " + data + ", expected " + width + "/" + rgb);
    }

    private static ItemStack chargedRing(String id, long amount) {
        var stack = BotaniaItems.create(id);
        require(stack != null && PortableMana.setStored(stack, amount), "Could not seed mana on " + id);
        return stack;
    }

    private static void expectRing(ManaPoolController pool, Item item, String id, long poolMana, long ringMana) {
        var stack = item.getItemStack();
        require(item.isValid() && stack.getAmount() == 1 && id.equals(BotaniaItems.idOf(stack)),
                "Pool transfer changed the identity or count of " + id);
        long stored = PortableMana.stored(stack);
        require(pool.mana() == poolMana && stored == ringMana,
                "Unexpected transfer balance for " + id + " (pool " + pool.mana() + ", ring " + stored
                        + ", expected " + poolMana + " and " + ringMana + ")");
    }

    private static void checkTransfers(ManaPoolController pool, Location spot, List<Item> items) {
        require(!pool.isOutputting(), "Fresh pool should take mana from tablets by default");
        var inside = drop(spot.clone().add(0.5, 0.125, 0.5), tablet(2_500), items);
        var neighbor = drop(spot.clone().add(1.01, 0.125, 0.5), tablet(2_500), items);
        var high = drop(spot.clone().add(0.5, 1.001, 0.5), tablet(2_500), items);
        var stone = drop(spot.clone().add(0.5, 0.125, 0.5), new ItemStack(Material.STONE), items);
        checkDespawn(inside, stone);
        var malformed = tablet(2_500);
        malformed.setAmount(2);
        var stacked = drop(spot.clone().add(0.6, 0.125, 0.5), malformed, items);
        pool.serverTick();
        require(stacked.getItemStack().getAmount() == 2 && ManaTablet.stored(stacked.getItemStack()) == 2_500,
                "Pool changed the charge or count of a stacked tablet drop");
        expect(pool, inside, TRANSFER_RATE, 2_500 - TRANSFER_RATE, "default tablet-to-pool transfer");
        require(ManaTablet.stored(neighbor.getItemStack()) == 2_500
                        && ManaTablet.stored(high.getItemStack()) == 2_500,
                "Pool transferred mana from a tablet outside its bounds");
        require(stone.getItemStack().getType() == Material.STONE && !ManaTablet.isTablet(stone.getItemStack()),
                "Pool changed a non-tablet drop");

        pool.setMana(pool.capacity() - 17);
        pool.serverTick();
        expect(pool, inside, pool.capacity(), 2_500 - TRANSFER_RATE - 17, "bounded by remaining pool space");
        pool.serverTick();
        expect(pool, inside, pool.capacity(), 2_500 - TRANSFER_RATE - 17, "full pool");
        pool.setMana(0);
        inside.setItemStack(tablet(7));
        pool.serverTick();
        expect(pool, inside, 7, 0, "bounded by available tablet mana");
        pool.serverTick();
        expect(pool, inside, 7, 0, "empty tablet");

        pool.toggleTransferMode();
        require(pool.isOutputting(), "Pool did not switch to charging tablets");
        pool.setMana(2_500);
        pool.serverTick();
        expect(pool, inside, 2_500 - TRANSFER_RATE, TRANSFER_RATE, "pool-to-tablet transfer");
        inside.setItemStack(tablet(TABLET_CAPACITY - 13));
        pool.serverTick();
        expect(pool, inside, 2_500 - TRANSFER_RATE - 13, TABLET_CAPACITY, "bounded by remaining tablet space");
        pool.serverTick();
        expect(pool, inside, 2_500 - TRANSFER_RATE - 13, TABLET_CAPACITY, "full tablet");
        pool.setMana(9);
        inside.setItemStack(tablet());
        pool.serverTick();
        expect(pool, inside, 0, 9, "bounded by available pool mana");
        pool.serverTick();
        expect(pool, inside, 0, 9, "empty pool");
    }

    private static void checkDespawn(Item tablet, Item stone) {
        var tabletEvent = new ItemDespawnEvent(tablet, tablet.getLocation());
        var stoneEvent = new ItemDespawnEvent(stone, stone.getLocation());
        Bukkit.getPluginManager().callEvent(tabletEvent);
        Bukkit.getPluginManager().callEvent(stoneEvent);
        require(tabletEvent.isCancelled() && !stoneEvent.isCancelled(),
                "Item despawn protection did not apply specifically to mana tablets");
    }

    private static void checkModePersistence(ManaPoolController pool) {
        var saved = new CompoundTag();
        pool.saveCustomData(saved);
        pool.toggleTransferMode();
        require(!pool.isOutputting(), "Pool did not return to accepting mana");
        pool.loadCustomData(saved);
        require(pool.isOutputting(), "Pool lost its transfer direction in saved data");
    }

    private static ItemStack tablet() {
        var stack = BotaniaItems.create(TABLET);
        require(stack != null && ManaTablet.isTablet(stack), "Mana tablet item is unavailable");
        return stack;
    }

    private static ItemStack tablet(long charge) {
        var stack = tablet();
        require(ManaTablet.setStored(stack, charge), "Could not seed tablet mana");
        return stack;
    }

    private static Item drop(Location location, ItemStack stack, List<Item> items) {
        var item = location.getWorld().dropItem(location, stack);
        items.add(item);
        item.setVelocity(new Vector());
        return item;
    }

    private static void expect(ManaPoolController pool, Item item, long expectedPool, long expectedTablet,
                               String scenario) {
        var stack = item.getItemStack();
        require(item.isValid() && stack.getAmount() == 1 && TABLET.equals(BotaniaItems.idOf(stack)),
                "Transfer changed tablet identity or count in " + scenario);
        long stored = ManaTablet.stored(stack);
        if (expectedTablet == 0) expectTint(stack, 0xffffff);
        if (expectedTablet == 1_000) expectTint(stack, 0xfefeff);
        if (expectedTablet == TABLET_CAPACITY) expectTint(stack, 0x00d4ff);
        require(pool.mana() == expectedPool && stored == expectedTablet,
                "Unexpected mana in " + scenario + " (pool " + pool.mana() + ", tablet " + stored
                        + ", expected " + expectedPool + " and " + expectedTablet + ")");
    }

    private static void expectTint(ItemStack stack, int rgb) {
        var type = io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA;
        var original = stack.getData(type);
        for (var source : List.of(net.momirealms.craftengine.core.item.network.ItemPacketSource.CONTAINER,
                net.momirealms.craftengine.core.item.network.ItemPacketSource.ENTITY_DATA,
                net.momirealms.craftengine.core.item.network.ItemPacketSource.SET_EQUIPMENT)) {
            var sent = (net.momirealms.craftengine.bukkit.item.BukkitItem)
                    BukkitAdaptor.adapt(stack.clone()).toClientSide(null, source);
            var data = sent.getBukkitItem().getData(type);
            int actual = data == null || data.colors().isEmpty() ? 0xffffff : data.colors().getFirst().asRGB();
            require(actual == rgb,
                    source.name + " tablet tint " + data + ", expected " + Integer.toHexString(rgb) + " sent " + sent.toNBT());
        }
        require(java.util.Objects.equals(original, stack.getData(type)), "Tint changed the server-side tablet");
    }

    private static void require(boolean condition, String failure) {
        if (!condition) {
            throw new IllegalStateException(failure);
        }
    }
}
