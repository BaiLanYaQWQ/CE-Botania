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

final class FlowerParticleChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Flower particles: " + message);
    }

    static void run(JavaPlugin plugin, Location site) {
        var center = site.clone().toCenterLocation();
        var ground = site.getBlock().getRelative(0, -1, 0);
        var fuel = site.getBlock().getRelative(1, 0, 0);
        ground.setType(Material.DIRT);
        for (String id : List.of("endoflame", "hydroangeas", "thermalily", "kekimurus", "spectrolus")) {
            var flower = place(site, id, FlowerController.class);
            boolean water = id.equals("hydroangeas"), lava = id.equals("thermalily");
            int interval = flower.type().intervalTicks;
            ticks(flower, interval);
            check(flower.mana() == 0 && sprites(center).isEmpty(), "idle " + id);
            switch (id) {
                case "endoflame" -> site.getWorld().dropItem(center, ItemStack.of(Material.COAL));
                case "hydroangeas" -> fuel.setType(Material.WATER, false);
                case "thermalily" -> fuel.setType(Material.LAVA, false);
                case "kekimurus" -> fuel.setType(Material.CAKE, false);
                case "spectrolus" -> fuel.setType(Material.RED_WOOL, false);
            }
            ticks(flower, interval + (lava || id.equals("endoflame") ? 1 : 0));
            check(flower.mana() == flower.type().manaPerAction && sprites(center).size() == 1,
                    "work " + id + " mana=" + flower.mana() + " sprites=" + sprites(center).size());
            var sprite = sprites(center).getFirst();
            int color = switch (id) {
                case "endoflame" -> 0x785000;
                case "hydroangeas" -> 0x0D0DB3;
                case "thermalily" -> 0xB30D0D;
                case "spectrolus" -> org.bukkit.DyeColor.RED.getColor().asRGB();
                default -> 0x935D28;
            };
            check(!sprite.isPersistent() && sprite.text().color().value() == color
                    && ((TextComponent) sprite.text()).content().equals(water || lava ? "\uE000" : "\uE001"),
                    "sprite " + id + " " + sprite.text());
            fuel.setType(Material.AIR, false);
            if (!water && !lava) {
                ticks(flower, 12);
                check(sprites(center).size() == 1 && ((TextComponent) sprite.text()).content().equals("\uE004"), "frame 4 " + id);
            }
            if (water) {
                flower.drain(flower.mana());
                ticks(flower, 8);
                check(!sprite.isValid() && sprites(center).isEmpty(), "fluid tail expiry");
            }
            CraftEngineBlocks.remove(site.getBlock(), false);
            check(sprites(center).isEmpty(), "orphan " + id);
        }
        ground.setType(Material.AIR);
        plugin.getLogger().info("CE_ACCEPT FLOWER_FX idle=0 fire,water,lava,cake,wool sparkle=4 wisp=8 cleanup=ok");
    }

    private static List<TextDisplay> sprites(Location center) {
        return List.copyOf(center.getWorld().getNearbyEntitiesByType(TextDisplay.class, center, 1.2));
    }
}
