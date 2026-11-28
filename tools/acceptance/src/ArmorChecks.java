package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.armor.ArmorEffects;
import net.bailanya.cebotania.armor.BotaniaArmor;
import net.bailanya.cebotania.bauble.AuraRings;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.ManaTablet;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

final class ArmorChecks {
    private static final String[] PARTS = {"helmet", "chestplate", "leggings", "boots"};
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    static void run(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        var gear = new BaubleEquipment();
        var effects = new ArmorEffects(Bukkit.getPluginManager().getPlugin("CeBotania"), gear, new AuraRings(gear));
        verifySet(player, "manasteel", 16, new int[]{2,6,5,2}, 90);
        verifySet(player, "elementium", 18, new int[]{2,6,5,2}, 90);
        verifySet(player, "manaweave", 5, new int[]{1,3,2,1}, 60);
        var inv = player.getInventory();
        var hood = inv.getHelmet();
        inv.setItemInMainHand(hood.clone());
        setMana(player, 18);
        check(TabletChecks.damage(player, 2) == 1 && mana(player) == 0, "hood protection at 18 mana");
        var damaged = hood.clone();
        damaged.setData(DataComponentTypes.DAMAGE, 3);
        inv.setItem(8, damaged);
        setMana(player, 59);
        player.setTicksLived(21);
        effects.tick(player);
        check(inv.getItem(8).getData(DataComponentTypes.DAMAGE) == 3 && mana(player) == 59, "insufficient repair mana");
        setMana(player, 60);
        effects.tick(player);
        check(inv.getItem(8).getData(DataComponentTypes.DAMAGE) == 2 && mana(player) == 0, "hood repair cost");
        inv.setItem(8, null);
        inv.setItemInMainHand(item("tornado_rod"));
        setMana(player, 210);
        var use = new PlayerInteractEvent(player, Action.RIGHT_CLICK_AIR, inv.getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(use);
        effects.tick(player);
        check(mana(player) == 0 && Math.abs(player.getVelocity().getY() - 1.6) < .0001, "skies rod proficiency");
        inv.setItemInMainHand(null);
        verifySet(player, "terrasteel", 34, new int[]{3,8,6,3}, 80);
        setMana(player, 0);
        player.setHealth(8);
        player.setFoodLevel(12);
        player.setTicksLived(79);
        effects.tick(player);
        check(player.getHealth() == 8 && mana(player) == 0, "terrasteel early effect");
        player.setTicksLived(80);
        effects.tick(player);
        check(player.getHealth() == 9 && mana(player) == 10, "terrasteel regeneration and aura");
        inv.setBoots(item("manasteel_boots"));
        effects.tick(player);
        check(BotaniaArmor.toolCost(player, 100) == 100 && mana(player) == 10, "mixed set");
        var legacy = item("terrasteel_helmet").withType(Material.IRON_HELMET);
        legacy.resetData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        legacy.setData(DataComponentTypes.DAMAGE, 7);
        inv.setItem(7, legacy);
        effects.tick(player);
        check(inv.getItem(7).getType() == Material.GOLDEN_HELMET && inv.getItem(7).getData(DataComponentTypes.DAMAGE) == 7,
                "legacy armor migration");
        var infused = testCrafts(player);
        testCombat(player, infused);
    }

    private static void verifySet(Player p, String name, int multiplier, int[] defense, int cost) {
        int[] durability = {11,16,15,13};
        for (int i = 0; i < PARTS.length; i++) {
            var piece = item(name + "_" + PARTS[i]);
            check(piece.getData(DataComponentTypes.MAX_DAMAGE) == multiplier * durability[i], name + " durability " + PARTS[i]);
            check(piece.getData(DataComponentTypes.ENCHANTABLE).value() == (name.equals("terrasteel") ? 26 : 18),
                    name + " enchantability");
            var mods = piece.getData(DataComponentTypes.ATTRIBUTE_MODIFIERS).modifiers();
            var slot = SLOTS[i];
            check(piece.getData(DataComponentTypes.EQUIPPABLE).slot() == slot, name + " equipment slot");
            var attributes = new java.util.HashMap<Attribute, Double>();
            mods.forEach(m -> {
                check(m.modifier().getSlotGroup().test(slot), name + " inactive attribute slot");
                attributes.put(m.attribute(), m.modifier().getAmount());
            });
            check(attributes.getOrDefault(Attribute.ARMOR, -1d) == defense[i], name + " armor " + attributes);
            if (name.equals("terrasteel")) {
                check(attributes.getOrDefault(Attribute.ARMOR_TOUGHNESS, -1d) == 3
                        && Math.abs(attributes.getOrDefault(Attribute.KNOCKBACK_RESISTANCE, -1d) - defense[i] / 20d) < .0001,
                        name + " toughness/knockback");
            }
            p.getInventory().setItem(slot, piece);
        }
        check(BotaniaArmor.toolCost(p, 100) == cost, name + " discount");
    }

    private static ItemStack testCrafts(Player p) {
        var source = item("manasteel_helmet");
        source.setData(DataComponentTypes.DAMAGE, 9);
        var twig = item("livingwood_twig");
        var ingot = item("terrasteel_ingot");
        var helmet = Bukkit.craftItem(new ItemStack[]{twig,item("rune_spring"),twig, ingot,source,ingot, null,ingot,null}, p.getWorld(), p);
        check(BotaniaItems.isAny(helmet, "botania:terrasteel_helmet") && helmet.getData(DataComponentTypes.DAMAGE) == 9, "armor upgrade");
        var ink = item("phantom_ink");
        var hidden = combine(p, helmet, ink);
        check(hidden.getData(DataComponentTypes.EQUIPPABLE).assetId().asString().equals("botania:invisible"), "ink");
        var visible = combine(p, hidden, ink);
        check(visible.getData(DataComponentTypes.EQUIPPABLE).equals(helmet.getData(DataComponentTypes.EQUIPPABLE)), "ink reversal");
        for (var will : new String[]{"ahrim", "torag", "guthan", "dharok", "verac", "karil"}) {
            var ingredient = item("ancient_will_" + will);
            visible = combine(p, visible, ingredient);
            check(BotaniaItems.isAny(visible, "botania:terrasteel_helmet"), "attach " + will);
            check(combine(p, visible, ingredient).isEmpty(), "duplicate " + will);
        }
        check(visible.getData(DataComponentTypes.DAMAGE) == 9, "infusion durability");
        return visible;
    }

    private static void testCombat(Player p, ItemStack infused) throws ReflectiveOperationException {
        p.getInventory().setBoots(item("terrasteel_boots"));
        p.getInventory().setHelmet(infused);
        p.setHealth(10);
        var location = p.getWorld().getSpawnLocation().add(.5, 4, .5);
        location.getChunk().load();
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, location.getX(), location.getY(), location.getZ());
        var target = p.getWorld().spawn(p.getLocation(), org.bukkit.entity.Husk.class, mob -> mob.setAI(false));
        try {
            var base = org.bukkit.event.entity.EntityDamageEvent.DamageModifier.BASE;
            var armor = org.bukkit.event.entity.EntityDamageEvent.DamageModifier.ARMOR;
            var source = org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.PLAYER_ATTACK).withCausingEntity(p).withDirectEntity(p).build();
            var values = new java.util.EnumMap<>(java.util.Map.of(base, 8d, armor, -2d));
            com.google.common.base.Function<Double,Double> zero = damage -> 0d;
            var functions = new java.util.EnumMap<>(java.util.Map.of(base, zero, armor, zero));
            var critical = new org.bukkit.event.entity.EntityDamageByEntityEvent(p, target,
                    org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, values, functions, true);
            Bukkit.getPluginManager().callEvent(critical);
            check(critical.getDamage() == 10 && critical.getDamage(armor) == 0 && p.getHealth() == 12.5, "critical damage and healing");
            for (var effect : new org.bukkit.potion.PotionEffectType[]{org.bukkit.potion.PotionEffectType.WEAKNESS,
                    org.bukkit.potion.PotionEffectType.SLOWNESS, org.bukkit.potion.PotionEffectType.WITHER}) {
                check(target.getPotionEffect(effect) != null && target.getPotionEffect(effect).getAmplifier() == 1, "critical debuff " + effect);
            }
            verifySet(p, "elementium", 18, new int[]{2,6,5,2}, 90);
            var incoming = org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.MOB_ATTACK)
                    .withCausingEntity(target).withDirectEntity(target).build();
            var spawned = new java.util.ArrayList<org.bukkit.entity.Bat>();
            var spawns = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager().registerEvent(org.bukkit.event.entity.CreatureSpawnEvent.class, spawns,
                    org.bukkit.event.EventPriority.MONITOR, (listener, event) -> {
                        if (((org.bukkit.event.entity.CreatureSpawnEvent) event).getEntity() instanceof org.bukkit.entity.Bat bat) spawned.add(bat);
                    }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"), true);
            try {
                for (int i = 0; i < 128; i++) {
                    Bukkit.getPluginManager().callEvent(new org.bukkit.event.entity.EntityDamageByEntityEvent(target, p,
                            org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, incoming, 1));
                    if (!spawned.isEmpty()) {
                        var sprite = spawned.getFirst();
                        check(sprite.getMaxHealth() == 2 && sprite.isInvisible(), "summoned pixie characteristics");
                        var hit = new org.bukkit.event.entity.EntityDamageByEntityEvent(p, sprite,
                                org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 2);
                        Bukkit.getPluginManager().callEvent(hit);
                        check(hit.isCancelled(), "owner hit summoned pixie");
                        sprite.remove();
                        return;
                    }
                }
                throw new IllegalStateException("No pixie summoned after 128 hits");
            } finally {
                org.bukkit.event.HandlerList.unregisterAll(spawns);
            }
        } finally {
            target.remove();
        }
    }

    private static ItemStack combine(Player p, ItemStack a, ItemStack b) {
        return Bukkit.craftItem(new ItemStack[]{a,null,null,null,b,null,null,null,null}, p.getWorld(), p);
    }

    private static ItemStack item(String path) { return BotaniaItems.create("botania:" + path); }
    private static long mana(Player p) { return ManaTablet.stored(p.getInventory().getItem(5)); }
    private static void setMana(Player p, long mana) {
        var tablet = item("mana_tablet");
        ManaTablet.setStored(tablet, mana);
        p.getInventory().setItem(5, tablet);
    }
    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Armor check failed: " + reason);
    }
}
