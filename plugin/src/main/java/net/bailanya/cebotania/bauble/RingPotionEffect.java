package net.bailanya.cebotania.bauble;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

final class RingPotionEffect {

    private static final ThreadLocal<Boolean> UPDATING = ThreadLocal.withInitial(() -> false);

    private final NamespacedKey owner;
    private final PotionEffectType type;
    private final int amplifier;

    RingPotionEffect(String id, PotionEffectType type, int amplifier) {
        this.owner = new NamespacedKey("cebotania", id);
        this.type = type;
        this.amplifier = amplifier;
    }

    static boolean isUpdating() {
        return UPDATING.get();
    }

    PotionEffectType type() {
        return type;
    }

    boolean owns(Player player, PotionEffect effect) {
        return marked(player) && matches(effect);
    }

    void enable(Player player) {
        var current = player.getPotionEffect(type);
        if (owns(player, current)) {
            if (!current.isInfinite()) {
                update(() -> player.addPotionEffect(instance(PotionEffect.INFINITE_DURATION)));
            }
            return;
        }
        if (current != null && (current.getAmplifier() >= amplifier || current.getDuration() == 1)) {
            return;
        }
        update(() -> {
            // 先短暂覆盖较弱效果，让原版把它保留在隐藏效果链中，再延长戒指效果。
            if (current != null && !player.addPotionEffect(instance(1))) {
                return;
            }
            if (player.addPotionEffect(instance(PotionEffect.INFINITE_DURATION)) || current != null) {
                player.getPersistentDataContainer().set(owner, PersistentDataType.BYTE, (byte) 1);
            }
        });
    }

    void fade(Player player, int duration) {
        var current = player.getPotionEffect(type);
        if (owns(player, current) && current.isInfinite()) {
            replace(player, instance(duration), false);
        }
    }

    void clear(Player player) {
        if (!marked(player)) {
            return;
        }
        var current = player.getPotionEffect(type);
        if (matches(current)) {
            if (current.isInfinite()) {
                replace(player, null, true);
            }
        } else {
            removeHiddenRingEffect(player);
            relinquish(player);
        }
    }

    void yieldTo(Player player, PotionEffect incoming) {
        var current = player.getPotionEffect(type);
        if (!marked(player) || current == null) {
            return;
        }
        if (current.getAmplifier() != amplifier) {
            // 更强的外来效果已生效，原版可能把戒指效果放到了隐藏链首位。
            removeHiddenRingEffect(player);
            relinquish(player);
        } else if (incoming.getAmplifier() == amplifier && incoming.isInfinite()) {
            relinquish(player);
        } else {
            // 已有的无限戒指效果可能挡住同级或较弱的外来效果。
            replace(player, null, true);
            update(() -> player.addPotionEffect(incoming));
        }
    }

    private void removeHiddenRingEffect(Player player) {
        var current = player.getPotionEffect(type);
        if (current != null && matches(current.getHiddenPotionEffect())) {
            Object active = RingNativeEffects.active(player, type);
            RingNativeEffects.setHidden(active, RingNativeEffects.hidden(RingNativeEffects.hidden(active)));
        }
    }

    private void replace(Player player, PotionEffect next, boolean clearOwner) {
        var current = player.getPotionEffect(type);
        if (current == null) {
            relinquish(player);
            return;
        }
        var hidden = current.getHiddenPotionEffect();
        Object nativeHidden = hidden == null ? null : RingNativeEffects.hidden(RingNativeEffects.active(player, type));
        update(() -> {
            player.removePotionEffect(type);
            if (player.hasPotionEffect(type)) {
                return;
            }
            if (clearOwner) {
                relinquish(player);
            }
            if (next != null && player.addPotionEffect(next)) {
                RingNativeEffects.setHidden(RingNativeEffects.active(player, type), nativeHidden);
                return;
            }
            if (hidden != null && (hidden.isInfinite() || hidden.getDuration() > 0)
                    && player.addPotionEffect(hidden)) {
                RingNativeEffects.setHidden(RingNativeEffects.active(player, type), RingNativeEffects.hidden(nativeHidden));
            }
        });
    }

    private PotionEffect instance(int duration) {
        return new PotionEffect(type, duration, amplifier, false, true, true);
    }

    private boolean matches(PotionEffect effect) {
        return effect != null && effect.getAmplifier() == amplifier && !effect.isAmbient()
                && effect.hasParticles() && effect.hasIcon();
    }

    private boolean marked(Player player) {
        return player.getPersistentDataContainer().has(owner, PersistentDataType.BYTE);
    }

    void relinquish(Player player) {
        player.getPersistentDataContainer().remove(owner);
    }

    private static void update(Runnable action) {
        boolean previous = UPDATING.get();
        UPDATING.set(true);
        try {
            action.run();
        } finally {
            UPDATING.set(previous);
        }
    }
}
