package acceptance;

import com.google.gson.JsonParser;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.armor.ArmorEffects;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.ManaTablet;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class BowChecks {
    private final Player p;
    private final Object handle;
    private final Object listener;
    private int sequence;
    private AbstractArrow arrow;
    private int shots;
    private boolean cancel;

    private BowChecks(World world) throws Exception {
        p = TabletChecks.createPlayer(world);
        p.setGameMode(GameMode.SURVIVAL);
        handle = p.getClass().getMethod("getHandle").invoke(p);
        listener = handle.getClass().getField("connection").get(handle);
        world.getChunkAt(35, 35).load();
        handle.getClass().getMethod("setPos", double.class, double.class, double.class).invoke(handle, 562.5, 180., 562.5);
        SnowflakeChecks.connect(p);
        BeltPendantChecks.clientLoaded(handle);
    }

    static void run(World world) throws Exception {
        var test = new BowChecks(world);
        var probe = new Listener() {};
        Bukkit.getPluginManager().registerEvent(EntityShootBowEvent.class, probe, EventPriority.HIGHEST, (ignored, event) -> {
            var shot = (EntityShootBowEvent) event;
            if (shot.getEntity() == test.p) {
                test.shots++;
                test.arrow = (AbstractArrow) shot.getProjectile();
                if (test.cancel) shot.setCancelled(true);
            }
        }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
        var network = net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance();
        network.addFakePlayer(test.p);
        try {
            test.checkBows();
        } finally {
            network.removeFakePlayer(test.p);
            HandlerList.unregisterAll(probe);
            SnowflakeChecks.disconnect(test.p);
        }
    }

    static void checkModels(Path root) throws Exception {
        var assets = root.resolve("assets/botania");
        for (String id : List.of("livingwood_bow", "crystal_bow")) {
            var path = assets.resolve("items/" + id + ".json");
            var model = JsonParser.parseString(Files.readString(path))
                    .getAsJsonObject().getAsJsonObject("model");
            String prefix = "botania:item/" + id;
            check(NamespacedKey.minecraft("using_item").equals(NamespacedKey.fromString(model.get("property").getAsString()))
                    && model.getAsJsonObject("on_false").get("model").getAsString().equals(prefix), "idle model " + id);
            var pull = model.getAsJsonObject("on_true");
            var entries = pull.getAsJsonArray("entries");
            double[] thresholds = id.equals("crystal_bow") ? new double[]{3.5, 6.5, 8, 9} : new double[]{13, 18};
            check(NamespacedKey.minecraft("use_duration").equals(NamespacedKey.fromString(pull.get("property").getAsString()))
                    && pull.getAsJsonObject("fallback").get("model").getAsString().equals(prefix + "_pulling_1")
                    && entries.size() == thresholds.length, "draw models " + id);
            for (int i = 0; i < thresholds.length; i++) {
                var entry = entries.get(i).getAsJsonObject();
                check(entry.get("threshold").getAsDouble() == thresholds[i]
                        && entry.getAsJsonObject("model").get("model").getAsString().equals(prefix + "_pulling_" + (i + 2)), "draw stage " + i);
            }
            for (int i = 1; i <= thresholds.length + 1; i++) {
                String stage = id + "_pulling_" + i;
                check(Files.exists(assets.resolve("models/item/" + stage + ".json"))
                        && Files.exists(assets.resolve("textures/item/" + stage + ".png")), "missing stage " + stage);
            }
        }
    }

    private void checkBows() throws Exception {
        var inv = p.getInventory();
        var living = BotaniaItems.create("botania:livingwood_bow");
        var crystal = BotaniaItems.create("botania:crystal_bow");
        for (var bow : new ItemStack[]{living, crystal})
            check(bow.getType() == Material.BOW && bow.getData(DataComponentTypes.MAX_DAMAGE) == 500, "bow components");
        for (var bow : new ItemStack[]{living, crystal}) {
            var view = p.openAnvil(p.getLocation(), true);
            var worn = bow.clone();
            worn.setData(DataComponentTypes.DAMAGE, 200);
            view.getTopInventory().setItem(0, worn);
            view.getTopInventory().setItem(1, BotaniaItems.create("botania:livingwood_twig"));
            var repaired = view.getTopInventory().getItem(2);
            check(repaired != null && repaired.getData(DataComponentTypes.DAMAGE) == 75, "twig repair " + BotaniaItems.idOf(bow));
            view.getTopInventory().clear();
            p.closeInventory();
        }
        inv.setItemInMainHand(living);
        check(!draw(), "livingwood without ammunition");
        inv.setItem(12, new ItemStack(Material.ARROW, 4));
        charge(40);
        fire(19);
        check(!arrow.isCritical() && inv.getItem(12).getAmount() == 3 && balance() == 0 && damage() == 0, "livingwood paid shot");
        fire(20);
        check(arrow.isCritical() && inv.getItem(12).getAmount() == 2 && damage() == 1, "livingwood full draw and wear");

        inv.setItemInMainHand(crystal);
        charge(199);
        check(!draw(), "crystal started below cost with arrows");
        charge(200);
        fire(9);
        check(!arrow.isCritical() && inv.getItem(12).getAmount() == 2 && balance() == 0 && damage() == 0
                && arrow.getPickupStatus() == AbstractArrow.PickupStatus.CREATIVE_ONLY, "ordinary arrow retained");
        inv.setItem(12, null);
        charge(200);
        fire(10);
        check(arrow.isCritical() && balance() == 0 && damage() == 0 && arrow.isValid()
                && arrow.getPickupStatus() == AbstractArrow.PickupStatus.CREATIVE_ONLY, "materialized full draw");
        check(!draw(), "empty and no mana");

        inv.setItem(12, new ItemStack(Material.ARROW, 4));
        inv.setItemInOffHand(new ItemStack(Material.SPECTRAL_ARROW, 2));
        charge(200);
        fire(10);
        check(arrow instanceof SpectralArrow && inv.getItemInOffHand().getAmount() == 1 && inv.getItem(12).getAmount() == 4
                && arrow.getPickupStatus() == AbstractArrow.PickupStatus.ALLOWED && balance() == 0, "offhand spectral priority");
        var tipped = new ItemStack(Material.TIPPED_ARROW, 2);
        tipped.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(PotionType.POISON));
        inv.setItemInOffHand(tipped);
        crystal.addUnsafeEnchantment(Enchantment.INFINITY, 1);
        inv.setItemInMainHand(crystal);
        charge(99);
        check(!draw(), "infinity below cost");
        charge(100);
        fire(10);
        check(arrow instanceof org.bukkit.entity.Arrow a && a.getBasePotionType() == PotionType.POISON
                && inv.getItemInOffHand().getAmount() == 1 && balance() == 0, "tipped arrow, Infinity cost");

        charge(100);
        check(draw(), "cancel draw");
        cancel = true;
        release(10);
        cancel = false;
        check(!arrow.isValid() && balance() == 100 && inv.getItemInOffHand().getAmount() == 1, "cancelled shot charged");
        check(draw(), "short draw");
        int before = shots;
        release(1);
        check(shots == before && balance() == 100, "premature release");
        check(draw(), "lost mana draw");
        charge(0);
        release(10);
        check(shots == before + 1 && damage() == 1 && inv.getItemInOffHand().isEmpty(), "lost mana with real arrow");
        charge(100);
        inv.setItem(12, null);
        check(draw(), "lost mana empty draw");
        charge(0);
        before = shots;
        release(10);
        check(shots == before && damage() == 1, "free generated shot after mana vanished");

        var old = living.withType(Material.PAPER);
        old.resetData(DataComponentTypes.MAX_DAMAGE);
        old.editMeta(m -> m.customName(net.kyori.adventure.text.Component.text("legacy")));
        inv.setItem(12, old);
        p.setTicksLived(40);
        charge(80);
        var effects = HandlerList.getRegisteredListeners(Bukkit.getPluginManager().getPlugin("CeBotania")).stream()
                .map(l -> l.getListener()).filter(ArmorEffects.class::isInstance).map(ArmorEffects.class::cast).findFirst().orElseThrow();
        effects.tick(p);
        check(inv.getItem(12).getType() == Material.BOW && inv.getItem(12).getData(DataComponentTypes.MAX_DAMAGE) == 500
                && old.getItemMeta().customName().equals(inv.getItem(12).getItemMeta().customName())
                && damage() == 0 && balance() == 0, "legacy paper bow and 80-mana repair");
    }

    private boolean draw() throws Exception {
        var type = Class.forName("net.minecraft.network.protocol.game.ServerboundUseItemPacket");
        var hand = Class.forName("net.minecraft.world.InteractionHand");
        var packet = type.getConstructor(hand, int.class, float.class, float.class, long.class)
                .newInstance(hand.getField("MAIN_HAND").get(null), ++sequence, p.getYaw(), p.getPitch(), System.currentTimeMillis() + sequence * 100L);
        listener.getClass().getMethod("handleUseItem", type).invoke(listener, packet);
        return p.hasActiveItem();
    }

    private void release(int ticks) throws Exception {
        p.setActiveItemRemainingTime(72000 - ticks);
        handle.getClass().getMethod("releaseUsingItem").invoke(handle);
    }

    private void fire(int ticks) throws Exception {
        int before = shots;
        check(draw(), "draw before " + ticks + "-tick shot " + sequence);
        release(ticks);
        check(shots == before + 1 && arrow.isValid(), "expected one spawned projectile at shot " + sequence);
    }

    private void charge(int mana) {
        var tablet = BotaniaItems.create("botania:mana_tablet");
        ManaTablet.setStored(tablet, mana);
        p.getInventory().setItem(10, tablet);
    }

    private long balance() { return ManaTablet.stored(p.getInventory().getItem(10)); }
    private int damage() { return p.getInventory().getItemInMainHand().getDataOrDefault(DataComponentTypes.DAMAGE, 0); }
    private static void check(boolean pass, String reason) {
        if (!pass) throw new IllegalStateException("Bow acceptance: " + reason);
    }
}
