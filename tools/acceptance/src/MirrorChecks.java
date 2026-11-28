package acceptance;

import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Consumer;
import java.util.logging.Level;

final class MirrorChecks {
    private static final String MIRROR = "botania:mana_mirror";
    private static final int X = -1780;
    private static final int Z = 1960;
    private static final int CHUNK_X = X >> 4;
    private static final int CHUNK_Z = Z >> 4;

    static void run(JavaPlugin plugin, World world, Consumer<String> done) {
        var check = new MirrorChecks(plugin, world, done);
        check.guard(check::start);
    }

    private final JavaPlugin plugin;
    private final World world;
    private final Consumer<String> done;
    private final BlockPos pos;
    private Player remote;
    private boolean placed;
    private boolean finished;

    private MirrorChecks(JavaPlugin plugin, World world, Consumer<String> done) {
        this.plugin = plugin;
        this.world = world;
        this.done = done;
        this.pos = new BlockPos(X, world.getMaxHeight() - 16, Z);
    }

    private void start() throws ReflectiveOperationException {
        var destination = Bukkit.getWorlds().stream()
                .filter(candidate -> candidate.getEnvironment() == World.Environment.NETHER)
                .findFirst().orElseThrow(() -> new IllegalStateException("Mirror check requires a Nether world"));
        world.addPluginChunkTicket(CHUNK_X, CHUNK_Z, plugin);
        var spot = new Location(world, X, pos.y(), Z);
        require(spot.getBlock().isEmpty() && CraftEngineBlocks.place(spot, Key.of("botania:mana_pool"), false),
                "Could not place the mirror pool");
        placed = true;
        var pool = controller();
        require(pool != null && pool.insert(120) == 120, "Could not seed the mirror pool");
        var local = TabletChecks.createPlayer(world);
        remote = TabletChecks.createPlayer(destination);
        var mirror = BotaniaItems.create(MIRROR);
        require(mirror != null && mirror.getMaxStackSize() == 1 && PortableMana.capacity(mirror) == 0,
                "Mana mirror must be a single remote link");
        equipPick(local);
        equipPick(remote);
        local.getInventory().setItemInOffHand(mirror);
        require(TabletChecks.damage(local, 2) == 2 && pool.mana() == 120,
                "Unbound mirror accessed a pool");

        local.getInventory().setItemInOffHand(null);
        local.getInventory().setItemInMainHand(mirror.clone());
        local.setSneaking(true);
        TabletChecks.clickAsPlayer(local, pos);
        var bound = local.getInventory().getItemInMainHand();
        require(MIRROR.equals(BotaniaItems.idOf(bound)) && !mirror.equals(bound),
                "Native sneak click did not bind the main-hand mirror");
        var restored = ItemStack.deserializeBytes(bound.serializeAsBytes());
        equipPick(local);
        local.getInventory().setItemInOffHand(bound);
        require(TabletChecks.damage(local, 2) == 0 && pool.mana() == 110,
                "Bound mirror failed to supply 10 mana in its own dimension");

        remote.getInventory().setItemInOffHand(restored);
        require(TabletChecks.damage(remote, 3) == 0 && pool.mana() == 95,
                "Serialized mirror failed to supply 15 mana across dimensions");

        checkUngenerated(restored);
        remote.getInventory().setItem(4, restored.clone());
        pool.extract(78);
        require(pool.mana() == 17, "Could not set the target pool to 17 mana");
        unload();
        later(10, () -> checkUnloaded(40));
    }

    private void checkUngenerated(ItemStack bound) {
        int missingX = X + 1_000_000;
        int missingChunk = missingX >> 4;
        require(!world.isChunkGenerated(missingChunk, CHUNK_Z) && !world.isChunkLoaded(missingChunk, CHUNK_Z),
                "Mirror missing-target fixture already contains terrain");
        var stale = bound.clone();
        stale.editPersistentDataContainer(data -> data.set(new NamespacedKey("cebotania", "mirror_pos"),
                PersistentDataType.INTEGER_ARRAY, new int[]{missingX, pos.y(), Z}));
        remote.getInventory().setItemInOffHand(stale);
        require(TabletChecks.damage(remote, 1) == 1, "Missing mirror target supplied mana");
        require(!world.isChunkGenerated(missingChunk, CHUNK_Z) && !world.isChunkLoaded(missingChunk, CHUNK_Z),
                "Using a stale mirror generated or loaded a new target chunk");
        remote.getInventory().setItemInOffHand(bound);
    }

    private void unload() {
        world.removePluginChunkTicket(CHUNK_X, CHUNK_Z, plugin);
        require(world.unloadChunkRequest(CHUNK_X, CHUNK_Z),
                "Bukkit refused the mirror pool chunk unload request");
    }

    private void checkUnloaded(int remaining) {
        if (world.isChunkLoaded(CHUNK_X, CHUNK_Z)) {
            require(remaining > 0, "Mirror pool chunk did not unload");
            later(10, () -> checkUnloaded(remaining - 1));
            return;
        }
        require(TabletChecks.damage(remote, 5) == 2,
                "Two mirrors for one unloaded pool did not absorb exactly three durability points using 15 mana");
        require(world.getPluginChunkTickets(CHUNK_X, CHUNK_Z).isEmpty(),
                "Mirror left a plugin ticket on its pool chunk");
        var pool = controller();
        require(pool != null && pool.mana() == 2,
                "On-demand access to the unloaded pool did not debit exactly 15 mana");
        unload();
        later(10, () -> waitForReload(40));
    }

    private void waitForReload(int remaining) {
        if (world.isChunkLoaded(CHUNK_X, CHUNK_Z)) {
            require(remaining > 0, "Mirror pool chunk remained loaded after the mirror was used");
            later(10, () -> waitForReload(remaining - 1));
            return;
        }
        world.addPluginChunkTicket(CHUNK_X, CHUNK_Z, plugin);
        later(2, () -> checkReloaded(40));
    }

    private void checkReloaded(int remaining) {
        var pool = controller();
        if (pool == null) {
            require(remaining > 0, "Mirror pool controller did not reload");
            later(2, () -> checkReloaded(remaining - 1));
            return;
        }
        require(pool.mana() == 2, "Mirror pool did not persist its 2 mana balance after reload");
        require(TabletChecks.damage(remote, 1) == 1 && pool.mana() == 2,
                "A mirror used fractional durability with an insufficient pool balance");
        require(pool.insert(8) == 8 && TabletChecks.damage(remote, 2) == 0 && pool.mana() == 0,
                "Bound mirror failed to resume after its pool was reloaded and refilled");
        require(pool.insert(50) == 50, "Could not prepare the removed pool check");
        require(CraftEngineBlocks.remove(world.getBlockAt(X, pos.y(), Z), false),
                "Could not remove the bound mirror pool");
        placed = false;
        require(TabletChecks.damage(remote, 1) == 1,
                "Removing the bound pool left the mirror able to access its old balance");
        plugin.getLogger().info("CE_ACCEPT MANA_MIRROR binding=sneak_click serialization=true"
                + " same_dimension=true cross_dimension=true unloaded_source=true no_new_terrain=true"
                + " duplicate_balance=true persisted=2 resumed=true removed_target=true");
        finish(null);
    }

    private ManaPoolController controller() {
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos);
        return entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
    }

    private static void equipPick(Player player) {
        var pick = BotaniaItems.create("botania:manasteel_pick");
        require(pick != null, "The manasteel pickaxe is unavailable");
        player.getInventory().setItemInMainHand(pick);
    }

    private void later(long ticks, Runnable step) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(step::run), ticks);
    }

    private void guard(CheckedStep step) {
        try {
            step.run();
        } catch (Exception | LinkageError failure) {
            plugin.getLogger().log(Level.WARNING, "Mirror check failed", failure);
            finish(failure.toString());
        }
    }

    private void finish(String failure) {
        if (finished) {
            return;
        }
        finished = true;
        if (placed && world.isChunkLoaded(CHUNK_X, CHUNK_Z)) {
            CraftEngineBlocks.remove(world.getBlockAt(X, pos.y(), Z), false);
        }
        world.removePluginChunkTicket(CHUNK_X, CHUNK_Z, plugin);
        done.accept(failure);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    @FunctionalInterface
    private interface CheckedStep {
        void run() throws ReflectiveOperationException;
    }
}
