package net.bailanya.cebotania.bauble;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Paper 没有公开挥手进度，也不允许直接保留原版的隐藏药水效果链。 */
final class RingNativeEffects {

    private static final Access ACCESS = resolve();

    private RingNativeEffects() {
    }

    private static Access resolve() {
        try {
            var craftPlayer = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
            var living = Class.forName("net.minecraft.world.entity.LivingEntity");
            var holder = Class.forName("net.minecraft.core.Holder");
            var craftType = Class.forName("org.bukkit.craftbukkit.potion.CraftPotionEffectType");
            var effect = Class.forName("net.minecraft.world.effect.MobEffectInstance");
            var gameMode = Class.forName("net.minecraft.server.level.ServerPlayer").getField("gameMode");
            var destroying = gameMode.getType().getDeclaredField("isDestroyingBlock");
            destroying.setAccessible(true);
            var jumpPower = living.getDeclaredMethod("getJumpPower");
            jumpPower.setAccessible(true);
            return new Access(jumpPower, gameMode, destroying, craftPlayer.getMethod("getHandle"), living.getMethod("getSwingAnimation", float.class),
                    living.getMethod("getEffect", holder), craftType.getMethod("bukkitToMinecraftHolder",
                    PotionEffectType.class), effect.getField("hiddenEffect"));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not initialize ring effects for this server", e);
        }
    }

    static boolean isDestroyingBlock(Player player) {
        try {
            return ACCESS.destroying().getBoolean(ACCESS.gameMode().get(ACCESS.handle().invoke(player)));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read server mining state", e);
        }
    }

    static boolean swingAtQuarter(Player player) {
        try {
            return (float) ACCESS.swing().invoke(ACCESS.handle().invoke(player), 1f) == 0.25f;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read player swing animation", e);
        }
    }

    static float jumpPower(Player player) {
        try {
            return (float) ACCESS.jumpPower().invoke(ACCESS.handle().invoke(player));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read native jump power", e);
        }
    }

    static Object active(Player player, PotionEffectType type) {
        try {
            return ACCESS.effect().invoke(ACCESS.handle().invoke(player), ACCESS.holder().invoke(null, type));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read active potion effect", e);
        }
    }

    static Object hidden(Object effect) {
        try {
            return effect == null ? null : ACCESS.hidden().get(effect);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read hidden potion effect", e);
        }
    }

    static void setHidden(Object effect, Object hidden) {
        try {
            if (effect != null) {
                ACCESS.hidden().set(effect, hidden);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not preserve hidden potion effect", e);
        }
    }

    private record Access(Method jumpPower, Field gameMode, Field destroying, Method handle, Method swing, Method effect, Method holder, Field hidden) {
    }
}
