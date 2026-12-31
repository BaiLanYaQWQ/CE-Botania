package acceptance;

import net.bailanya.cebotania.block.ApothecaryController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

final class ApothecaryChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Apothecary: " + message);
    }

    static void verifyUpgrade(JavaPlugin plugin, Location at) {
        for (int i = 0; i < 2; i++) {
            var site = at.clone().add(i * 2, 0, 0);
            var table = ApothecaryController.at(site.getBlock());
            check(site.getBlock().isEmpty() && table != null && table.hasWater() == (i == 1), "legacy state " + i);
            check(table.items().equals(i == 0 ? List.of() : List.of("botania:white_petal", "botania:red_petal")),
                    "legacy ingredients " + table.items());
            long count = site.getWorld().getNearbyEntities(site.clone().toCenterLocation(), .4, .8, .4)
                    .stream().filter(CraftEngineFurniture::isFurniture).count();
            check(count == 1, "legacy duplicate furniture " + count);
        }
        plugin.getLogger().info("CE_ACCEPT APOTHECARY_SAVE dry=1 wet=1 petals=white,red");
    }

    static void run(JavaPlugin plugin, BukkitServerPlayer ce, Location site) {
        var player = ce.platformPlayer();
        player.setSneaking(false);
        var world = site.getWorld();
        var support = site.getBlock().getRelative(0, -1, 0);
        support.setType(Material.STONE);
        var center = site.clone().toCenterLocation();
        var hit = new BlockHitResult(new Vec3d(center.x(), site.y(), center.z()), Direction.UP,
                new BlockPos(support.getX(), support.getY(), support.getZ()), false);
        var inv = player.getInventory();
        inv.clear();
        inv.setItemInMainHand(BotaniaItems.create("botania:apothecary_default"));
        var ctx = new UseOnContext(BukkitAdaptor.adapt(world), ce, InteractionHand.MAIN_HAND,
                BukkitAdaptor.adapt(inv.getItemInMainHand()), hit);
        check(CraftEngineItems.byId("botania:apothecary_default").behavior().useOnBlock(ctx).success(), "placement");
        var table = ApothecaryController.at(site.getBlock());
        check(table != null && site.getBlock().isEmpty() && inv.getItemInMainHand().isEmpty(), "not furniture");
        var furniture = (BukkitFurniture) table.furniture();
        check(!table.hasWater() && furniture.elements().size() == 1, "dry model");
        var box = furniture.hitboxes().getFirst().part(0).aabb();
        check(Math.abs(box.minX - center.x() + .375) < .001 && Math.abs(box.maxZ - center.z() - .375) < .001
                && Math.abs(box.minY - site.y()) < .001 && Math.abs(box.maxY - site.y() - 1) < .005, "bounds " + box);
        support.setType(Material.AIR);
        check(ApothecaryController.at(site.getBlock()) == table, "support loss");
        click(player, furniture, BotaniaItems.create("botania:white_petal"));
        check(table.items().isEmpty() && BotaniaItems.isAny(inv.getItemInMainHand(), "botania:white_petal"), "dry input");
        click(player, furniture, new ItemStack(Material.WATER_BUCKET));
        check(table.hasWater() && inv.getItemInMainHand().getType() == Material.BUCKET && furniture.elements().size() == 1,
                "fill or bucket");
        click(player, furniture, new ItemStack(Material.WATER_BUCKET));
        check(inv.getItemInMainHand().getType() == Material.WATER_BUCKET, "duplicate water");
        click(player, furniture, new ItemStack(Material.DIAMOND_PICKAXE));
        check(table.items().isEmpty() && inv.getItemInMainHand().getType() == Material.DIAMOND_PICKAXE, "foreign item consumed");
        click(player, furniture, BotaniaItems.create("botania:red_petal", 2));
        check(inv.getItemInMainHand().getAmount() == 1 && table.items().size() == 1, "input count");
        player.setSneaking(true);
        click(player, furniture, ItemStack.empty());
        check(table.items().isEmpty() && inv.containsAtLeast(BotaniaItems.create("botania:red_petal"), 1), "withdraw");
        player.setSneaking(false);
        for (int i = 0; i < 4; i++) click(player, furniture, BotaniaItems.create("botania:white_petal"));
        check(table.items().size() == 4, "petal count");
        click(player, furniture, new ItemStack(Material.WHEAT_SEEDS));
        check(!table.hasWater() && table.items().isEmpty() && table == ApothecaryController.at(site.getBlock()),
                "reset after crafting");
        var items = world.getNearbyEntitiesByType(Item.class, center, 1.2);
        check(items.size() == 1 && BotaniaItems.isAny(items.iterator().next().getItemStack(), "botania:pure_daisy"), "recipe");
        items.forEach(Item::remove);
        CraftEngineFurniture.remove(furniture, true, true);
        items = world.getNearbyEntitiesByType(Item.class, center, 1.2);
        check(items.size() == 1 && BotaniaItems.isAny(items.iterator().next().getItemStack(), "botania:apothecary_default")
                && ApothecaryController.at(site.getBlock()) == null, "remove " + items + " table=" + ApothecaryController.at(site.getBlock()));
        items.forEach(Item::remove);
        inv.clear();
        plugin.getLogger().info("CE_ACCEPT APOTHECARY_FURNITURE bounds=" + box + " dry,wet,dry bucket=1 withdraw=1 recipe=pure_daisy drop=1");
    }

    private static void click(Player player, BukkitFurniture furniture, ItemStack stack) {
        player.getInventory().setItemInMainHand(stack);
        var event = new FurnitureInteractEvent(player, furniture, InteractionHand.MAIN_HAND,
                furniture.location().clone().add(0, .85, 0), furniture.hitboxes().getFirst());
        event.callEvent();
        check(event.isCancelled(), "unhandled " + stack);
    }
}
