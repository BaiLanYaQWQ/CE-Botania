package net.bailanya.cebotania.armor;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.bauble.AuraRings;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.listener.ElementiumTools;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.concurrent.ThreadLocalRandom;

public final class ArmorEffects implements Listener, Runnable {
    private final Plugin plugin;
    private final BaubleEquipment equipment;
    private final AuraRings aura;
    private final java.util.Map<org.bukkit.entity.Bat, Player> pixies = new java.util.HashMap<>();

    public ArmorEffects(Plugin plugin, BaubleEquipment equipment, AuraRings aura) {
        this.plugin = plugin;
        this.equipment = equipment;
        this.aura = aura;
    }

    @Override
    public void run() {
        Bukkit.getOnlinePlayers().forEach(this::tick);
    }

    public void tick(Player player) {
        if (player.isDead()) return;
        ElementiumTools.tickShears(player);
        var inv = player.getInventory();
        int age = player.getTicksLived();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            var stack = inv.getItem(slot);
            if (stack == null) continue;
            if (stack.getType() == org.bukkit.Material.PAPER) {
                SkiesRod.tick(player, stack, slot);
                if (age % 20 == 0 && BotaniaItems.isAny(stack, "botania:livingwood_bow", "botania:crystal_bow")) {
                    var updated = stack.withType(org.bukkit.Material.BOW);
                    updated.copyDataFrom(BotaniaItems.create(BotaniaItems.idOf(stack)), type -> type == DataComponentTypes.MAX_DAMAGE);
                    inv.setItem(slot, updated);
                    stack = updated;
                }
            }
            if (stack.getType().getMaxDurability() == 0) continue;
            if (age % 20 == 0 && stack.getType() == org.bukkit.Material.IRON_PICKAXE
                    && net.bailanya.cebotania.listener.TorchPickaxe.refresh(stack)) inv.setItem(slot, stack);
            if (age % 20 == 0 && ElementiumTools.refresh(stack)) inv.setItem(slot, stack);
            if (age % 20 == 0 && stack.getType().getEquipmentSlot().isArmor()) {
                var updated = ArmorUpgrade.refresh(stack);
                if (updated != stack) {
                    stack = updated;
                    inv.setItem(slot, stack);
                }
            }
            int damage = stack.getDataOrDefault(DataComponentTypes.DAMAGE, 0);
            if (damage == 0) continue;
            String id = BotaniaItems.idOf(stack);
            int repair = switch (id) {
                case "botania:livingwood_bow", "botania:crystal_bow" -> BotaniaArmor.toolCost(player, 80);
                case "botania:glass_pickaxe" -> BotaniaArmor.toolCost(player, 120);
                case ElementiumTools.AXE, ElementiumTools.SHOVEL, ElementiumTools.SHEARS ->
                        BotaniaArmor.toolCost(player, 2 * ElementiumTools.wearCost(id));
                default -> BotaniaArmor.of(id) == null ? 0 : 2 * BotaniaArmor.manaPerDamage(id);
            };
            if (repair > 0 && BaubleMana.request(player, equipment, repair, true)) {
                stack.setData(DataComponentTypes.DAMAGE, damage - 1);
                inv.setItem(slot, stack);
            }
        }
        if (age % 10 != 0 || BotaniaArmor.fullSet(player) != BotaniaArmor.TERRASTEEL) return;
        if (age % 80 == 0 && player.getFoodLevel() > 0 && player.getFoodLevel() < 18
                && player.getHealth() < player.getMaxHealth()) {
            player.heal(1);
        }
        aura.chargeFirst(player, 10);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player wearer)
                || !(event.getDamageSource().getCausingEntity() instanceof LivingEntity attacker)
                || attacker == wearer) return;
        if (ThreadLocalRandom.current().nextDouble() >= pixieChance(wearer)) return;
        boolean sword = BotaniaItems.isAny(wearer.getInventory().getItemInMainHand(), "botania:elementium_sword");
        boolean eitherSword = sword || BotaniaItems.isAny(wearer.getInventory().getItemInOffHand(), "botania:elementium_sword");
        sendPixie(wearer, attacker, eitherSword ? 6 : 4, BotaniaArmor.fullSet(wearer) == BotaniaArmor.ELEMENTIUM);
    }

    public double pixieChance(Player wearer) {
        var armor = BotaniaArmor.ELEMENTIUM;
        int percent = 0;
        if (armor.wears(wearer, EquipmentSlot.HEAD)) percent += 11;
        if (armor.wears(wearer, EquipmentSlot.CHEST)) percent += 17;
        if (armor.wears(wearer, EquipmentSlot.LEGS)) percent += 15;
        if (armor.wears(wearer, EquipmentSlot.FEET)) percent += 9;
        if (BotaniaItems.isAny(wearer.getInventory().getItemInMainHand(), "botania:elementium_sword")) percent += 5;
        for (int slot = 0; slot < 2; slot++) {
            if (BaubleEquipment.PIXIE_RING.equals(equipment.equippedId(wearer, slot))) percent += 25;
        }
        return Math.min(100, percent) / 100.0;
    }

    @EventHandler(ignoreCancelled = true)
    public void onPixieHit(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof org.bukkit.entity.Bat bat
                && pixies.containsKey(bat) && event.getDamageSource().getCausingEntity() == pixies.get(bat)) {
            event.setCancelled(true);
        }
    }

    public void clearPixies() {
        pixies.keySet().forEach(org.bukkit.entity.Bat::remove);
        pixies.clear();
    }

    private void sendPixie(Player wearer, LivingEntity target, int damage, boolean debuff) {
        Location start = wearer.getLocation().add(0, 2, 0);
        var sprite = start.getWorld().spawn(start, org.bukkit.entity.Bat.class, bat -> {
            bat.setAI(false);
            bat.setAwake(true);
            bat.setGravity(false);
            bat.setSilent(true);
            bat.setInvisible(true);
            bat.setPersistent(false);
            bat.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).setBaseValue(2);
            bat.setHealth(2);
        });
        pixies.put(sprite, wearer);
        new BukkitRunnable() {
            final Location pos = start;
            int age;

            @Override
            public void run() {
                if (++age > 200 || !sprite.isValid() || !wearer.isValid() || !target.isValid() || target.isDead()
                        || target.getWorld() != pos.getWorld() || wearer.getWorld() != pos.getWorld()) {
                    finish();
                    return;
                }
                var delta = target.getLocation().add(target.getWidth()/2, target.getHeight()/2,
                        target.getWidth()/2).toVector().subtract(pos.toVector());
                double distanceSquared = delta.lengthSquared();
                pos.getWorld().spawnParticle(Particle.DUST, pos, 4, .1, .1, .1, 0,
                        new Particle.DustOptions(Color.fromRGB(255, 64, 230), .55f));
                if (distanceSquared >= 1) {
                    pos.add(delta.multiply(.45 / distanceSquared));
                    sprite.teleport(pos);
                    return;
                }
                target.damage(damage, wearer);
                if (debuff && !(target instanceof Player)) {
                    PotionEffectType effect = switch (ThreadLocalRandom.current().nextInt(4)) {
                        case 0 -> PotionEffectType.BLINDNESS;
                        case 1 -> PotionEffectType.WITHER;
                        case 2 -> PotionEffectType.SLOWNESS;
                        default -> PotionEffectType.WEAKNESS;
                    };
                    target.addPotionEffect(new PotionEffect(effect, effect == PotionEffectType.WITHER ? 50 : 40, 0));
                }
                finish();
            }

            private void finish() {
                pixies.remove(sprite);
                sprite.remove();
                cancel();
            }
        }.runTaskTimer(plugin, 1, 1);
    }
}
