package acceptance;

import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.util.Vector;

final class PoolModifierChecks {

    private static final Key DILUTED_POOL = Key.of("botania", "diluted_pool");
    private static final Key MANA_VOID = Key.of("botania", "mana_void");
    private static final Key BELLOWS = Key.of("botania", "bellows");

    private PoolModifierChecks() {
    }

    static void run(World world) {
        var spot = new Location(world, 658, world.getMaxHeight() - 16, 658);
        world.getChunkAt(spot);
        require(CraftEngineBlocks.place(spot, DILUTED_POOL, false), "Could not place modifier test pool");
        Item drop = null;
        try {
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var pos = new BlockPos(spot.getBlockX(), spot.getBlockY(), spot.getBlockZ());
            var entity = storage.getBlockEntityAtIfLoaded(pos);
            ManaPoolController pool = entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
            require(pool != null, "Modifier test pool has no controller");
            var tablet = BotaniaItems.create("botania:mana_tablet");
            require(tablet != null && PortableMana.setStored(tablet, 5_000), "Could not seed modifier test tablet");
            drop = world.dropItem(spot.clone().add(0.5, 0.2, 0.5), tablet);
            drop.setVelocity(new Vector());
            checkManaVoid(pool, drop, spot.clone().add(0, -1, 0));
            checkBellows(pool, drop, spot);
        } finally {
            if (drop != null) {
                drop.remove();
            }
            CraftEngineBlocks.remove(spot.getBlock(), false);
        }
    }

    private static void checkManaVoid(ManaPoolController pool, Item drop, Location below) {
        long capacity = pool.capacity();
        require(CraftEngineBlocks.place(below, MANA_VOID, false), "Could not place Mana Void");
        try {
            pool.setMana(capacity - 75);
            require(pool.room() == 75, "Mana Void hid the pool's remaining storage");
            pool.serverTick();
            expect(pool, drop, capacity, 4_925, "Mana Void discarded mana before the pool was full");
            require(pool.room() == capacity, "Full pool did not advertise Mana Void acceptance");
            pool.serverTick();
            expect(pool, drop, capacity, 3_925, "Full pool did not void one tick of item mana");
            pool.setMana(capacity - 20);
            require(pool.insert(250) == 250 && pool.mana() == capacity, "Burst overflow exceeded pool storage");
        } finally {
            CraftEngineBlocks.remove(below.getBlock(), false);
        }
        pool.serverTick();
        expect(pool, drop, capacity, 3_925, "Full pool kept voiding mana after Mana Void removal");
        require(pool.room() == 0 && pool.insert(1) == 0, "Full pool kept accepting mana after Mana Void removal");
    }

    private static void checkBellows(ManaPoolController pool, Item drop, Location spot) {
        var north = spot.clone().add(0, 0, -1);
        var east = spot.clone().add(1, 0, 0);
        var south = spot.clone().add(0, 0, 1);
        try {
            placeBellows(north, Direction.SOUTH);
            placeBellows(east, Direction.WEST);
            // This bellows faces away from the pool.
            placeBellows(south, Direction.SOUTH);
            pool.setMana(3_000);
            pool.serverTick();
            expect(pool, drop, 4_000, 2_925, "Bellows accelerated transfer toward the pool");
            pool.toggleTransferMode();
            pool.serverTick();
            expect(pool, drop, 1_000, 5_925, "Two linked bellows did not add 2,000 to the charge rate");
            CraftEngineBlocks.remove(east.getBlock(), false);
            pool.setMana(4_000);
            pool.serverTick();
            expect(pool, drop, 2_000, 7_925, "Removing a linked bellows did not lower charge rate");
        } finally {
            CraftEngineBlocks.remove(north.getBlock(), false);
            CraftEngineBlocks.remove(east.getBlock(), false);
            CraftEngineBlocks.remove(south.getBlock(), false);
        }
    }

    private static void placeBellows(Location spot, Direction direction) {
        var block = CraftEngineBlocks.byId(BELLOWS);
        require(block != null, "Could not find Bellows block definition");
        var state = block.defaultState();
        var facing = state.getProperty("facing");
        require(facing != null && CraftEngineBlocks.place(spot, ImmutableBlockState.with(state, facing, direction), false),
                "Could not place bellows facing " + direction);
        var placed = CraftEngineBlocks.getCustomBlockState(spot.getBlock());
        require(placed != null && placed.get(facing) == direction, "Bellows did not keep its facing");
    }

    private static void expect(ManaPoolController pool, Item item, long poolMana, long itemMana, String message) {
        long actualItemMana = PortableMana.stored(item.getItemStack());
        require(pool.mana() == poolMana && actualItemMana == itemMana,
                message + " (pool " + pool.mana() + ", tablet " + actualItemMana + ")");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
