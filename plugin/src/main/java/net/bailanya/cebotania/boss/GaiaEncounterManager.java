package net.bailanya.cebotania.boss;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Owns active encounters and their repeating server-thread update. */
public final class GaiaEncounterManager implements Listener, Runnable, AutoCloseable {
    private final JavaPlugin plugin;
    private final NamespacedKey entityId;
    private final NamespacedKey sourceX;
    private final NamespacedKey sourceY;
    private final NamespacedKey sourceZ;
    private final NamespacedKey hardMode;
    private final Map<UUID, GaiaEncounter> encounters = new HashMap<>();
    private final Map<String, UUID> byArena = new HashMap<>();
    private final Map<UUID, UUID> byBossEntity = new HashMap<>();
    private int taskId = -1;
    private boolean closed;

    public static double healthForPlayers(int players) {
        int count = Math.max(1, players);
        return GaiaEncounter.BASE_HEALTH * (count > 1 ? 1.0 + count * 0.25 : 1.0);
    }

    public static double capDamage(double damage) {
        return Math.max(0.0, Math.min(GaiaEncounter.DAMAGE_CAP, damage));
    }

    public static int essenceReward(boolean hard, boolean killer) {
        return killer ? (hard ? 16 : 8) : (hard ? 10 : 6);
    }

    public GaiaEncounterManager(JavaPlugin plugin) {
        this.plugin = plugin;
        entityId = new NamespacedKey(plugin, "gaia_encounter");
        sourceX = new NamespacedKey(plugin, "gaia_source_x");
        sourceY = new NamespacedKey(plugin, "gaia_source_y");
        sourceZ = new NamespacedKey(plugin, "gaia_source_z");
        hardMode = new NamespacedKey(plugin, "gaia_hard_mode");
        cleanupOrphans();
        taskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, this, 1L, 1L);
    }

    boolean relicsEnabled() { return plugin.getConfig().getBoolean("relics.enabled", true); }

    NamespacedKey entityIdKey() { return entityId; }
    NamespacedKey sourceXKey() { return sourceX; }
    NamespacedKey sourceYKey() { return sourceY; }
    NamespacedKey sourceZKey() { return sourceZ; }
    NamespacedKey hardModeKey() { return hardMode; }

    public GaiaArenaRules.Validation validate(Block beacon) { return GaiaArenaRules.validate(beacon); }

    public boolean start(Player player, Block beacon, boolean hard) {
        if (closed) {
            player.sendMessage("§c盖亚仪式管理器尚未就绪。");
            return false;
        }
        String arena = arenaKey(beacon.getLocation());
        UUID previousId = byArena.get(arena);
        GaiaEncounter previous = previousId == null ? null : encounters.get(previousId);
        if (previous != null && previous.active()) {
            player.sendMessage("§c这座盖亚仪式场地已经有守护者。");
            return false;
        }
        for (GaiaEncounter active : encounters.values()) {
            Location other = active.beacon();
            if (active.active() && other.getWorld().equals(beacon.getWorld())
                    && Math.abs(other.getX() - (beacon.getX() + 0.5)) <= 15
                    && Math.abs(other.getY() - (beacon.getY() + 0.5)) <= 15
                    && Math.abs(other.getZ() - (beacon.getZ() + 0.5)) <= 15) {
                player.sendMessage("§c这座盖亚仪式场地附近已经有守护者。");
                return false;
            }
        }
        GaiaArenaRules.Validation validation = validate(beacon);
        if (!validation.valid()) {
            player.sendMessage("§c无法召唤盖亚守护者：" + validation.reason());
            return false;
        }
        Location center = beacon.getLocation().add(0.5, 0.5, 0.5);
        var nearby = beacon.getWorld().getNearbyPlayers(center, 15, 15, 15).stream()
                .filter(p -> !p.isDead() && p.getGameMode() != GameMode.SPECTATOR).toList();
        if (nearby.isEmpty()) nearby = java.util.List.of(player);

        GaiaEncounter encounter;
        try {
            encounter = new GaiaEncounter(this, beacon.getLocation(), hard, nearby);
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "盖亚守护者生成失败", failure);
            player.sendMessage("§c守护者生成失败，召唤材料未消耗。");
            return false;
        }
        encounters.put(encounter.id(), encounter);
        byArena.put(arena, encounter.id());
        byBossEntity.put(encounter.entityId(), encounter.id());

        var hand = player.getInventory().getItemInMainHand();
        int remaining = hand.getAmount() - 1;
        if (remaining <= 0) player.getInventory().setItemInMainHand(null);
        else hand.setAmount(remaining);
        player.sendMessage(hard ? "§5强化盖亚仪式已经启动。" : "§5盖亚仪式已经启动。");
        for (Player participant : nearby) {
            if (!participant.equals(player)) participant.sendMessage("§5盖亚守护者即将苏醒。");
        }
        return true;
    }

    @Override
    public void run() {
        if (closed) return;
        for (GaiaEncounter encounter : new ArrayList<>(encounters.values())) {
            try {
                encounter.tick();
            } catch (Throwable failure) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE,
                        "盖亚 encounter " + encounter.id() + " 更新失败，已中止", failure);
                encounter.abort();
            }
        }
    }

    private GaiaEncounter encounter(Entity entity) {
        if (!(entity instanceof WitherSkeleton)) return null;
        UUID id = byBossEntity.get(entity.getUniqueId());
        return id == null ? null : encounters.get(id);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        GaiaEncounter encounter = encounter(event.getEntity());
        if (encounter == null) return;
        if (attacker(event) == null || !encounter.active() || encounter.invulnerableNow()) {
            event.setCancelled(true);
            return;
        }
        event.setDamage(capDamage(event.getDamage()));
    }

    private static Player attacker(EntityDamageByEntityEvent event) {
        return event.getDamageSource().getCausingEntity() instanceof Player player
                && player.getGameMode() != GameMode.SPECTATOR ? player : null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void recordDamage(EntityDamageByEntityEvent event) {
        GaiaEncounter encounter = encounter(event.getEntity());
        Player player = attacker(event);
        if (encounter != null && player != null && event.getFinalDamage() > 0) encounter.hit(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onOtherDamage(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent) return;
        if (encounter(event.getEntity()) != null) event.setCancelled(true);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        GaiaEncounter encounter = encounter(event.getEntity());
        if (encounter == null) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
        encounter.defeat(event.getEntity().getKiller());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        for (GaiaEncounter encounter : encounters.values()) encounter.removeViewer(event.getPlayer());
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!closed) cleanupOrphans(event.getEntities());
    }

    @EventHandler
    public void onWorldUnload(WorldUnloadEvent event) {
        for (GaiaEncounter encounter : new ArrayList<>(encounters.values())) {
            if (encounter.beacon().getWorld().equals(event.getWorld())) encounter.abort();
        }
    }

    void finished(GaiaEncounter encounter) {
        encounters.remove(encounter.id());
        byBossEntity.remove(encounter.entityId());
        byArena.remove(arenaKey(encounter.beacon()), encounter.id());
    }

    private void cleanupOrphans() {
        for (World world : Bukkit.getWorlds()) cleanupOrphans(world.getEntities());
    }

    private void cleanupOrphans(Iterable<Entity> entities) {
        for (Entity entity : entities) {
            String value = entity.getPersistentDataContainer().get(entityId, PersistentDataType.STRING);
            if (value == null) continue;
            try {
                if (!encounters.containsKey(UUID.fromString(value))) entity.remove();
            } catch (IllegalArgumentException malformed) {
                entity.remove();
            }
        }
    }

    private static String arenaKey(Location location) {
        return location.getWorld().getUID() + ":" + location.getBlockX() + ":"
                + location.getBlockY() + ":" + location.getBlockZ();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (taskId >= 0) Bukkit.getScheduler().cancelTask(taskId);
        for (GaiaEncounter encounter : new ArrayList<>(encounters.values())) encounter.abort();
        for (World world : Bukkit.getWorlds()) cleanupOrphans(world.getEntities());
    }
}
