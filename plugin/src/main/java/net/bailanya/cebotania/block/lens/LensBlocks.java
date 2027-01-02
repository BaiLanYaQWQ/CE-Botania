package net.bailanya.cebotania.block.lens;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.FireworkEffect;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.PistonMoveReaction;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Firework;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** 只对已加载的原版方块执行世界修改；不能把自定义方块的载体当成原版掉落物。 */
public final class LensBlocks {
    private static final List<BlockFace> FACES = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST);
    private static final List<Material> DIAMOND = List.of(Material.DIAMOND_PICKAXE, Material.DIAMOND_AXE,
            Material.DIAMOND_HOE, Material.DIAMOND_SHOVEL);
    private static final List<Material> IRON = List.of(Material.IRON_PICKAXE, Material.IRON_AXE,
            Material.IRON_HOE, Material.IRON_SHOVEL);

    private LensBlocks() {}

    public static boolean loaded(Block block) {
        var world = block.getWorld();
        return block.getY() >= world.getMinHeight() && block.getY() < world.getMaxHeight()
                && world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                && world.getWorldBorder().isInside(block.getLocation().toCenterLocation());
    }

    public static boolean mayChange(Block block) {
        return loaded(block) && !Boolean.FALSE.equals(block.getWorld().getGameRuleValue(GameRules.PROJECTILES_CAN_BREAK_BLOCKS));
    }

    public static boolean relay(Block block) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        return state != null && !state.isEmpty() && state.owner().value().id().asString().equals("botania:piston_relay");
    }

    private static ItemStack tool(Block block, List<Material> tools) {
        if (block.getType().getHardness() < 0 || CraftEngineBlocks.isCustomBlock(block)
                || block.getState(false) instanceof TileState) return null;
        if (!block.getBlockData().requiresCorrectToolForDrops()) return new ItemStack(Material.WOODEN_PICKAXE);
        for (var material : tools) {
            var candidate = new ItemStack(material);
            if (block.isPreferredTool(candidate)) return candidate;
        }
        return null;
    }

    /** 探测只判断可挖性，实际扣费由调用方在成功移除之后执行。 */
    public static boolean bore(Block block, boolean preview, Location dropsAt) {
        var tool = tool(block, DIAMOND);
        if (tool == null) return false;
        if (preview) return true;
        var before = block.getBlockData();
        var restore = before instanceof Waterlogged wet && wet.isWaterlogged() ? Material.WATER : Material.AIR;
        var event = new BlockDestroyEvent(block, restore.createBlockData(), before, 0, true);
        if (!event.callEvent() || !block.getBlockData().equals(before)) return false;
        var world = block.getWorld();
        var drops = event.willDrop() && Boolean.TRUE.equals(world.getGameRuleValue(GameRules.BLOCK_DROPS))
                ? block.getDrops(tool) : List.<ItemStack>of();
        block.setType(restore);
        if (block.getBlockData().equals(before)) return false;
        if (dropsAt == null || !loaded(dropsAt.getBlock())) dropsAt = block.getLocation().toCenterLocation();
        for (var stack : drops) world.dropItem(dropsAt, stack);
        return true;
    }

    public static void fall(Block block) {
        var below = block.getRelative(BlockFace.DOWN);
        if (!loaded(below) || !below.isReplaceable() || CraftEngineBlocks.isCustomBlock(below)) return;
        var tool = tool(block, IRON);
        if (tool == null || !block.getType().isItem()) return;
        tool.addUnsafeEnchantment(Enchantment.SILK_TOUCH, 1);
        if (block.getDrops(tool).stream().noneMatch(item -> item.getType() == block.getType())) return;
        var before = block.getBlockData();
        if (before instanceof Waterlogged wet && wet.isWaterlogged()) return;
        if (!new BlockDestroyEvent(block, Material.AIR.createBlockData(), before, 0, false).callEvent()
                || !block.getBlockData().equals(before)) return;
        block.setType(Material.AIR, false);
        if (!block.isEmpty()) return;
        boolean spawned = false;
        try {
            var falling = block.getWorld().spawnFallingBlock(block.getLocation().add(.5, 0, .5), before);
            spawned = falling.isValid();
            if (spawned) falling.setTicksLived(1);
        } finally {
            if (!spawned && block.isEmpty()) block.setBlockData(before);
        }
    }

    /** 不模拟黏性支路、容器、破坏型活塞反应或多格结构，避免局部移动复制库存。 */
    public static void push(Block block, BlockFace face) {
        var direction = face.getOppositeFace();
        var piston = block.getRelative(face);
        if (!loaded(piston)) return;
        var line = new ArrayList<Block>();
        var cursor = block;
        while (loaded(cursor) && !cursor.isEmpty()) {
            if (line.size() == 12 || cursor.getPistonMoveReaction() != PistonMoveReaction.MOVE
                    || !cursor.getType().isOccluding() || cursor.getType().getHardness() < 0
                    || cursor.getType() == Material.OBSIDIAN || cursor.getType() == Material.CRYING_OBSIDIAN
                    || cursor.getType() == Material.RESPAWN_ANCHOR || cursor.getType() == Material.REINFORCED_DEEPSLATE
                    || cursor.getState(false) instanceof TileState || CraftEngineBlocks.isCustomBlock(cursor)) return;
            line.add(cursor);
            cursor = cursor.getRelative(direction);
        }
        if (!loaded(cursor) || line.isEmpty()) return;
        var states = line.stream().map(Block::getBlockData).toList();
        if (!new BlockPistonExtendEvent(piston, List.copyOf(line), direction).callEvent() || !cursor.isEmpty()) return;
        for (int i = 0; i < line.size(); i++) if (!line.get(i).getBlockData().equals(states.get(i))) return;
        for (int i = line.size() - 1; i >= 0; i--) line.get(i).getRelative(direction).setBlockData(states.get(i), false);
        block.setType(Material.AIR);
    }

    public static void ignite(Block hit, Block adjacent) {
        if (!loaded(adjacent) || CraftEngineBlocks.isCustomBlock(adjacent)) return;
        if (adjacent.getType() == Material.NETHER_PORTAL) {
            var state = adjacent.getBlockData();
            if (new BlockDestroyEvent(adjacent, Material.AIR.createBlockData(), state, 0, false).callEvent()
                    && adjacent.getBlockData().equals(state)) adjacent.setType(Material.AIR);
            return;
        }
        if (!adjacent.isEmpty()) return;
        var below = adjacent.getRelative(BlockFace.DOWN);
        if (!loaded(below)) return;
        var fire = below.getType() == Material.SOUL_SAND || below.getType() == Material.SOUL_SOIL
                ? Material.SOUL_FIRE : Material.FIRE;
        if (fire.createBlockData().isSupported(adjacent)
                && new BlockIgniteEvent(adjacent, BlockIgniteEvent.IgniteCause.FIREBALL, hit).callEvent()
                && adjacent.isEmpty()) adjacent.setType(fire);
    }

    public static void firework(Location at, int rgb) {
        var random = ThreadLocalRandom.current();
        double roll = random.nextDouble();
        var shape = roll > .9 ? FireworkEffect.Type.STAR : roll > .25 ? FireworkEffect.Type.BALL : FireworkEffect.Type.BALL_LARGE;
        at.getWorld().spawn(at, Firework.class, rocket -> {
            var meta = rocket.getFireworkMeta();
            meta.setPower(random.nextInt(2, 5));
            meta.addEffect(FireworkEffect.builder().with(shape).withColor(Color.fromRGB(rgb))
                    .flicker(random.nextDouble() < .05).trail(random.nextDouble() < .05).build());
            rocket.setFireworkMeta(meta);
        });
    }

    private static String family(Material material) {
        String name = material.name();
        if (material == Material.GLASS || material == Material.GLASS_PANE) return "STAINED_" + name;
        for (var dye : DyeColor.values()) {
            if (name.startsWith(dye.name() + "_")) {
                name = name.substring(dye.name().length() + 1);
                break;
            }
        }
        return switch (name) {
            case "STAINED_GLASS", "STAINED_GLASS_PANE", "TERRACOTTA", "GLAZED_TERRACOTTA", "WOOL", "CARPET",
                    "CONCRETE", "CONCRETE_POWDER", "CANDLE", "CANDLE_CAKE" -> name;
            default -> null;
        };
    }

    public static void paint(Block origin, LensStack.Part part) {
        var original = origin.getType();
        var family = family(original);
        if (family == null || part.dye() == null) return;
        var queue = new ArrayDeque<Block>();
        var checked = new HashSet<Block>();
        queue.add(origin);
        checked.add(origin);
        int remaining = 1000;
        while (!queue.isEmpty() && remaining-- > 0) {
            var block = queue.remove();
            if (block.getType() != original || CraftEngineBlocks.isCustomBlock(block)) continue;
            var color = Material.getMaterial(part.dye().name() + "_" + family);
            if (color != null && color != original) {
                var next = block.getState();
                var data = color.createBlockData();
                block.getBlockData().copyTo(data);
                next.setBlockData(data);
                if (!new BlockSpreadEvent(block, origin, next).callEvent() || block.getType() != original) continue;
                block.setBlockData(data);
            }
            for (var face : FACES) {
                var neighbor = block.getRelative(face);
                if (checked.add(neighbor) && loaded(neighbor) && neighbor.getType() == original) queue.add(neighbor);
            }
        }
    }
}
