package net.bailanya.cebotania.relic;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Item displays represent the twelve upstream Babylon weapon sprites on vanilla clients. */
final class KingsKey {
    private static final NamespacedKey DRAWN = new NamespacedKey("cebotania", "babylon_drawn");
    private static final NamespacedKey MODEL = new NamespacedKey("botania", "babylon_weapon");
    private final ArrayList<Weapon> weapons = new ArrayList<>();
    private final BaubleEquipment equipment;

    public KingsKey(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    void begin(Player owner, ItemStack key) {
        // A prior login can leave a partial count on the item after its temporary displays expire.
        if (count(key) < 0 || weapons.stream().noneMatch(w -> w.age == 0 && w.display.isValid()
                && w.owner.equals(owner.getUniqueId()))) setCount(key, 0);
    }

    private static int count(ItemStack key) {
        return key.getPersistentDataContainer().getOrDefault(DRAWN, PersistentDataType.INTEGER, -1);
    }

    private static void setCount(ItemStack key, int count) {
        key.editPersistentDataContainer(data -> data.set(DRAWN, PersistentDataType.INTEGER, count));
    }

    static boolean release(ItemStack key) {
        // A partially drawn array stays in place while the player holds the key.
        return count(key) == 20 && key.editPersistentDataContainer(data -> data.remove(DRAWN));
    }

    void charge(Player player, ItemStack key) {
        int index = count(key);
        if (index < 0 || index >= 20 || player.getActiveItemUsedTime() <= 0) return;
        var funds = BaubleMana.find(player, equipment, 150);
        if (funds.available() < 150) return;
        Location origin = player.getLocation();
        var behind = new Vector(Math.sin(Math.toRadians(origin.getYaw())), 0, -Math.cos(Math.toRadians(origin.getYaw())));
        double angle = (index % 5 - 2) * Math.PI / 4;
        double radius = 5 + index / 5 * 3.5;
        Vector side = new Vector(-behind.getZ(), 0, behind.getX()).multiply(Math.sin(angle) * radius);
        Location at = origin.clone().add(behind.multiply(2)).add(side)
                .add(0, player.getHeight() / 2 + 1.6 + Math.cos(angle) * radius, index / 5 * .1);
        if (!at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        int variety = ThreadLocalRandom.current().nextInt(12);
        var sprite = new ItemStack(Material.PAPER);
        sprite.editMeta(meta -> {
            meta.setItemModel(MODEL);
            var data = meta.getCustomModelDataComponent();
            data.setFloats(java.util.List.of((float) variety));
            meta.setCustomModelDataComponent(data);
        });
        var display = at.getWorld().spawn(at, ItemDisplay.class, entity -> {
            entity.setItemStack(sprite);
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            entity.setRotation(origin.getYaw(), 0);
            entity.setTeleportDuration(1);
            entity.setPersistent(false);
            entity.setInvulnerable(true);
        });
        if (!display.isValid() || !funds.spend(150)) {
            display.remove();
            return;
        }
        setCount(key, index + 1);
        weapons.add(new Weapon(display, player.getUniqueId(), index));
        at.getWorld().playSound(at, "botania:babylon_spawn", 1, 1.5f);
    }

    public void tick() {
        weapons.removeIf(weapon -> !weapon.tick());
    }

    public void close() {
        weapons.forEach(weapon -> weapon.display.remove());
        weapons.clear();
    }

    private static final class Weapon {
        final ItemDisplay display;
        final UUID owner;
        final int delay;
        int age;
        Vector velocity;

        Weapon(ItemDisplay display, UUID owner, int delay) {
            this.display = display;
            this.owner = owner;
            this.delay = delay;
        }

        boolean tick() {
            if (!(display.getWorld().getEntity(owner) instanceof Player player) || player.isDead()
                    || !display.isValid() || age > delay + 200) {
                display.remove();
                return false;
            }
            var inventory = player.getInventory();
            if (age == 0 && (charging(inventory.getItemInMainHand(), player)
                    || charging(inventory.getItemInOffHand(), player))) return true;
            if (age++ < delay) return true;
            Location at = display.getLocation();
            var world = display.getWorld();
            if (velocity == null) {
                var hit = player.rayTraceBlocks(64, FluidCollisionMode.NEVER);
                var target = hit != null && hit.getHitBlock() != null ? hit.getHitBlock().getLocation().add(.5,.5,.5)
                        : player.getLocation().add(player.getEyeLocation().getDirection().multiply(64));
                velocity = target.toVector().subtract(at.toVector());
                if (velocity.lengthSquared() < 1.e-8) velocity = player.getEyeLocation().getDirection();
                velocity.normalize().multiply(2);
                world.playSound(at, "botania:babylon_attack", 1.5f, 1);
            }
            var next = at.clone().add(velocity);
            if (!world.isChunkLoaded(next.getBlockX() >> 4, next.getBlockZ() >> 4)) {
                display.remove();
                return false;
            }
            var blockHit = world.rayTraceBlocks(at, velocity, 2, FluidCollisionMode.NEVER, true);
            if (blockHit != null) next = blockHit.getHitPosition().toLocation(world);
            var area = BoundingBox.of(at, next).expand(2);
            for (var entity : world.getNearbyEntities(area, e -> e instanceof LivingEntity && e != player)) {
                var living = (LivingEntity) entity;
                if (living.getNoDamageTicks() > 0 || living.isDead()) continue;
                living.damage(20, player);
                return impact(player, next);
            }
            if (blockHit != null) return impact(player, next);
            next.setDirection(velocity);
            display.teleport(next);
            world.spawnParticle(Particle.END_ROD, next, 1, 0, 0, 0, 0);
            return true;
        }

        private boolean impact(Player owner, Location at) {
            display.remove();
            at.getWorld().createExplosion(at, 3, false, false, owner);
            return false;
        }

        private static boolean charging(ItemStack item, Player player) {
            return BotaniaItems.isAny(item, RelicDice.KEY) && count(item) >= 0 && RelicDice.isOwnedBy(item, player);
        }
    }
}
