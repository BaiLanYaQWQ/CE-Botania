package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.bailanya.cebotania.relic.DiceGifts;
import net.bailanya.cebotania.relic.HeldRelics;
import net.bailanya.cebotania.relic.RelicDice;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

final class HeldRelicChecks {
    static void run(World world) throws Exception {
        var at = new Location(world, 960.5, world.getMaxHeight() - 30, 960.5);
        for (int dx=-1; dx<=1; dx++) for (int dz=-1; dz<=1; dz++)
            world.getChunkAt((at.getBlockX() >> 4)+dx, (at.getBlockZ() >> 4)+dz);
        var use = java.util.Arrays.stream(PlayerInteractEvent.getHandlerList().getRegisteredListeners())
                .map(org.bukkit.plugin.RegisteredListener::getListener).filter(HeldRelics.class::isInstance)
                .map(HeldRelics.class::cast).findFirst().orElseThrow();
        try (var joined = GaiaGuardianChecks.OnlinePlayer.join(at)) {
            var player = joined.player();
            dice(world);
            fruit(player, use);
            eye(player, use, at);
            key(player, use, at);
        }
    }

    private static void dice(World world) throws Exception {
        var p = TabletChecks.createPlayer(world);
        p.setGameMode(GameMode.SURVIVAL);
        var inventory = p.getInventory();
        // Model a saved character who earned all three rings before the dice pool expanded.
        for (String old : List.of("odin_ring","thor_ring","loki_ring"))
            p.getPersistentDataContainer().set(new NamespacedKey("cebotania", "obtained_" + old), PersistentDataType.BYTE, (byte)1);
        Set<String> obtained = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            inventory.setItemInMainHand(RelicDice.createBoundDice(p));
            // Each fresh listener simulates resetting the transient same-tick guard on server restart.
            new RelicDice().onUse(event(p,null));
            var reward = inventory.getItemInMainHand();
            check(RelicDice.isOwnedBy(reward,p) && obtained.add(BotaniaItems.idOf(reward)), "duplicate or unbound dice reward");
        }
        check(obtained.equals(Set.of(RelicDice.FRUIT,RelicDice.EYE,RelicDice.KEY)), "old three-ring progress lost");
        var savedReward = inventory.getItemInMainHand().clone();
        p.saveData();
        var restored = TabletChecks.createPlayer(world, p.getUniqueId());
        restored.loadData();
        check(savedReward.equals(restored.getInventory().getItemInMainHand())
                && RelicDice.isOwnedBy(restored.getInventory().getItemInMainHand(), restored),
                "saved reward or its binding lost across player reload");
        p = restored;
        inventory = restored.getInventory();
        inventory.setItemInMainHand(RelicDice.createBoundDice(p));
        new RelicDice().onUse(event(p,null));
        check(!BotaniaItems.isAny(inventory.getItemInMainHand(),RelicDice.DICE)
                && java.util.Arrays.stream(inventory.getContents()).anyMatch(s -> BotaniaItems.isAny(s,"botania:life_essence")),
                "completed dice neither spent nor paid out");
        for (int face = 1; face <= 6; face++) {
            var gifts = DiceGifts.roll(face, 0, new Random(143 + face));
            check(BotaniaItems.isAny(gifts.getFirst(),"botania:life_essence"), "missing guaranteed gift " + face);
            if (face == 2) check(gifts.stream().anyMatch(s -> BotaniaItems.isAny(s,"botania:overgrowth_seed")), "seed roll");
            if (face == 6) check(gifts.stream().anyMatch(s -> BotaniaItems.isAny(s,"botania:black_lotus","botania:blacker_lotus")), "lotus roll");
        }
    }

    private static void fruit(Player p, HeldRelics use) {
        var inv = p.getInventory();
        inv.clear();
        inv.setItemInMainHand(BotaniaItems.create(RelicDice.FRUIT));
        p.setFoodLevel(20);
        event(p,null).callEvent();
        check(!p.hasActiveItem(), "fruit started when full");
        p.setFoodLevel(8);
        p.setSaturation(0);
        funds(p,1_000);
        event(p,null).callEvent();
        check(p.hasActiveItem() && p.getActiveItemRemainingTime() == 32, "fruit use duration: active=" + p.hasActiveItem()
                + " remaining=" + p.getActiveItemRemainingTime() + " data=" + inv.getItemInMainHand().getData(DataComponentTypes.CONSUMABLE));
        p.setActiveItemRemainingTime(31);
        use.tick(p);
        check(mana(p)==500 && p.getFoodLevel()==8, "fruit mana per tick");
        p.setActiveItemRemainingTime(30);
        use.tick(p);
        check(mana(p)==0 && p.getFoodLevel()==10 && Math.abs(p.getSaturation()-9.6f)<.001, "fruit nutrition");
        p.setActiveItemRemainingTime(5);
        use.tick(p);
        check(p.getFoodLevel()==10 && p.getActiveItemRemainingTime()==5, "starved fruit extended");
        funds(p,500);
        use.tick(p);
        check(p.getFoodLevel()==12 && p.getActiveItemRemainingTime()==20, "fruit continuous eating");
        p.completeUsingActiveItem();
        check(BotaniaItems.isAny(inv.getItemInMainHand(), RelicDice.FRUIT), "fruit consumed");
        var old = inv.getItemInMainHand().clone();
        old.unsetData(DataComponentTypes.CONSUMABLE);
        old.setData(DataComponentTypes.MAX_STACK_SIZE, 64);
        old.setAmount(2);
        old.editMeta(meta -> meta.customName(net.kyori.adventure.text.Component.text("Das Boot")));
        inv.setItemInMainHand(old);
        event(p,null).callEvent();
        var upgraded = inv.getItemInMainHand();
        check(upgraded.getAmount()==1 && BotaniaItems.isAny(upgraded,RelicDice.FRUIT)
                && upgraded.getData(DataComponentTypes.CONSUMABLE).animation()
                        == io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation.DRINK
                && NamespacedKey.fromString("botania:dasboot").equals(upgraded.getData(DataComponentTypes.ITEM_MODEL))
                && java.util.Arrays.stream(inv.getContents()).filter(s->BotaniaItems.isAny(s,RelicDice.FRUIT))
                        .mapToInt(ItemStack::getAmount).sum()==2, "legacy fruit upgrade lost a copy or its named model");
        p.clearActiveItem();
    }

    private static void eye(Player p, HeldRelics use, Location at) throws Exception {
        var inv = p.getInventory();
        var base = at.clone().add(6,0,0).getBlock();
        base.setType(Material.STONE,false);
        inv.setItemInMainHand(BotaniaItems.create(RelicDice.EYE));
        p.setSneaking(true);
        event(p,base).callEvent();
        p.setSneaking(false);
        var saved = ItemStack.deserializeBytes(inv.getItemInMainHand().serializeAsBytes());
        inv.setItemInMainHand(saved);
        var other = TabletChecks.createPlayer(p.getWorld());
        other.getInventory().setItemInMainHand(saved.clone());
        event(other,null).callEvent();
        check(!other.hasActiveItem(), "another owner used the eye");
        var start = p.getLocation();
        var center = base.getLocation().add(.5,.5,.5);
        int cost = (int)(10 * start.distance(center));
        funds(p,cost-1);
        event(p,null).callEvent();
        check(p.hasActiveItem() && p.getActiveItemRemainingTime()==40, "eye charge duration");
        p.completeUsingActiveItem();
        check(start.distanceSquared(p.getLocation())<.001 && mana(p)==cost-1, "underfunded eye");
        funds(p,cost);
        event(p,null).callEvent();
        p.setActiveItemRemainingTime(1);
        use.tick(p);
        check(start.distanceSquared(p.getLocation())<.001, "early eye teleport");
        p.completeUsingActiveItem();
        check(p.getLocation().distanceSquared(center.clone().add(0,1,0))<.001 && mana(p)==0
                && RelicDice.isOwnedBy(inv.getItemInMainHand(),p), "bound, paid eye teleport");
        var end = Bukkit.getWorlds().stream().filter(w->w.getEnvironment()==World.Environment.THE_END).findFirst().orElseThrow();
        p.teleport(new Location(end,10.5,end.getMaxHeight()-25,10.5));
        var endStart = p.getLocation();
        funds(p, 1000);
        event(p,null).callEvent();
        p.completeUsingActiveItem();
        check(p.getWorld()==end && endStart.distanceSquared(p.getLocation())<.001 && mana(p)==1000, "eye used another world's binding");
        p.teleport(at);
        base.setType(Material.AIR,false);
    }

    private static void key(Player p, HeldRelics use, Location at) throws Exception {
        var inventory = p.getInventory();
        inventory.setItemInMainHand(BotaniaItems.create(RelicDice.KEY));
        funds(p,300);
        event(p,null).callEvent();
        check(p.hasActiveItem(),"key use");
        int duration = p.getActiveItemRemainingTime();
        for (int i=1; i<=3; i++) {
            p.setActiveItemRemainingTime(duration-i);
            use.tick(p);
            use.tickWeapons();
        }
        check(mana(p)==0 && weapons(at).size()==2, "key 150 mana/weapon");
        release(p);
        use.tickWeapons();
        var first = weapons(at).getFirst();
        var waiting = first.getLocation();
        use.tickWeapons();
        check(first.getLocation().distanceSquared(waiting)<.001, "partial array fired while holding key");
        funds(p, 20*150);
        event(p,null).callEvent();
        for (int i=1; i<=19; i++) {
            p.setActiveItemRemainingTime(duration-i);
            use.tick(p);
            use.tickWeapons();
        }
        check(weapons(at).size()==20 && mana(p)==300, "key array did not resume to twenty: displays="
                + weapons(at).size() + " mana=" + mana(p) + " active=" + p.hasActiveItem()
                + " remaining=" + p.getActiveItemRemainingTime() + " used=" + p.getActiveItemUsedTime()
                + " activeId=" + BotaniaItems.idOf(p.getActiveItem()) + " owned=" + RelicDice.isOwnedBy(p.getActiveItem(),p)
                + " hand=" + p.getActiveItemHand() + " health=" + p.getHealth()
                + " funds=" + net.bailanya.cebotania.bauble.BaubleMana.find(p,new BaubleEquipment(),150).available());
        var before = new java.util.HashMap<java.util.UUID,Location>();
        weapons(at).forEach(s -> before.put(s.getUniqueId(), s.getLocation()));
        var victim = at.getWorld().spawn(waiting, org.bukkit.entity.IronGolem.class, mob -> {
            mob.setAI(false);
            mob.setGravity(false);
        });
        var intact = waiting.clone().subtract(0, 2, 0).getBlock();
        intact.setType(Material.GLASS, false);
        try {
            release(p);
            for (int i=0; i<22; i++) use.tickWeapons();
            check(victim.getHealth()<=80 && intact.getType()==Material.GLASS, "key failed to hit or damaged the terrain");
            check(weapons(at).stream().anyMatch(s -> s.getLocation().distanceSquared(before.get(s.getUniqueId()))>.1),
                    "full array did not launch");
            for (int i=0; i<225; i++) use.tickWeapons();
            check(weapons(at).isEmpty(),"key display cleanup");
        } finally {
            victim.remove();
            intact.setType(Material.AIR,false);
        }
        check(BotaniaItems.isAny(inventory.getItemInMainHand(),RelicDice.KEY),"key consumed");
    }

    private static List<ItemDisplay> weapons(Location at) {
        return at.getWorld().getNearbyEntitiesByType(ItemDisplay.class,at,36).stream()
                .filter(d -> NamespacedKey.fromString("botania:babylon_weapon").equals(d.getItemStack().getData(DataComponentTypes.ITEM_MODEL))).toList();
    }

    private static void release(Player p) throws Exception {
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        handle.getClass().getMethod("releaseUsingItem").invoke(handle);
    }

    private static PlayerInteractEvent event(Player p, Block block) {
        return new PlayerInteractEvent(p,block==null?Action.RIGHT_CLICK_AIR:Action.RIGHT_CLICK_BLOCK,
                p.getInventory().getItemInMainHand(),block,block==null?BlockFace.SELF:BlockFace.UP,EquipmentSlot.HAND);
    }

    private static void funds(Player p,int amount) {
        var tablet=BotaniaItems.create("botania:mana_tablet");
        PortableMana.setStored(tablet,amount);
        p.getInventory().setItem(8,tablet);
    }

    private static long mana(Player p) { return PortableMana.stored(p.getInventory().getItem(8)); }
    private static void check(boolean value,String message) { if (!value) throw new IllegalStateException(message); }
}
