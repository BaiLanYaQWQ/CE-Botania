package net.bailanya.cebotania.brew;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.Brew;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;

import java.util.concurrent.ThreadLocalRandom;

public final class BrewEffects implements Listener {
    private static final NamespacedKey CUSTOM = new NamespacedKey("cebotania", "brew_effects");

    public static void wear(Player player, BaubleEquipment equipment, Brew brew) {
        if (brew == null || !brew.pendant()) return;
        var effect = brew.effects().getFirst();
        float rate = (float) brew.mana() / effect.duration() / (1 + effect.amplifier()) * 2.5f;
        int cost = (int) Math.ceil(rate);
        var funds = BaubleMana.find(player, equipment, cost);
        if (funds.available() < cost) return;
        boolean night = effect.type().equals("minecraft:night_vision");
        int remaining = duration(player, effect.type());
        if (remaining >= 0 && remaining < (night ? 305 : 3)) {
            apply(player, effect, night ? 385 : 80);
        }
        if (rate >= 1 || ThreadLocalRandom.current().nextFloat() < rate) funds.spend(cost);
    }

    public static void incense(Player player, Brew.Effect effect) {
        boolean night = effect.type().equals("minecraft:night_vision");
        int remaining = duration(player, effect.type());
        if (remaining >= 0 && remaining < (night ? 205 : 3)) apply(player, effect, night ? 285 : 80);
    }

    private static int duration(Player player, String type) {
        var key = NamespacedKey.fromString(type);
        if (key.getNamespace().equals("minecraft")) {
            var existing = player.getPotionEffect(Registry.MOB_EFFECT.getOrThrow(key));
            return existing == null ? 0 : existing.getDuration();
        }
        var custom = player.getPersistentDataContainer().get(CUSTOM, PersistentDataType.TAG_CONTAINER);
        return custom == null ? 0 : custom.getOrDefault(key, PersistentDataType.INTEGER, 0);
    }

    public static void featherFeet(Player player) {
        apply(player, new Brew.Effect("botania:feather_feet", 100, 0), 100);
    }

    private static void apply(Player player, Brew.Effect effect, int ticks) {
        if (effect.type().equals("botania:clear")) {
            player.clearActivePotionEffects();
            player.getPersistentDataContainer().remove(CUSTOM);
        } else if (effect.type().equals("minecraft:instant_health")) {
            player.heal(4 << effect.amplifier());
        } else if (effect.type().startsWith("minecraft:")) {
            var type = Registry.MOB_EFFECT.getOrThrow(NamespacedKey.fromString(effect.type()));
            player.addPotionEffect(new PotionEffect(type, ticks, effect.amplifier(), true, true));
        } else {
            var data = player.getPersistentDataContainer();
            var custom = data.getOrDefault(CUSTOM, PersistentDataType.TAG_CONTAINER,
                    data.getAdapterContext().newPersistentDataContainer());
            var key = NamespacedKey.fromString(effect.type());
            custom.set(key, PersistentDataType.INTEGER, Math.max(ticks, custom.getOrDefault(key, PersistentDataType.INTEGER, 0)));
            data.set(CUSTOM, PersistentDataType.TAG_CONTAINER, custom);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drink(PlayerItemConsumeEvent event) {
        var player = event.getPlayer();
        var stack = event.getItem();
        String id = BotaniaItems.idOf(stack);
        boolean vial = BrewItems.BREW_VIAL.equals(id);
        if (!vial && !BrewItems.BREW_FLASK.equals(id)) return;
        var brew = BrewItems.brew(stack);
        int sips = BrewItems.sips(stack);
        if (brew == null || sips <= 0) return;
        for (var effect : brew.effects()) apply(player, effect, effect.duration());
        if (player.getGameMode() != GameMode.CREATIVE) {
            var next = sips == 1 ? BotaniaItems.create(vial ? BrewItems.VIAL : BrewItems.FLASK)
                    : BrewItems.withSips(stack, sips - 1);
            event.setReplacement(next);
        }
    }

    public static void tickCustom(Player player) {
        var data = player.getPersistentDataContainer();
        var custom = data.get(CUSTOM, PersistentDataType.TAG_CONTAINER);
        if (custom == null) return;
        for (var key : custom.getKeys()) {
            if (key.getKey().equals("feather_feet") && player.getFallDistance() > 2.5f) player.setFallDistance(2.5f);
            if (key.getKey().equals("allure") && player.getFishHook() != null) {
                NativeBrews.tickHook(player.getFishHook());
            }
            int remaining = custom.getOrDefault(key, PersistentDataType.INTEGER, 0) - 1;
            if (remaining > 0) custom.set(key, PersistentDataType.INTEGER, remaining);
            else custom.remove(key);
        }
        if (custom.isEmpty()) data.remove(CUSTOM);
        else data.set(CUSTOM, PersistentDataType.TAG_CONTAINER, custom);
    }

    public static boolean bloodthirst(Player player) {
        return duration(player, "botania:bloodthirst") > 0 && duration(player, "botania:emptiness") == 0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL || !(event.getEntity() instanceof Enemy)) return;
        var pos = event.getLocation();
        if (!pos.getNearbyPlayers(128, 128, 128, p -> duration(p, "botania:emptiness") > 0).isEmpty()) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        if (event.getDamageSource().getCausingEntity() instanceof Player killer && duration(killer, "botania:soul_cross") > 0) {
            killer.heal(event.getEntity().getAttribute(Attribute.MAX_HEALTH).getValue() / 20);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMilk(PlayerItemConsumeEvent event) {
        if (event.getItem().getType() == Material.MILK_BUCKET) event.getPlayer().getPersistentDataContainer().remove(CUSTOM);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        event.getEntity().getPersistentDataContainer().remove(CUSTOM);
    }
}
