package acceptance;

import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.entity.Item;
import org.bukkit.util.Vector;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;

final class PoolChecks {

    private static final long NORMAL_CAPACITY = 1_000_000;
    private static final long DILUTED_CAPACITY = 10_000;
    private static final long TRANSFER_RATE = 1_000;

    private PoolChecks() {
    }

    static void run(World world) {
        Location spot = new Location(world, 640, world.getMaxHeight() - 16, 640);
        checkPool(spot, "mana_pool", 8, 2, NORMAL_CAPACITY);
        checkPool(spot, "fabulous_pool", 8, 2, NORMAL_CAPACITY);
        checkPool(spot, "diluted_pool", 6, 1, DILUTED_CAPACITY);
        checkPool(spot, "creative_pool", 10, 2, NORMAL_CAPACITY);
        PoolModifierChecks.run(world);
    }

    private static void checkPool(Location spot, String name, int height, int thickness, long capacity) {
        Key id = Key.of("botania", name);
        spot.getWorld().getChunkAt(spot);
        var block = spot.getBlock();
        if (!block.isEmpty() || !CraftEngineBlocks.place(spot, id, false)) {
            throw new IllegalStateException("Could not place " + id);
        }
        try {
            require(block.getBoundingBox().getHeight() == height / 16.0, id + " outline height mismatch");
            // The configured cobweb support shape must not inherit the basin's solid bottom.
            require(!block.getBlockData().isFaceSturdy(BlockFace.DOWN, BlockSupport.FULL),
                    id + " unexpectedly supports blocks underneath");
            var boxes = block.getCollisionShape().getBoundingBoxes();
            for (BoundingBox box : boxes) {
                if (!gridAligned(box.getMinX()) || !gridAligned(box.getMinY()) || !gridAligned(box.getMinZ())
                        || !gridAligned(box.getMaxX()) || !gridAligned(box.getMaxY()) || !gridAligned(box.getMaxZ())) {
                    throw new IllegalStateException(id + " has a collision box off the block's pixel grid: " + box);
                }
            }
            // VoxelShape can combine adjacent boxes, so compare occupied cells instead of box order.
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        boolean expected = y < height && (y < thickness
                                || x < thickness || x >= 16 - thickness
                                || z < thickness || z >= 16 - thickness);
                        double cx = (x + 0.5) / 16.0;
                        double cy = (y + 0.5) / 16.0;
                        double cz = (z + 0.5) / 16.0;
                        boolean actual = boxes.stream().anyMatch(box -> box.contains(cx, cy, cz));
                        if (actual != expected) {
                            throw new IllegalStateException(id + " collision mismatch at " + x + "," + y + "," + z);
                        }
                    }
                }
            }
            var world = BukkitAdaptor.adapt(spot.getWorld()).storageWorld();
            var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
            var entity = world == null ? null : world.getBlockEntityAtIfLoaded(pos);
            var pool = entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
            require(pool != null, "Missing pool controller for " + id);
            require(pool.capacity() == capacity, "Unexpected capacity for " + id + ": " + pool.capacity());
            require(!pool.isOutputting(), id + " should default to accepting dropped mana");
            if (name.equals("creative_pool")) {
                checkCreativePool(spot, pool);
            } else {
                checkFinitePool(spot, pool, capacity, id);
            }
            var state = CraftEngineBlocks.getCustomBlockState(block);
            require(state != null && !state.isEmpty() && id.equals(state.owner().value().id()),
                    "Mana changes replaced the pool variant " + id);
        } finally {
            CraftEngineBlocks.remove(block, false);
        }
    }

    private static void checkFinitePool(Location spot, ManaPoolController pool, long capacity, Key id) {
        require(pool.mana() == 0 && pool.room() == capacity, id + " should start empty");
        var drop = dropPortable(spot, "botania:mana_tablet", 2_500);
        try {
            pool.serverTick();
            require(pool.mana() == TRANSFER_RATE && stored(drop) == 1_500,
                    id + " could not accept mana from a dropped tablet");
            pool.setMana(capacity - 19);
            pool.serverTick();
            require(pool.mana() == capacity && pool.room() == 0 && stored(drop) == 1_481,
                    id + " exceeded its remaining capacity while accepting mana");
            pool.toggleTransferMode();
            pool.serverTick();
            require(pool.mana() == capacity - TRANSFER_RATE && stored(drop) == 2_481,
                    id + " could not send mana to a dropped tablet");
        } finally {
            drop.remove();
        }
        if (capacity == DILUTED_CAPACITY) {
            checkDilutedPersistence(pool);
        }
    }

    private static void checkDilutedPersistence(ManaPoolController pool) {
        pool.loadCustomData(legacyMana(12_345));
        require(pool.mana() == DILUTED_CAPACITY && pool.room() == 0 && !pool.isOutputting(),
                "Diluted pool should clamp a legacy over-cap balance and default its transfer mode");
        pool.loadCustomData(legacyMana(-10));
        require(pool.mana() == 0 && pool.room() == DILUTED_CAPACITY,
                "Diluted pool loaded negative legacy mana");
        pool.loadCustomData(legacyMana(2_345));
        require(pool.mana() == 2_345, "Diluted pool lost a valid legacy mana balance");
        pool.toggleTransferMode();
        var data = new CompoundTag();
        pool.saveCustomData(data);
        pool.setMana(Long.MAX_VALUE);
        require(pool.mana() == DILUTED_CAPACITY, "Diluted pool setter did not clamp to capacity");
        pool.toggleTransferMode();
        pool.loadCustomData(data);
        require(pool.mana() == 2_345 && pool.isOutputting(),
                "Diluted pool lost its balance or mode during serialization");
    }

    private static void checkCreativePool(Location spot, ManaPoolController pool) {
        require(pool.mana() == NORMAL_CAPACITY && pool.room() == 0, "Creative pool should start full");
        pool.loadCustomData(legacyMana(0));
        require(pool.mana() == NORMAL_CAPACITY && pool.room() == 0,
                "A legacy zero balance drained the creative pool");
        require(pool.extract(Long.MAX_VALUE) == NORMAL_CAPACITY && pool.extract(750) == 750
                        && pool.mana() == NORMAL_CAPACITY && pool.insert(100) == 0,
                "Creative extraction stopped supplying mana or exceeded the capacity per request");

        var drops = new ArrayList<Item>();
        try {
            drops.add(dropPortable(spot, "botania:mana_tablet", 500_000 - 2_050));
            drops.add(dropPortable(spot, "botania:mana_ring", 500_000 - 2_050));
            drops.add(dropPortable(spot, "botania:mana_ring_greater", 2_000_000 - 2_050));
            List<Long> capacities = List.of(500_000L, 500_000L, 2_000_000L);
            pool.serverTick();
            expectCreativeCharge(drops, capacities, 2_050);
            pool.toggleTransferMode();
            for (long remaining : new long[]{1_050, 50, 0, 0}) {
                pool.serverTick();
                require(pool.mana() == NORMAL_CAPACITY && pool.room() == 0,
                        "Charging dropped items drained the creative pool");
                expectCreativeCharge(drops, capacities, remaining);
            }
        } finally {
            drops.forEach(Item::remove);
        }
    }

    private static void expectCreativeCharge(List<Item> drops, List<Long> capacities, long remaining) {
        for (int i = 0; i < drops.size(); i++) {
            Item item = drops.get(i);
            long expected = capacities.get(i) - remaining;
            require(item.isValid() && item.getItemStack().getAmount() == 1 && stored(item) == expected,
                    BotaniaItems.idOf(item.getItemStack()) + " has " + stored(item)
                            + " mana after creative pool tick, expected " + expected);
        }
    }

    private static CompoundTag legacyMana(long mana) {
        var root = new CompoundTag();
        var balance = new CompoundTag();
        balance.putLong("mana", mana);
        root.put("cebotania:mana_pool", balance);
        return root;
    }

    private static Item dropPortable(Location spot, String id, long mana) {
        var stack = BotaniaItems.create(id);
        require(stack != null && PortableMana.setStored(stack, mana), "Could not seed " + id);
        var entity = spot.getWorld().dropItem(spot.clone().add(0.5, 0.2, 0.5), stack);
        entity.setVelocity(new Vector());
        return entity;
    }

    private static long stored(Item item) {
        return PortableMana.stored(item.getItemStack());
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private static boolean gridAligned(double coordinate) {
        return coordinate >= 0 && coordinate <= 1 && Math.rint(coordinate * 16) == coordinate * 16;
    }
}
