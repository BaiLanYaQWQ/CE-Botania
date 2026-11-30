package net.bailanya.cebotania.boss;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.relic.RelicDice;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Vex;
import org.bukkit.entity.Witch;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.entity.Zombie;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** One server-side Gaia fight. All state is owned and advanced on the server thread. */
final class GaiaEncounter {
    static final int INTRO_TICKS = 160;
    static final double BASE_HEALTH = 320.0;
    static final double DAMAGE_CAP = 32.0;
    private static final double RANGE = 15.0;

    private final GaiaEncounterManager manager;
    private final UUID id = UUID.randomUUID();
    private final Location beacon;
    private final boolean hardMode;
    private final int initialPlayerCount;
    private final Set<UUID> attackers = new HashSet<>();
    private final GaiaBossBar bar;
    private final WitherSkeleton guardian;
    private int age;
    private final GaiaAttacks attacks;
    private final GaiaAppearance appearance;
    private boolean teleported;
    private boolean summonPixiesOnHit;
    private int teleportDelay = 30;
    private final GaiaWavePhase waves = new GaiaWavePhase();
    private final List<Mob> adds = new ArrayList<>();
    private boolean ended;

    GaiaEncounter(GaiaEncounterManager manager, Location beacon, boolean hardMode, List<Player> nearby) {
        this.manager = manager;
        this.beacon = beacon.getBlock().getLocation();
        this.hardMode = hardMode;
        this.initialPlayerCount = nearby.size();
        double maxHealth = GaiaEncounterManager.healthForPlayers(nearby.size());

        this.bar = new GaiaBossBar(hardMode);
        this.guardian = beacon.getWorld().spawn(beacon.clone().add(0.5, 3, 0.5), WitherSkeleton.class, mob -> {
            mob.setCustomName(hardMode ? "§d盖亚守护者·强化" : "§5盖亚守护者");
            mob.setCustomNameVisible(true);
            mob.setPersistent(true);
            mob.setRemoveWhenFarAway(false);
            mob.setCanPickupItems(false);
            mob.getEquipment().clear();
            mob.setAware(false);
            mob.setGravity(false);
            mob.setInvulnerable(true);
            var health = mob.getAttribute(Attribute.MAX_HEALTH);
            if (health != null) health.setBaseValue(maxHealth);
            var armor = mob.getAttribute(Attribute.ARMOR);
            if (armor != null && hardMode) armor.setBaseValue(15.0);
            mob.setHealth(1.0);
            var pdc = mob.getPersistentDataContainer();
            pdc.set(manager.entityIdKey(), PersistentDataType.STRING, id.toString());
            pdc.set(manager.sourceXKey(), PersistentDataType.INTEGER, this.beacon.getBlockX());
            pdc.set(manager.sourceYKey(), PersistentDataType.INTEGER, this.beacon.getBlockY());
            pdc.set(manager.sourceZKey(), PersistentDataType.INTEGER, this.beacon.getBlockZ());
            pdc.set(manager.hardModeKey(), PersistentDataType.BYTE, (byte) (hardMode ? 1 : 0));
        });
        this.attacks = new GaiaAttacks(guardian);
        this.appearance = new GaiaAppearance(guardian);
        for (Player player : nearby) bar.addPlayer(player);
        this.guardian.getWorld().playSound(this.guardian.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.75f);
        this.guardian.getWorld().spawnParticle(Particle.PORTAL, this.guardian.getLocation().add(0, 1, 0),
                90, 1.2, 1.5, 1.2, 0.2);
    }

    UUID id() { return id; }
    UUID entityId() { return guardian.getUniqueId(); }
    Location beacon() { return beacon.clone(); }
    boolean hardMode() { return hardMode; }
    boolean active() { return !ended && guardian.isValid() && !guardian.isDead(); }
    int initialPlayerCount() { return initialPlayerCount; }
    Set<UUID> attackers() { return Set.copyOf(attackers); }
    double health() { return guardian.getHealth(); }
    double maxHealth() {
        var attribute = guardian.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? BASE_HEALTH : attribute.getValue();
    }

    boolean invulnerableNow() {
        return age < INTRO_TICKS || waves.invulnerable() || waves.waitingForThreshold(health() / maxHealth());
    }

    void hit(Player player) {
        if (ended || !player.getWorld().equals(beacon.getWorld())) return;
        attackers.add(player.getUniqueId());
        teleportDelay = 4;
        summonPixiesOnHit = true;
    }

    void removeViewer(Player player) {
        bar.removePlayer(player);
    }

    void tick() {
        if (ended) return;
        if (!beacon.getWorld().isChunkLoaded(beacon.getBlockX() >> 4, beacon.getBlockZ() >> 4)) {
            abort();
            return;
        }
        if (!guardian.isValid() || guardian.isDead()) {
            abort();
            return;
        }
        age++;
        List<Player> nearby = playersNear();
        for (Player player : nearby) {
            if (player.isSleeping()) player.wakeup(true);
            if (player.isFlying() && player.getGameMode() != org.bukkit.GameMode.CREATIVE) player.setFlying(false);
            clearShortAmbientEffects(player);
            keepInsideArena(player);
            if (!bar.getPlayers().contains(player)) bar.addPlayer(player);
        }
        for (Player player : new ArrayList<>(bar.getPlayers())) {
            if (!nearby.contains(player)) bar.removePlayer(player);
        }
        if (nearby.isEmpty()) {
            abort();
            return;
        }

        if (age <= INTRO_TICKS) {
            guardian.setInvulnerable(age < INTRO_TICKS);
            guardian.setHealth(Math.min(maxHealth(), 1.0 + (maxHealth() - 1.0) * age / INTRO_TICKS));
            if (age == INTRO_TICKS) guardian.setGravity(true);
        } else {
            boolean dying = health() / maxHealth() < 0.20;
            if (waves.startIfNeeded(health() / maxHealth())) {
                guardian.setGravity(false);
                teleportDelay = 10;
            }
            boolean launchMissile = hardMode && age % 15 < 4;
            if (waves.summoning()) {
                guardian.setVelocity(new Vector(0, waves.rising() ? 0.2 : 0, 0));
                if (waves.waveDue()) {
                    spawnWave(nearby);
                    if (hardMode && age % 3 < 2) {
                        for (int i = 0; i < initialPlayerCount; i++) attacks.launch(nearby);
                        launchMissile = false;
                    }
                }
                waves.advance();
                if (waves.finishedSummoning()) guardian.setGravity(true);
            } else {
                if (waves.invulnerable()) waves.advance();
                if (--teleportDelay <= 0) {
                    teleportStrike(nearby);
                    teleportDelay = hardMode ? (dying ? 35 : 45) : (dying ? 40 : 60);
                }
            }
            if (launchMissile) attacks.launch(nearby);
            attacks.tick(nearby);
            guardian.setInvulnerable(invulnerableNow());
        }
        appearance.tick();
        bar.setProgress(Math.max(0.0, Math.min(1.0, health() / maxHealth())));
    }

    private List<Player> playersNear() {
        return beacon.getWorld().getNearbyPlayers(beacon.clone().add(0.5, 0.5, 0.5), RANGE, RANGE, RANGE).stream()
                .filter(p -> !p.isDead() && p.getGameMode() != org.bukkit.GameMode.SPECTATOR)
                .toList();
    }

    private static void clearShortAmbientEffects(Player player) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (!effect.isInfinite() && effect.getDuration() < INTRO_TICKS && effect.isAmbient()
                    && effect.getType().getCategory() != PotionEffectTypeCategory.HARMFUL) {
                player.removePotionEffect(effect.getType());
            }
        }
    }

    private void keepInsideArena(Player player) {
        Location center = beacon.clone().add(0.5, 0.5, 0.5);
        if (player.getLocation().distanceSquared(center) < 144.0) return;
        Vector towardCenter = center.toVector().subtract(player.getLocation().toVector()).normalize();
        player.setVelocity(new Vector(towardCenter.getX(), 0.2, towardCenter.getZ()));
    }

    private void spawnWave(List<Player> nearby) {
        var random = ThreadLocalRandom.current();
        for (int p = 0; p < initialPlayerCount; p++) {
            int count = 3 + random.nextInt(2);
            for (int i = 0; i < count; i++) {
                switch (random.nextInt(3)) {
                    case 0 -> spawnAdd(random.nextInt(hardMode ? 3 : 12) == 0 ? Witch.class : Zombie.class,
                            randomMobPoint(), nearby);
                    case 1 -> spawnAdd(random.nextInt(8) == 0 ? WitherSkeleton.class : Skeleton.class,
                            randomMobPoint(), nearby);
                    case 2 -> {
                        // 原版客户端以恼鬼替代上游 Pixie，数量沿用强化/普通区间。
                        int pixies = 1 + random.nextInt(hardMode ? 8 : 5);
                        for (int j = 0; j < pixies; j++) {
                            spawnAdd(Vex.class, guardian.getLocation().add(0, 2, 0), nearby);
                        }
                    }
                    default -> throw new AssertionError();
                }
            }
        }
        beacon.getWorld().playSound(beacon, Sound.ENTITY_WITHER_SKELETON_AMBIENT, 0.8f, 0.8f);
        beacon.getWorld().spawnParticle(Particle.SMOKE, beacon.clone().add(0.5, 1, 0.5), 45, 2, 0.2, 2, 0.03);
    }

    private void spawnAdd(Class<? extends Mob> type, Location location, List<Player> nearby) {
        if (!isLoaded(location) || location.getBlockY() >= location.getWorld().getMaxHeight()) return;
        Mob add = location.getWorld().spawn(location, type, mob -> {
            mob.setRemoveWhenFarAway(false);
            mob.getPersistentDataContainer().set(manager.entityIdKey(), PersistentDataType.STRING, id.toString());
            if (mob instanceof Vex vex) {
                vex.setBound(guardian.getLocation());
                vex.setLifeTicks(300);
            } else {
                mob.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 600, 0));
            }
            if (hardMode && mob instanceof WitherSkeleton && mob.getEquipment() != null) {
                mob.getEquipment().setItemInMainHand(BotaniaItems.create("botania:elementium_sword"));
                mob.getEquipment().setItemInMainHandDropChance(0);
            }
        });
        if (add.isValid()) {
            add.setTarget(nearby.get(ThreadLocalRandom.current().nextInt(nearby.size())));
            adds.add(add);
        }
    }

    private void teleportStrike(List<Player> nearby) {
        Location old = guardian.getLocation();
        Location next = randomArenaPoint();
        if (!isLoaded(next) || !guardian.teleport(next)) return;
        guardian.setVelocity(new Vector());
        guardian.getWorld().spawnParticle(Particle.PORTAL, old.clone().add(0, 1, 0), 48, 0.6, 1, 0.6, 0.15);
        guardian.getWorld().spawnParticle(Particle.PORTAL, next.clone().add(0, 1, 0), 48, 0.6, 1, 0.6, 0.15);
        guardian.getWorld().playSound(old, Sound.ENTITY_ENDERMAN_TELEPORT, 1, 0.7f);
        guardian.getWorld().playSound(next, Sound.ENTITY_ENDERMAN_TELEPORT, 1, 0.8f);
        if (teleported) attacks.placeMines(beacon, nearby, hardMode && health() / maxHealth() < 0.2 ? 7 : 6);
        var random = ThreadLocalRandom.current();
        for (int i = 0; i < initialPlayerCount; i++) {
            int count = summonPixiesOnHit ? random.nextInt(hardMode ? 6 : 3) : 1;
            for (int j = 0; j < count; j++) spawnAdd(Vex.class, next.clone().add(0, 2, 0), nearby);
        }
        summonPixiesOnHit = false;
        teleported = true;
        var halfHeight = new Vector(0, guardian.getHeight() / 2, 0);
        Vector from = old.toVector().add(halfHeight);
        Vector segment = next.toVector().add(halfHeight).subtract(from);
        double length = segment.length();
        if (length <= 1) return;
        for (Player player : nearby) {
            var box = player.getBoundingBox().expand(0.25);
            if (box.contains(from) || box.rayTrace(from, segment, length) != null) {
                player.damage(6.0, guardian);
            }
        }
    }

    private Location randomArenaPoint() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 50; i++) {
            double x = beacon.getX() + random.nextDouble(-6, 6);
            double z = beacon.getZ() + random.nextDouble(-6, 6);
            var point = new Location(beacon.getWorld(), x, beacon.getY(), z, random.nextFloat() * 360, 0);
            if (!isLoaded(point) || !point.getBlock().isPassable()) continue;
            if (point.clone().subtract(0, 1, 0).getBlock().isPassable()) point.subtract(0, 1, 0);
            return point;
        }
        return beacon.clone().add(0.5, 1, 0.5);
    }

    void defeat(Player killer) {
        if (ended) return;
        ended = true;
        for (UUID attacker : attackers) {
            Player player = Bukkit.getPlayer(attacker);
            if (player == null || !player.isOnline() || !player.getWorld().equals(beacon.getWorld())) continue;
            boolean trueKiller = killer != null && killer.getUniqueId().equals(attacker);
            int essences = GaiaEncounterManager.essenceReward(hardMode, trueKiller);
            reward(player, BotaniaItems.create("botania:life_essence", essences));
            rewardAdditional(player, trueKiller);
        }
        for (Player player : playersNear()) {
            if (player.hasPotionEffect(org.bukkit.potion.PotionEffectType.WITHER)) {
                player.removePotionEffect(org.bukkit.potion.PotionEffectType.WITHER);
            }
        }
        guardian.getWorld().playSound(guardian.getLocation(), Sound.ENTITY_WITHER_DEATH, 1, 0.7f);
        guardian.getWorld().spawnParticle(Particle.EXPLOSION, guardian.getLocation().add(0, 1, 0), 1);
        cleanup();
    }

    private void rewardAdditional(Player player, boolean killer) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (!hardMode) {
            if (r.nextDouble() < 0.20) reward(player, BotaniaItems.create("botania:record_gaia_1"));
            if (killer && BotaniaItems.isAny(player.getInventory().getItemInMainHand(), "botania:elementium_axe")
                    && r.nextDouble() < 0.0769) reward(player, BotaniaItems.create("botania:gaia_head"));
            return;
        }
        if (manager.relicsEnabled()) reward(player, RelicDice.createBoundDice(player));
        if (r.nextDouble() < 0.50) {
            String lotus = r.nextInt(10) < 3 ? "botania:blacker_lotus" : "botania:black_lotus";
            reward(player, BotaniaItems.create(lotus, lotus.endsWith("black_lotus") ? 1 + r.nextInt(3) : 1));
        }
        if (r.nextDouble() < 0.25) reward(player, BotaniaItems.create("botania:overgrowth_seed", 1 + r.nextInt(3)));
        if (r.nextDouble() < 0.90) reward(player, BotaniaItems.create("botania:manasteel_ingot", 16 + r.nextInt(12)));
        if (r.nextDouble() < 0.70) reward(player, BotaniaItems.create("botania:mana_pearl", 8 + r.nextInt(6)));
        if (r.nextDouble() < 0.50) reward(player, BotaniaItems.create("botania:mana_diamond", 4 + r.nextInt(3)));
        if (r.nextDouble() < 0.20) reward(player, BotaniaItems.create("botania:pinkinator"));
        if (r.nextDouble() < 0.44) {
            String disc = switch (r.nextInt(3)) {
                case 0 -> "botania:record_gaia_2";
                case 1 -> "minecraft:music_disc_13";
                default -> "minecraft:music_disc_wait";
            };
            reward(player, BotaniaItems.create(disc));
        }
        String[] wills = {"botania:ancient_will_ahrim", "botania:ancient_will_dharok",
                "botania:ancient_will_guthan", "botania:ancient_will_torag",
                "botania:ancient_will_verac", "botania:ancient_will_karil"};
        reward(player, BotaniaItems.create(wills[r.nextInt(wills.length)]));
        for (int roll = 0, rolls = 1 + r.nextInt(6); roll < rolls; roll++) {
            String[] runes = {"water", "fire", "earth", "air", "spring", "summer", "autumn",
                    "winter", "mana", "lust", "gluttony", "greed", "sloth", "wrath", "envy", "pride"};
            String rune = runes[r.nextInt(runes.length)];
            reward(player, BotaniaItems.create("botania:rune_" + rune, 2 + r.nextInt(3)));
        }
        if (killer && BotaniaItems.isAny(player.getInventory().getItemInMainHand(), "botania:elementium_axe")
                && r.nextDouble() < 0.0769) reward(player, BotaniaItems.create("botania:gaia_head"));
    }

    private void reward(Player player, org.bukkit.inventory.ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return;
        var remaining = player.getInventory().addItem(stack);
        remaining.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
    }

    private Location randomMobPoint() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location at = guardian.getLocation().add(0.5 + random.nextDouble(-3, 3), -1,
                0.5 + random.nextDouble(-3, 3));
        return at;
    }

    private static boolean isLoaded(Location at) {
        return at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }

    void abort() {
        if (ended) return;
        ended = true;
        cleanup();
    }

    private void cleanup() {
        bar.removeAll();
        appearance.close();
        guardian.remove();
        adds.forEach(Entity::remove);
        adds.clear();
        manager.finished(this);
    }
}
