package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.FlugelTiara;
import net.bailanya.cebotania.bauble.Spectator;
import net.bailanya.cebotania.bauble.ThirdEye;
import net.bailanya.cebotania.bauble.TinyPlanet;
import net.bailanya.cebotania.block.ManaBursts;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.SpreaderController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.kyori.adventure.bossbar.BossBar;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

final class WornAccessoryChecks {
    static String run(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        BeltPendantChecks.clientLoaded(handle);
        var site = new Location(world, 1190.5, 180, 1190.5);
        site.getChunk().load();
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, site.getX(), site.getY(), site.getZ());
        var gear = new BaubleEquipment();
        flight(player, gear);
        sight(player, gear, site);
        orbit(player, gear, site.clone().add(0, 6, 0));
        return "tiara=mana35,threshold120,eye105,ownership,persisted,hud10,dash,clear third_eye=range24,mana2,glow12"
                + " itemfinder=hand,item,chest_sweep tiny_planet=orbit_delivers,genuine_mana";
    }

    private static void flight(Player player, BaubleEquipment gear) {
        var tiara = new FlugelTiara(gear);
        var crown = BotaniaItems.create("botania:flight_tiara");
        gear.set(player, 4, crown);
        tiara.tick(player);
        check(!player.getAllowFlight(), "crown without mana");
        charge(player, 35);
        tiara.tick(player);
        check(player.getAllowFlight() && mana(player) == 35, "crown permission consumed mana");
        player.setFlying(true);
        tiara.tick(player);
        check(player.isFlying() && mana(player) == 0, "paid crown tick");
        var timeKey = new NamespacedKey("cebotania", "tiara_time");
        var worn = gear.get(player, 4);
        var flightBar = player.activeBossBars().iterator().next();
        check(flightBar.overlay() == BossBar.Overlay.NOTCHED_10
                && flightBar.progress() == 1199 / 1200f, "flight HUD did not track the current tick");
        check(worn.getPersistentDataContainer().get(timeKey, PersistentDataType.INTEGER) == 1199, "worn crown time");
        tiara.tick(player);
        check(!player.isFlying() && !player.getAllowFlight(), "empty crown flight persisted");
        gear.set(player, 4, null);
        tiara.tick(player);
        worn.editPersistentDataContainer(data -> data.set(timeKey, PersistentDataType.INTEGER, 120));
        gear.set(player, 4, worn);
        charge(player, 105);
        tiara.tick(player);
        check(!player.getAllowFlight(), "crown restarted at 120 ticks");
        player.getInventory().setItem(8, BotaniaItems.create("botania:flugel_eye"));
        worn.editPersistentDataContainer(data -> data.set(timeKey, PersistentDataType.INTEGER, 0));
        gear.set(player, 4, worn);
        player.setTicksLived(3);
        tiara.tick(player);
        check(player.getAllowFlight(), "Flugel eye at zero time");
        player.setFlying(true);
        tiara.tick(player);
        check(mana(player) == 0, "crown exhausted flight mana cost");
        gear.set(player, 4, null);
        tiara.tick(player);
        check(!player.getAllowFlight(), "crown flight after removing");
        player.setAllowFlight(true);
        gear.set(player, 4, crown);
        tiara.tick(player);
        tiara.clear(player);
        check(player.getAllowFlight(), "existing flight permission was revoked");
        gear.set(player, 4, null);
        player.setAllowFlight(false);
        player.getInventory().clear();

        var dashKey = new NamespacedKey("cebotania", "tiara_dash");
        crown.editPersistentDataContainer(data -> data.set(dashKey, PersistentDataType.INTEGER, 80));
        gear.set(player, 4, crown);
        charge(player, 70);
        tiara.tick(player);
        player.setFlying(true);
        tiara.tick(player);
        var airborne = new ArrayList<BossBar>();
        player.activeBossBars().forEach(airborne::add);
        check(airborne.size() == 2
                && airborne.stream().anyMatch(bar -> bar.overlay() == BossBar.Overlay.NOTCHED_10)
                && airborne.stream().anyMatch(bar -> bar.overlay() == BossBar.Overlay.PROGRESS && bar.progress() == 78 / 80f),
                "dash HUD while flying: " + airborne);
        player.setFlying(false);
        tiara.tick(player);
        var bars = player.activeBossBars().iterator();
        check(bars.next().overlay() == BossBar.Overlay.NOTCHED_10 && !bars.hasNext(), "dash HUD after landing");
        gear.set(player, 4, null);
        tiara.tick(player);
        check(!player.activeBossBars().iterator().hasNext(), "flight HUD after removal");
        player.getInventory().clear();
    }

    private static void sight(Player player, BaubleEquipment gear, Location site) {
        var world = site.getWorld();
        var near = world.spawn(site.clone().add(2, 0, 0), Zombie.class);
        var far = world.spawn(site.clone().add(25, 0, 0), Zombie.class);
        var chestBlock = site.clone().add(3, 0, 0).getBlock();
        chestBlock.setType(Material.CHEST, false);
        var diamond = ItemStack.of(Material.DIAMOND);
        ((Chest) chestBlock.getState()).getBlockInventory().setItem(0, diamond);
        var drop = world.dropItem(site.clone().add(1, 0, 0), diamond);
        try {
            gear.set(player, 6, BotaniaItems.create("botania:third_eye"));
            charge(player, 1);
            ThirdEye.tick(player, gear);
            check(!near.hasPotionEffect(PotionEffectType.GLOWING) && mana(player) == 1, "poor third eye");
            charge(player, 4);
            ThirdEye.tick(player, gear);
            var glow = near.getPotionEffect(PotionEffectType.GLOWING);
            check(glow != null && glow.getDuration() == 12 && mana(player) == 2
                    && !far.hasPotionEffect(PotionEffectType.GLOWING), "third eye range, cost or effect");
            ThirdEye.tick(player, gear);
            check(mana(player) == 2, "third eye overspent on active glow");
            gear.set(player, 6, null);
            near.removePotionEffect(PotionEffectType.GLOWING);
            ThirdEye.tick(player, gear);
            check(!near.hasPotionEffect(PotionEffectType.GLOWING), "unequipped third eye");
            gear.set(player, 5, BotaniaItems.create("botania:itemfinder"));
            player.getInventory().setItemInMainHand(diamond);
            var matches = Spectator.scan(player, gear);
            check(matches.contains(chestBlock.getLocation().add(.5, .5, .5))
                    && matches.contains(drop.getLocation().add(0, drop.getHeight() / 2, 0)),
                    "itemfinder missed matching container or dropped item");
            player.getInventory().clear();
            check(Spectator.scan(player, gear).isEmpty(), "empty-handed itemfinder");
            player.setSneaking(true);
            check(Spectator.scan(player, gear).contains(drop.getLocation().add(0, drop.getHeight() / 2, 0)),
                    "sneaking itemfinder missed drop");
            player.setSneaking(false);
            Spectator.tick(player, gear);
            gear.set(player, 5, null);
        } finally {
            near.remove();
            far.remove();
            drop.remove();
            chestBlock.setType(Material.AIR, false);
            player.getInventory().clear();
        }
    }

    private static void orbit(Player player, BaubleEquipment gear, Location start) {
        check(!TinyPlanet.wornBy(player, gear), "unworn tiny planet");
        gear.set(player, 7, BotaniaItems.create("botania:tiny_planet"));
        check(TinyPlanet.wornBy(player, gear), "equipped tiny planet");
        var world = start.getWorld();
        var planet = start.clone().add(.2, 0, 2);
        var receiver = planet.clone().add(1.5, 0, 0);
        check(CraftEngineBlocks.place(receiver, Key.of("botania:mana_pool"), false), "orbit receiver");
        try {
            var source = new BlockPos(start.getBlockX(), start.getBlockY(), start.getBlockZ());
            var pos = new BlockPos(receiver.getBlockX(), receiver.getBlockY(), receiver.getBlockZ());
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var pool = storage.getBlockEntityAtIfLoaded(pos).controller.get(ManaPoolController.class, 0);
            var bursts = new ManaBursts();
            check(bursts.launch(start.clone(), source, new Vector(0, 0, -1), SpreaderController.Variant.MANA, 160),
                    "failed to launch mana burst");
            check(!bursts.launch(start.clone(), source, new Vector(0, 0, -1), SpreaderController.Variant.MANA, 160),
                    "spreader launched while another burst was in flight");
            check(pool.mana() == 0, "orbit credited before travelling");
            bursts.tick(List.of(planet));
            check(pool.mana() == 160, "orbit did not steer actual mana into off-axis receiver");
        } finally {
            CraftEngineBlocks.remove(receiver.getBlock());
            gear.set(player, 7, null);
        }
    }

    private static void charge(Player player, int mana) {
        var tablet = BotaniaItems.create("botania:mana_tablet");
        check(PortableMana.setStored(tablet, mana), "test tablet charge");
        player.getInventory().setItemInOffHand(tablet);
    }

    private static long mana(Player player) {
        return PortableMana.stored(player.getInventory().getItemInOffHand());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
