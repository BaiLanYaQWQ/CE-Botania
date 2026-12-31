package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** All loaded overseers share one visual ray per player per world tick. */
public final class EnderOverseerController extends DeviceController {
    private static final Map<World, Sight> SIGHT = new WeakHashMap<>();
    private record Sight(long time, Set<BlockPos> hits) {}
    private long lastLook = -2;
    private boolean powered;
    private boolean initialized;

    EnderOverseerController(BlockEntity entity) { super(entity, 0, 1); }
    @Override protected String rootKey() { return "cebotania:ender_eye_block"; }
    @Override public int signal(int side) { return powered ? 15 : 0; }

    @Override public void serverTick() {
        var block = block();
        var world = block.getWorld();
        long now = world.getGameTime();
        Sight sight = SIGHT.get(world);
        if (sight == null || sight.time != now) {
            var hits = new HashSet<BlockPos>();
            for (var player : VisualRay.players(world)) {
                if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) continue;
                var helmet = player.getInventory().getHelmet();
                if (helmet != null && helmet.getType() == Material.CARVED_PUMPKIN) continue;
                var hit = VisualRay.trace(player);
                if (hit != null) hits.add(hit);
            }
            sight = new Sight(now, hits);
            SIGHT.put(world, sight);
        }
        if (sight.hits.contains(position())) lastLook = now;
        boolean looking = now - lastLook < 2;
        if (!initialized || looking != powered) {
            initialized = true;
            powered = looking;
            if (!powered) clearParts();
            notifyPower();
        }
        if (powered) {
            skin("ender_eye_block_powered");
            if (now % 4 == 0) world.spawnParticle(Particle.DUST, block.getLocation().toCenterLocation(),
                    2, .4, .4, .4, 0, new Particle.DustOptions(org.bukkit.Color.RED, .7f));
        }
    }

    // Bukkit's rayTraceBlocks uses collision or outline, neither matches VISUAL (e.g. glass).
    private static final class VisualRay {
        private static final Method HANDLE, CLIP, TYPE, POS, PLAYERS, BUKKIT;
        private static final Constructor<?> VECTOR, CONTEXT;
        private static final Object VISUAL, NONE;
        static {
            try {
                PLAYERS = Class.forName("net.minecraft.server.level.ServerLevel").getMethod("players");
                BUKKIT = Class.forName("net.minecraft.server.level.ServerPlayer").getMethod("getBukkitEntity");
                Class<?> vec = Class.forName("net.minecraft.world.phys.Vec3");
                Class<?> ctx = Class.forName("net.minecraft.world.level.ClipContext");
                Class<?> mode = Class.forName(ctx.getName() + "$Block");
                Class<?> fluid = Class.forName(ctx.getName() + "$Fluid");
                VISUAL = mode.getField("VISUAL").get(null);
                NONE = fluid.getField("NONE").get(null);
                VECTOR = vec.getConstructor(double.class, double.class, double.class);
                CONTEXT = ctx.getConstructor(vec, vec, mode, fluid, Class.forName("net.minecraft.world.entity.Entity"));
                HANDLE = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer").getMethod("getHandle");
                CLIP = Class.forName("net.minecraft.world.level.BlockGetter").getMethod("clip", ctx);
                TYPE = CLIP.getReturnType().getMethod("getType");
                POS = CLIP.getReturnType().getMethod("getBlockPos");
            } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
        }

        // Leaves filters simulated players out of CraftWorld.getPlayers(). Vanilla uses all server players.
        static java.util.List<Player> players(World world) {
            try {
                var result = new java.util.ArrayList<Player>();
                var level = CraftWorldProxy.INSTANCE.getWorld(world);
                for (var entity : (java.util.List<?>) PLAYERS.invoke(level)) result.add((Player) BUKKIT.invoke(entity));
                return result;
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }

        static BlockPos trace(Player player) {
            var eye = player.getEyeLocation();
            var end = eye.clone().add(eye.getDirection().multiply(64));
            try {
                Object from = VECTOR.newInstance(eye.getX(), eye.getY(), eye.getZ());
                Object to = VECTOR.newInstance(end.getX(), end.getY(), end.getZ());
                Object ctx = CONTEXT.newInstance(from, to, VISUAL, NONE, HANDLE.invoke(player));
                Object hit = CLIP.invoke(CraftWorldProxy.INSTANCE.getWorld(player.getWorld()), ctx);
                return "BLOCK".equals(((Enum<?>) TYPE.invoke(hit)).name()) ? LocationUtils.fromBlockPos(POS.invoke(hit)) : null;
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    }
}
