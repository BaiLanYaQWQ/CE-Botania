package net.bailanya.cebotania.flower;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import io.papermc.paper.block.MovingPiston;
import org.bukkit.Color;
import org.bukkit.Fluid;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

/** 热爆花只在引信剩一刻时吸收一枚未浸入流体的 TNT。 */
public final class Entropinnyum implements Listener {
    private static final NamespacedKey DUPLICATED = new NamespacedKey("cebotania", "unethical_tnt");
    private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};
    private static final StackWalker STACK = StackWalker.getInstance();
    private static final Particle.DustOptions SPARK = new Particle.DustOptions(Color.fromRGB(255, 32, 32), 1.5f);

    private record Candidate(TNTPrimed tnt, Block origin) {}
    private final ArrayList<Candidate> pending = new ArrayList<>();
    private static volatile boolean penalizeDuplicated = true;

    /** 由插件配置决定是否惩罚复制 TNT；关闭后所有 TNT 都按正常的 6,500 结算。 */
    public static void setPenalizeDuplicated(boolean enabled) {
        penalizeDuplicated = enabled;
    }

    public static boolean isPenalizeDuplicated() {
        return penalizeDuplicated;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent event) {
        if (!(event.getEntity() instanceof TNTPrimed tnt)) return;
        if (!penalizeDuplicated) return;
        // RedVein 的活塞事件在移动前触发，没有配对的结束事件。只跟踪移动调用中
        // 同步生成的 TNT，避免把同刻、同格独立点燃的普通 TNT 误判为复制品。
        if (STACK.walk(frames -> frames.anyMatch(frame -> frame.getMethodName().equals("moveBlocks")
                && frame.getClassName().equals("net.minecraft.world.level.block.piston.PistonBaseBlock")))) {
            pending.add(new Candidate(tnt, event.getLocation().getBlock()));
        }
    }

    @EventHandler
    public void afterMoves(ServerTickEndEvent event) {
        if (pending.isEmpty()) return;
        if (!penalizeDuplicated) {
            pending.clear();
            return;
        }
        // 生成事件发生时目标移动方块实体可能还未写入。等本刻移动完成，再按出生格核实。
        try {
            for (var candidate : pending) {
                var tnt = candidate.tnt();
                if (tnt.isValid() && movedTntAway(candidate.origin())) {
                    tnt.getPersistentDataContainer().set(DUPLICATED, PersistentDataType.BYTE, (byte) 1);
                }
            }
        } finally {
            pending.clear();
        }
    }

    private static boolean movedTntAway(Block origin) {
        var world = origin.getWorld();
        for (var side : SIDES) {
            var target = origin.getRelative(side);
            if (!world.isChunkLoaded(target.getX() >> 4, target.getZ() >> 4)
                    || target.getType() != Material.MOVING_PISTON
                    || !(target.getState(false) instanceof MovingPiston piston)) continue;
            // Paper 返回的是活塞朝向，回拉时实际位移与朝向相反。
            var movement = piston.isExtending() ? piston.getDirection() : piston.getDirection().getOppositeFace();
            if (movement == side && piston.getMovingBlock().getMaterial() == Material.TNT) return true;
        }
        return false;
    }

    /** 调用方先检查储魔为零。调度在实体刻前执行，引信减到零时核心会立即爆炸。 */
    public static long tick(Block block) {
        var world = block.getWorld();
        for (var tnt : world.getNearbyEntitiesByType(TNTPrimed.class, block.getLocation().toCenterLocation(), 12.5)) {
            if (!tnt.isValid() || tnt.isDead() || tnt.getFuseTicks() != 1) continue;
            var at = tnt.getLocation();
            if (world.getFluidData(at).getFluidType() != Fluid.EMPTY) continue;
            boolean duplicated = penalizeDuplicated && tnt.getPersistentDataContainer().has(DUPLICATED, PersistentDataType.BYTE);
            tnt.remove();
            if (!tnt.isDead()) return 0;
            var random = ThreadLocalRandom.current();
            float pitch = (1 + (random.nextFloat() - random.nextFloat()) * .2f) * .7f;
            world.playSound(at, duplicated ? Sound.ENTITY_VILLAGER_NO : Sound.ENTITY_GENERIC_EXPLODE,
                    SoundCategory.BLOCKS, 1f, pitch);
            if (duplicated) {
                world.spawnParticle(Particle.ANGRY_VILLAGER, at, 50, 1, 1, 1, 0);
                return 3;
            }
            world.spawnParticle(Particle.DUST, at, 50, 1, 1, 1, 0, SPARK);
            world.spawnParticle(Particle.EXPLOSION_EMITTER, at, 1, 0, 0, 0, 0);
            return 6500;
        }
        return 0;
    }
}
