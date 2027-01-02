package acceptance;

import net.bailanya.cebotania.block.ApothecaryController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.bailanya.cebotania.block.LegacyFurniture;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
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
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.BoundingBox;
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
            check(CraftEngineBlocks.isCustomBlock(site.getBlock()) && table != null && table.hasWater() == (i == 1), "legacy state " + i);
            check(table.items().equals(i == 0 ? List.of() : List.of("botania:white_petal", "botania:red_petal")),
                    "legacy ingredients " + table.items());
            long count = site.getWorld().getNearbyEntities(site.clone().toCenterLocation(), .4, .8, .4)
                    .stream().filter(CraftEngineFurniture::isFurniture).count();
            check(count == 0, "legacy duplicate furniture " + count);
            checkModel(site, table);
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
        check(table != null && CraftEngineBlocks.isCustomBlock(site.getBlock()) && inv.getItemInMainHand().isEmpty(), "花药台方块放置");
        check(!table.hasWater(), "花药台初始水位");
        checkModel(site, table);
        var box = site.getBlock().getCollisionShape().getBoundingBoxes().stream().map(BoundingBox::clone)
                .reduce((a, b) -> a.union(b)).orElseThrow();
        check(box.equals(new BoundingBox(.125, 0, .125, .875, 1, .875)), "花药台碰撞范围 " + box);
        support.setType(Material.AIR);
        check(ApothecaryController.at(site.getBlock()) == table, "support loss");
        BreweryChecks.click(ce, site, BotaniaItems.create("botania:white_petal"));
        check(table.items().isEmpty() && BotaniaItems.isAny(inv.getItemInMainHand(), "botania:white_petal"), "dry input");
        BreweryChecks.click(ce, site, new ItemStack(Material.WATER_BUCKET));
        check(table.hasWater() && inv.getItemInMainHand().getType() == Material.BUCKET,
                "fill or bucket");
        checkModel(site, table);
        BreweryChecks.click(ce, site, new ItemStack(Material.WATER_BUCKET));
        check(inv.getItemInMainHand().getType() == Material.WATER_BUCKET, "duplicate water");
        BreweryChecks.click(ce, site, new ItemStack(Material.DIAMOND_PICKAXE));
        check(table.items().isEmpty() && inv.getItemInMainHand().getType() == Material.DIAMOND_PICKAXE, "foreign item consumed");
        BreweryChecks.click(ce, site, BotaniaItems.create("botania:red_petal", 2));
        check(inv.getItemInMainHand().getAmount() == 1 && table.items().size() == 1, "input count");
        player.setSneaking(true);
        BreweryChecks.click(ce, site, ItemStack.empty());
        check(table.items().isEmpty() && inv.containsAtLeast(BotaniaItems.create("botania:red_petal"), 1), "withdraw");
        player.setSneaking(false);
        for (int i = 0; i < 4; i++) BreweryChecks.click(ce, site, BotaniaItems.create("botania:white_petal"));
        check(table.items().size() == 4, "petal count");
        BreweryChecks.click(ce, site, new ItemStack(Material.WHEAT_SEEDS));
        check(!table.hasWater() && table.items().isEmpty() && table == ApothecaryController.at(site.getBlock()),
                "reset after crafting");
        var items = world.getNearbyEntitiesByType(Item.class, center, 1.2);
        check(items.size() == 1 && BotaniaItems.isAny(items.iterator().next().getItemStack(), "botania:pure_daisy"), "recipe");
        items.forEach(Item::remove);
        checkModel(site, table);
        inv.setItemInMainHand(BotaniaItems.create("botania:manasteel_pick"));
        check(player.breakBlock(site.getBlock()), "魔力钢镐拆除花药台");
        check(world.getNearbyEntitiesByType(ItemDisplay.class, center, 1).isEmpty(), "花药台展示未清理");
        items = world.getNearbyEntitiesByType(Item.class, center, 1.2);
        check(items.size() == 1 && BotaniaItems.isAny(items.iterator().next().getItemStack(), "botania:apothecary_default")
                && ApothecaryController.at(site.getBlock()) == null, "remove " + items + " table=" + ApothecaryController.at(site.getBlock()));
        items.forEach(Item::remove);
        inv.clear();
        migrateFurniture(site);
        plugin.getLogger().info("CE_ACCEPT APOTHECARY_BLOCK bounds=" + box + " dry,wet,dry bucket=1 withdraw=1 recipe=pure_daisy drop=1");
    }

    private static void checkModel(Location site, ApothecaryController table) {
        table.serverTick();
        var models = site.getWorld().getNearbyEntitiesByType(ItemDisplay.class, site.clone().toCenterLocation(), .45);
        String id = "botania:render/apothecary_default" + (table.hasWater() ? "_water" : "");
        check(models.size() == 1 && BotaniaItems.isAny(models.iterator().next().getItemStack(), id), "花药台模型 " + id);
    }

    private static void migrateFurniture(Location site) {
        var old = CraftEngineFurniture.place(site.clone().add(.5, 0, .5), Key.of("botania:apothecary_default"), "water", false);
        check(old != null, "旧花药台家具放置");
        var root = new CompoundTag();
        var data = new CompoundTag();
        data.putString("items", "botania:white_petal,botania:red_petal");
        root.put("cebotania:apothecary", data);
        old.controller.loadCustomData(root);
        check(LegacyFurniture.migrate(old) && !old.baseEntity().isValid(), "旧花药台家具未清理");
        var table = ApothecaryController.at(site.getBlock());
        check(table != null && table.hasWater() && table.items().equals(List.of("botania:white_petal", "botania:red_petal")),
                "旧花药台迁移丢失水位或投料");
        checkModel(site, table);
        var center = site.clone().toCenterLocation();
        check(site.getWorld().getNearbyEntitiesByType(Item.class, center, 1).isEmpty(), "迁移额外掉落");
        CraftEngineBlocks.remove(site.getBlock(), false);
        site.getWorld().getNearbyEntitiesByType(Item.class, center, 1).forEach(Item::remove);
    }
}
