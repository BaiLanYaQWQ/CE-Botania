package net.bailanya.cebotania.brew;

import org.bukkit.World;
import org.bukkit.entity.FishHook;
import org.bukkit.util.BoundingBox;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** Leaves 26.3 exposes neither an extra fishing-hook tick nor a positive natural spawn rule in Paper. */
public final class NativeBrews implements AutoCloseable {
    private final Map<Object, Object> placements;
    private final Map<Object, Object> originals = new HashMap<>();
    private final Map<Object, Object> installed = new HashMap<>();
    private static final Method HOOK_HANDLE, HOOK_TICK;

    static {
        try {
            HOOK_HANDLE = Class.forName("org.bukkit.craftbukkit.entity.CraftFishHook").getMethod("getHandle");
            HOOK_TICK = Class.forName("net.minecraft.world.entity.projectile.FishingHook").getMethod("tick");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot resolve fishing hook", e);
        }
    }

    static void tickHook(FishHook hook) {
        try {
            HOOK_TICK.invoke(HOOK_HANDLE.invoke(hook));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot tick fishing hook", e);
        }
    }

    @SuppressWarnings("unchecked")
    public NativeBrews() {
        try {
            var spawn = Class.forName("net.minecraft.world.entity.SpawnPlacements");
            var field = spawn.getDeclaredField("DATA_BY_TYPE");
            field.setAccessible(true);
            placements = (Map<Object, Object>) field.get(null);
            var data = Class.forName(spawn.getName() + "$Data");
            var predicate = Class.forName(spawn.getName() + "$SpawnPredicate");
            var constructor = data.getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            var height = accessor(data, "heightMap");
            var placement = accessor(data, "placement");
            var original = accessor(data, "predicate");
            var test = predicate.getMethods()[0];
            var category = Class.forName("net.minecraft.world.entity.EntityType").getMethod("getCategory");
            var level = Class.forName("net.minecraft.world.level.ServerLevelAccessor").getMethod("getLevel");
            var world = level.getReturnType().getMethod("getWorld");
            var pos = Class.forName("net.minecraft.core.BlockPos");
            var x = pos.getMethod("getX");
            var y = pos.getMethod("getY");
            var z = pos.getMethod("getZ");
            for (var entry : placements.entrySet()) {
                if (!((Enum<?>) category.invoke(entry.getKey())).name().equals("MONSTER")) continue;
                var rule = original.invoke(entry.getValue());
                var wrapper = Proxy.newProxyInstance(predicate.getClassLoader(), new Class<?>[]{predicate}, (proxy, method, args) -> {
                    if (!method.equals(test)) return method.invoke(rule, args);
                    if ((boolean) test.invoke(rule, args)) return true;
                    if (!((Enum<?>) args[2]).name().equals("NATURAL")) return false;
                    var at = args[3];
                    double bx = (int) x.invoke(at), by = (int) y.invoke(at), bz = (int) z.invoke(at);
                    var bounds = new BoundingBox(bx-64, by-64, bz-64, bx+65, by+65, bz+65);
                    World bukkit = (World) world.invoke(level.invoke(args[1]));
                    return bukkit.getPlayers().stream().anyMatch(player ->
                            bounds.overlaps(player.getBoundingBox()) && BrewEffects.bloodthirst(player));
                });
                originals.put(entry.getKey(), entry.getValue());
                installed.put(entry.getKey(), constructor.newInstance(height.invoke(entry.getValue()),
                        placement.invoke(entry.getValue()), wrapper));
            }
            placements.putAll(installed);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot resolve natural monster spawn rules", e);
        }
    }

    private static Method accessor(Class<?> data, String name) throws ReflectiveOperationException {
        var method = data.getDeclaredMethod(name);
        method.setAccessible(true);
        return method;
    }

    @Override public void close() {
        originals.forEach((type, original) -> placements.replace(type, installed.get(type), original));
    }
}
