package acceptance;

import net.bailanya.cebotania.block.FlowerController;
import net.kyori.adventure.text.TextComponent;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

import static acceptance.DeviceChecks.place;
import static acceptance.DeviceChecks.ticks;

/** 同步检查不依赖世界时间的两种花；火红莲和水绣球的粒子在真实刻由专用探针检查。 */
final class FlowerParticleChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Flower particles: " + message);
    }

    static void run(JavaPlugin plugin, Location site) {
        var center = site.clone().toCenterLocation();
        var ground = site.getBlock().getRelative(0, -1, 0);
        var fuel = site.getBlock().getRelative(1, 0, 0);
        ground.setType(Material.DIRT);
        for (String id : List.of("thermalily", "spectrolus")) {
            var flower = place(site, id, FlowerController.class);
            ticks(flower, 5);
            check(flower.mana() == 0 && sprites(center).isEmpty(), "idle " + id);
            switch (id) {
                case "thermalily" -> fuel.setType(Material.LAVA, false);
                case "spectrolus" -> site.getWorld().dropItem(center, ItemStack.of(
                        Material.valueOf(flower.nextWool(site.getWorld()).name() + "_WOOL"))).setTicksLived(20);
            }
            boolean produced = false;
            for (int i = 0; i < 30 && !produced; i++) {
                flower.serverTick();
                produced = flower.mana() > 0;
            }
            check(produced && sprites(center).size() == 1,
                    "work " + id + " mana=" + flower.mana() + " sprites=" + sprites(center).size());
            var sprite = sprites(center).getFirst();
            int color = switch (id) {
                case "thermalily" -> 0xB30D0D;
                case "spectrolus" -> flower.nextWool(site.getWorld()).getColor().asRGB();
                default -> throw new IllegalStateException(id);
            };
            boolean fluid = id.equals("thermalily");
            check(!sprite.isPersistent() && sprite.text().color().value() == color
                    && ((TextComponent) sprite.text()).content().equals(fluid ? "\uE000" : "\uE001"),
                    "sprite " + id + " " + sprite.text());
            fuel.setType(Material.AIR, false);
            if (!fluid) {
                ticks(flower, 12);
                check(sprites(center).size() == 1 && ((TextComponent) sprite.text()).content().equals("\uE004"), "frame 4 " + id);
            }
            CraftEngineBlocks.remove(site.getBlock(), false);
            check(sprites(center).isEmpty(), "orphan " + id);
        }
        ground.setType(Material.AIR);
        plugin.getLogger().info("CE_ACCEPT FLOWER_FX idle=0 lava,wool sparkle=4 wisp cleanup=ok");
    }

    private static List<TextDisplay> sprites(Location center) {
        return List.copyOf(center.getWorld().getNearbyEntitiesByType(TextDisplay.class, center, 1.2));
    }
}
