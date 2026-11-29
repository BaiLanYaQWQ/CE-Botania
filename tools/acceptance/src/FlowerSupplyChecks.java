package acceptance;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class FlowerSupplyChecks {
    private static final int X = 852, Z = 852;
    private static final String RED = "botania:red_mystical_flower";
    private static final String TALL = "botania:red_double_flower";

    static String run(World world) throws ReflectiveOperationException {
        var p = player(world);
        var bone = ItemStack.of(Material.BONE_MEAL);
        var red = ItemStack.of(Material.RED_DYE);
        var blue = ItemStack.of(Material.BLUE_DYE);
        var green = ItemStack.of(Material.GREEN_DYE);
        var black = ItemStack.of(Material.BLACK_DYE);
        var fertilizer = craft(p, bone, red, null, blue, green, null, null, null, black);
        check(BotaniaItems.isAny(fertilizer, "botania:fertilizer") && fertilizer.getAmount() == 1, "mixed dye craft");
        check(craft(p, bone, red, red, red, red, null, null, null, null).equals(fertilizer), "single dye craft");
        check(craft(p, bone, red, blue, green, null, null, null, null, null).isEmpty(), "three dyes accepted");
        var grass = use(p, fertilizer, Z, Material.GRASS_BLOCK, "_mystical_flower", 3, 4);
        var mushrooms = use(p, fertilizer, Z + 16, Material.WARPED_NYLIUM, "_mushroom", 5, 7);
        use(p, fertilizer, Z + 32, Material.STONE, "", 0, 0);
        var nether = player(Bukkit.getWorlds().stream().filter(World::isUltraWarm).findFirst().orElseThrow());
        use(nether, fertilizer, Z, Material.GRASS_BLOCK, "", 0, 0);
        var netherMushrooms = use(nether, fertilizer, Z + 16, Material.MYCELIUM, "_mushroom", 5, 7);

        var flower = grass.getFirst();
        move(p, flower.getX(), flower.getY(), flower.getZ());
        p.getInventory().setItemInMainHand(ItemStack.of(Material.SHEARS));
        check(p.breakBlock(flower), "shearing grown flower");
        var harvested = world.getNearbyEntitiesByType(Item.class, flower.getLocation().toCenterLocation(), 2).stream()
                .map(Item::getItemStack).filter(s -> BotaniaItems.idOf(s).endsWith("_mystical_flower")).findFirst().orElseThrow();
        var petals = craft(p, harvested, null, null, null, null, null, null, null, null);
        check(BotaniaItems.idOf(petals).endsWith("_petal") && petals.getAmount() == 2, "flower to petals");
        var wool = ItemStack.of(Material.WHITE_WOOL);
        var bag = craft(p, wool, petals, wool, wool, null, wool, null, wool, null);
        check(BotaniaItems.isAny(bag, "botania:flower_bag") && bag.getMaxStackSize() == 1, "pouch craft");
        pouch(p, bag);
        offhandPouch(p);

        var glass = ItemStack.of(Material.GLASS);
        var twig = BotaniaItems.create("botania:livingwood_twig");
        var ingot = BotaniaItems.create("botania:manasteel_ingot");
        var pick = craft(p, glass, ingot, glass, null, twig, null, null, twig, null);
        check(pick.equals(BotaniaItems.create("botania:glass_pickaxe")), "glass pick craft or components");
        return "grass=" + grass.size() + " nylium=" + mushrooms.size() + " nether_mycelium=" + netherMushrooms.size()
                + " nether_grass=0 stone=0 mixed_dyes=true harvested_petal_to_bag=true glass_pick_recipe=true"
                + " pouch=full_inventory,overflow,selected,shiny,32_color_height_slots,withdraw,serialize,chest,offhand_air,quick_insert";
    }

    private static Player player(World world) throws ReflectiveOperationException {
        var p = TabletChecks.createPlayer(world);
        p.setGameMode(GameMode.SURVIVAL);
        return p;
    }

    private static void move(Player p, int x, int y, int z) throws ReflectiveOperationException {
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class).invoke(handle, x + 0.5, (double)y, z + 0.5);
    }

    private static List<Block> use(Player p, ItemStack fertilizer, int z, Material ground, String suffix, int min, int max)
            throws ReflectiveOperationException {
        var w = p.getWorld();
        int y = w.getMaxHeight() - 20;
        var center = new BlockPos(X, y, z);
        move(p, X, y + 1, z);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            for (int dy = -3; dy <= 2; dy++) w.getBlockAt(X + dx, y + dy, z + dz)
                    .setType(dy == 0 ? ground : Material.AIR, false);
        }
        p.getInventory().setItemInMainHand(fertilizer.clone());
        TabletChecks.clickAsPlayer(p, center);
        check(p.getInventory().getItemInMainHand().isEmpty(), "fertilizer not consumed on " + ground);
        var plants = new ArrayList<Block>();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            var b = w.getBlockAt(X + dx, y + 1, z + dz);
            if (b.isEmpty()) continue;
            var state = CraftEngineBlocks.getCustomBlockState(b);
            check(Math.abs(dx) <= 3 && Math.abs(dz) <= 3 && state != null && !state.isEmpty()
                    && state.owner().value().id().asString().endsWith(suffix), "unexpected plant at " + b.getLocation());
            plants.add(b);
        }
        check(plants.size() >= min && plants.size() <= max, ground + " generated " + plants.size());
        return plants;
    }

    private static void pouch(Player p, ItemStack bag) throws ReflectiveOperationException {
        var inv = p.getInventory();
        for (int i = 0; i < 36; i++) inv.setItem(i, ItemStack.of(Material.STONE, 64));
        inv.setHeldItemSlot(0);
        inv.setItem(1, bag);
        check(!pickup(p, RED, 62).isValid(), "full inventory blocked bag pickup");
        var overflow = pickup(p, RED, 5);
        check(overflow.isValid() && overflow.getItemStack().getAmount() == 3, "red overflow lost");
        check(!pickup(p, TALL, 4).isValid(), "tall pickup");
        check(!pickup(p, "botania:blue_mystical_flower", 7).isValid(), "blue pickup");
        check(pickup(p, "botania:red_shiny_flower", 3).isValid(), "shiny flower entered bag");
        inv.setHeldItemSlot(1);
        check(pickup(p, TALL, 3).isValid(), "selected pouch collected flowers");
        inv.setItem(1, ItemStack.deserializeBytes(inv.getItem(1).serializeAsBytes()));
        var ground = new BlockPos(X, p.getWorld().getMaxHeight() - 20, Z);
        p.getWorld().getBlockAt(ground.x(), ground.y(), ground.z()).setType(Material.STONE);
        TabletChecks.clickAsPlayer(p, ground);
        var view = p.getOpenInventory();
        check(view.getTopInventory().getSize() == 36, "open bag");
        expect(view.getItem(15), RED, 64);
        expect(view.getItem(33), TALL, 4);
        expect(view.getItem(12), "botania:blue_mystical_flower", 7);
        click(p, 15, ClickType.RIGHT);
        expect(view.getCursor(), RED, 32);
        click(p, 12, ClickType.LEFT);
        expect(view.getCursor(), RED, 32);
        click(p, 15, ClickType.RIGHT);
        expect(view.getCursor(), RED, 31);
        click(p, 15, ClickType.LEFT);
        check(view.getCursor().isEmpty(), "deposit");
        inv.setItem(9, null);
        click(p, 33, ClickType.SHIFT_LEFT);
        expect(inv.getItem(9), TALL, 4);
        click(p, 36, ClickType.SHIFT_LEFT);
        expect(view.getItem(33), TALL, 4);
        check(inv.getItem(9) == null, "shift deposit kept source");
        p.closeInventory();

        var block = p.getWorld().getBlockAt(ground.x(), ground.y(), ground.z());
        block.setType(Material.CHEST);
        var chest = ((Chest) block.getState()).getInventory();
        for (int i = 0; i < chest.getSize(); i++) chest.setItem(i, ItemStack.of(Material.STONE, 64));
        chest.setItem(0, BotaniaItems.create(RED, 60));
        p.setSneaking(true);
        TabletChecks.clickAsPlayer(p, ground);
        expect(chest.getItem(0), RED, 64);
        p.setSneaking(false);
        block.setType(Material.STONE);
        TabletChecks.clickAsPlayer(p, ground);
        expect(p.getOpenInventory().getItem(15), RED, 60);
        expect(p.getOpenInventory().getItem(33), TALL, 4);
        // Exercise every exact color and both heights through the native pickup path.
        p.closeInventory();
        inv.setItem(2, BotaniaItems.create("botania:flower_bag"));
        for (var color : DyeColor.values()) {
            String prefix = "botania:" + color.name().toLowerCase(Locale.ROOT);
            for (String kind : List.of("_mystical_flower", "_double_flower")) {
                check(!pickup(p, prefix + kind, 1).isValid(), "pickup " + prefix + kind);
            }
        }
        inv.setHeldItemSlot(2);
        TabletChecks.clickAsPlayer(p, ground);
        for (var color : DyeColor.values()) {
            int i = color.getWoolData();
            String prefix = "botania:" + color.name().toLowerCase(Locale.ROOT);
            expect(p.getOpenInventory().getItem(i / 8 * 9 + i % 8), prefix + "_mystical_flower", 1);
            expect(p.getOpenInventory().getItem(18 + i / 8 * 9 + i % 8), prefix + "_double_flower", 1);
        }
        p.closeInventory();
    }

    private static void offhandPouch(Player p) throws ReflectiveOperationException {
        var inv = p.getInventory();
        inv.clear();
        var view = p.getOpenInventory();
        inv.setItem(9, BotaniaItems.create("botania:flower_bag"));
        view.setCursor(BotaniaItems.create(TALL, 3));
        click(p, 9, ClickType.RIGHT);
        check(view.getCursor().isEmpty(), "quick insert kept cursor flowers");
        inv.setItemInOffHand(inv.getItem(9));
        inv.setItem(9, null);
        SnowflakeChecks.connect(p);
        try {
            var handle = p.getClass().getMethod("getHandle").invoke(p);
            BeltPendantChecks.clientLoaded(handle);
            var connection = handle.getClass().getField("connection").get(handle);
            var packet = Class.forName("net.minecraft.network.protocol.game.ServerboundUseItemPacket");
            var hand = Class.forName("net.minecraft.world.InteractionHand");
            var use = packet.getConstructor(hand, int.class, float.class, float.class, long.class)
                    .newInstance(hand.getField("OFF_HAND").get(null), 1, 0f, -90f, System.currentTimeMillis());
            connection.getClass().getMethod("handleUseItem", packet).invoke(connection, use);
            check(p.getOpenInventory().getTopInventory().getSize() == 36, "air use with offhand pouch");
            expect(p.getOpenInventory().getItem(33), TALL, 3);
            check(!pickup(p, TALL, 2).isValid(), "offhand bag open during pickup");
            expect(p.getOpenInventory().getItem(33), TALL, 5);
            click(p, 33, ClickType.LEFT);
            expect(p.getOpenInventory().getCursor(), TALL, 5);
            p.closeInventory();
        } finally {
            SnowflakeChecks.disconnect(p);
        }
    }

    private static Item pickup(Player p, String id, int amount) throws ReflectiveOperationException {
        var item = p.getWorld().dropItem(p.getLocation(), BotaniaItems.create(id, amount));
        item.setPickupDelay(0);
        var handle = item.getClass().getMethod("getHandle").invoke(item);
        handle.getClass().getMethod("playerTouch", Class.forName("net.minecraft.world.entity.player.Player"))
                .invoke(handle, p.getClass().getMethod("getHandle").invoke(p));
        return item;
    }

    private static void click(Player p, int raw, ClickType click) {
        var action = click.isShiftClick() ? InventoryAction.MOVE_TO_OTHER_INVENTORY : InventoryAction.PICKUP_ALL;
        var event = new InventoryClickEvent(p.getOpenInventory(), InventoryType.SlotType.CONTAINER, raw, click, action);
        event.callEvent();
        check(event.isCancelled(), "menu click " + raw);
    }

    private static ItemStack craft(Player p, ItemStack... grid) {
        return Bukkit.craftItem(grid, p.getWorld(), p);
    }

    private static void expect(ItemStack stack, String id, int amount) {
        check(BotaniaItems.isAny(stack, id) && stack.getAmount() == amount, "expected " + amount + " " + id + ", got " + stack);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Flower supplies: " + message);
    }
}
