package acceptance;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Exercises the registered CraftEngine item behavior with a Leaves server-side player. */
final class StepChecks {
    private static final String SLAB = "botania:livingrock_slab";

    static void run(World world) throws ReflectiveOperationException {
        int y = world.getMaxHeight() - 18;
        checkVariantCollisions(new Location(world, 608, y, 609));
        Class<?> creatorType = Class.forName("org.leavesmc.leaves.entity.bot.BotCreator");
        var creator = creatorType.getMethod("of", String.class, Location.class)
                .invoke(null, "CeStepCheck", new Location(world, 609.5, y, 610.5));
        Player player = (Player) creatorType.getMethod("spawn").invoke(creator);
        require(player != null, "Leaves could not create the placement player");
        try {
            player.setGameMode(GameMode.CREATIVE);
            var cePlayer = BukkitAdaptor.adapt(player);
            if (cePlayer == null) {
                // A Leaves bot may have a server player before it has a CE network user.
                var channelType = Class.forName("io.netty.channel.Channel", false,
                        BukkitServerPlayer.class.getClassLoader());
                cePlayer = BukkitServerPlayer.class.getConstructor(BukkitCraftEngine.class, channelType)
                        .newInstance(BukkitCraftEngine.instance(), null);
                cePlayer.setPlayer(player);
            }
            var checks = new StepChecks(world, y, player, cePlayer);
            try {
                checks.checkSlabs();
                checks.checkDevices();
            } finally {
                checks.clear();
            }
        } finally {
            Class.forName("org.leavesmc.leaves.entity.bot.Bot").getMethod("remove", boolean.class)
                    .invoke(player, false);
        }
    }

    private static void checkVariantCollisions(Location spot) {
        var vanillaShapes = new HashMap<String, Set<BoundingBox>>();
        int slabs = 0;
        for (var entry : CraftEngineBlocks.loadedBlocks().entrySet()) {
            var key = entry.getKey();
            if (!key.namespace().equals("botania")) {
                continue;
            }
            require(!key.value().endsWith("_stairs"), "Unexpected stairs " + key);
            if (!key.value().endsWith("_slab")) {
                continue;
            }
            slabs++;
            require(key.value().equals("livingrock_slab") || key.value().equals("livingwood_slab"),
                    "Unexpected slab " + key);
            var states = entry.getValue().variantProvider().states();
            require(states.size() == 6, key + " has " + states.size() + " states");
            for (var state : states) {
                String data = "minecraft:stone_slab[" + state.getPropertiesAsString() + "]";
                var expectedBoxes = vanillaShapes.computeIfAbsent(data, keyData ->
                        new HashSet<>(Bukkit.createBlockData(keyData).getCollisionShape(spot).getBoundingBoxes()));
                var actual = CraftEngineBlocks.getBukkitBlockData(state);
                require(actual != null, "unbound step state " + state);
                var actualBoxes = new HashSet<>(actual.getCollisionShape(spot).getBoundingBoxes());
                require(expectedBoxes.equals(actualBoxes), state + " collision mismatch for " + data);
            }
        }
        require(slabs == 2, "expected 2 slabs, got " + slabs);
    }

    private final World world;
    private final int y;
    private final Player player;
    private final BukkitServerPlayer cePlayer;
    private final Set<Block> fixtures = new LinkedHashSet<>();

    private StepChecks(World world, int y, Player player, BukkitServerPlayer cePlayer) {
        this.world = world;
        this.y = y;
        this.player = player;
        this.cePlayer = cePlayer;
    }

    private void checkDevices() {
        int row = 0;
        for (var id : java.util.List.of("botania:avatar", "botania:animated_torch", "botania:hourglass",
                "botania:drum_wild", "botania:drum_canopy", "botania:drum_gathering", "botania:forest_eye", "botania:spawner_claw")) {
            boolean horizontal = id.equals("botania:avatar") || id.equals("botania:animated_torch");
            int column = 0;
            for (var facing : java.util.List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
                for (boolean wet : new boolean[]{false, true}) {
                    var block = world.getBlockAt(609 + 2 * column++, y, 616 + row * 3);
                    place(id, block, Direction.UP, facing, wet);
                    if (!horizontal) {
                        expectProperties(block, id, "waterlogged", Boolean.toString(wet));
                    } else {
                        expectProperties(block, id, "waterlogged", Boolean.toString(wet),
                                "facing", facing.opposite().toString().toLowerCase(Locale.ROOT));
                    }
                    MachineBodyChecks.device(block, id, facing);
                }
                if (!horizontal) break;
            }
            row++;
        }
    }

    private void checkSlabs() {
        var lower = world.getBlockAt(612, y, 612);
        place(SLAB, lower, Direction.UP, Direction.NORTH);
        expect(lower, SLAB, "stone_slab[type=bottom]", "type", "bottom");
        use(SLAB, lower, Direction.UP, 0.5, Direction.NORTH);
        expect(lower, SLAB, "stone_slab[type=double]", "type", "double");
        expectSlabDrops(lower, 2);

        var upper = world.getBlockAt(614, y, 612);
        place(SLAB, upper, Direction.DOWN, Direction.NORTH);
        expect(upper, SLAB, "stone_slab[type=top]", "type", "top");
        use(SLAB, upper, Direction.DOWN, 0.5, Direction.NORTH);
        expect(upper, SLAB, "stone_slab[type=double]", "type", "double");

        var wet = world.getBlockAt(616, y, 612);
        place(SLAB, wet, Direction.UP, Direction.NORTH, true);
        expect(wet, SLAB, "stone_slab[type=bottom,waterlogged=true]",
                "type", "bottom", "waterlogged", "true");
        use(SLAB, wet, Direction.UP, 0.5, Direction.NORTH);
        expect(wet, SLAB, "stone_slab[type=double]", "type", "double", "waterlogged", "false");
    }

    private void place(String id, Block target, Direction face, Direction facing) {
        place(id, target, face, facing, false);
    }

    private void place(String id, Block target, Direction face, Direction facing, boolean wet) {
        boolean lower = face == Direction.UP;
        var support = world.getBlockAt(target.getX(), target.getY() + (lower ? -1 : 1), target.getZ());
        fixture(target);
        fixture(support);
        support.setType(Material.STONE);
        if (wet) {
            target.setType(Material.WATER, false);
        }
        use(id, support, face, lower ? 1.0 : 0.0, facing);
    }

    private void expectSlabDrops(Block block, int expectedCount) {
        require(CraftEngineBlocks.remove(block, null, false, true, false),
                "could not break slab for drop check");
        var center = block.getLocation().add(0.5, 0.5, 0.5);
        var drops = world.getNearbyEntitiesByType(Item.class, center, 1.0);
        int count = 0;
        for (var drop : drops) {
            var item = drop.getItemStack();
            if (SLAB.equals(BotaniaItems.idOf(item))) {
                count += item.getAmount();
                drop.remove();
            }
        }
        require(count == expectedCount, "double slab dropped " + count + " slab items");
    }

    private void use(String id, Block clicked, Direction face, double offsetY, Direction facing) {
        float yaw = switch (facing) {
            case EAST -> -90;
            case SOUTH -> 0;
            case WEST -> 90;
            case NORTH -> 180;
            default -> throw new IllegalArgumentException("not horizontal: " + facing);
        };
        player.setRotation(yaw, 0);
        var definition = CraftEngineItems.byId(id);
        require(definition != null, "missing item definition " + id);
        player.getInventory().setItemInMainHand(definition.buildBukkitItem());
        var hit = new BlockHitResult(new Vec3d(clicked.getX() + 0.5, clicked.getY() + offsetY,
                clicked.getZ() + 0.5), face, new BlockPos(clicked.getX(), clicked.getY(), clicked.getZ()), false);
        var context = new UseOnContext(BukkitAdaptor.adapt(world), cePlayer, InteractionHand.MAIN_HAND,
                BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
        var result = definition.behavior().useOnBlock(context);
        require(result.success(), id + " useOnBlock " + result + " at " + clicked.getLocation());
    }

    private void expectProperties(Block block, String id, String... properties) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        require(state != null && id.equals(state.owner().value().id().asString()),
                "missing " + id + " at " + block.getLocation());
        for (int i = 0; i < properties.length; i += 2) {
            var property = state.getProperty(properties[i]);
            String actual = property == null ? "missing"
                    : state.get(property).toString().toLowerCase(Locale.ROOT);
            require(properties[i + 1].equals(actual), id + " " + properties[i] + " expected "
                    + properties[i + 1] + " but got " + actual + " at " + block.getLocation());
        }
    }

    private void expect(Block block, String id, String vanillaData, String... properties) {
        expectProperties(block, id, properties);
        var reference = world.getBlockAt(608, y, 610);
        if (!this.fixtures.contains(reference)) {
            fixture(reference);
        }
        reference.setBlockData(Bukkit.createBlockData("minecraft:" + vanillaData), false);
        var expected = new HashSet<>(reference.getCollisionShape().getBoundingBoxes());
        var actual = new HashSet<>(block.getCollisionShape().getBoundingBoxes());
        require(expected.equals(actual), id + " collision for " + vanillaData + " expected "
                + expected + " but got " + actual);
    }

    private void fixture(Block block) {
        require(block.getType().isAir(), "occupied step fixture at " + block.getLocation());
        this.fixtures.add(block);
    }

    private void clear() {
        for (var block : this.fixtures) {
            if (CraftEngineBlocks.isCustomBlock(block)) {
                CraftEngineBlocks.remove(block);
            }
            block.setType(Material.AIR, false);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
