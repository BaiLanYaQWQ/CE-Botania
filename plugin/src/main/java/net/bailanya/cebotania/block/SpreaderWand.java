package net.bailanya.cebotania.block;

import net.bailanya.cebotania.flower.WandBinding;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

/** The selection belongs to the wand. Only angles, never a remote target, live on a spreader. */
final class SpreaderWand {
    private static final NamespacedKey SOURCE = new NamespacedKey("cebotania", "spreader_source");
    private static final NamespacedKey WORLD = new NamespacedKey("cebotania", "spreader_world");
    private static final NamespacedKey MANUAL = new NamespacedKey("cebotania", "spreader_manual");

    private SpreaderWand() {}

    static void air(Player player) {
        var wand = player.getInventory().getItemInMainHand();
        var meta = wand.getItemMeta();
        var data = meta.getPersistentDataContainer();
        if (data.has(SOURCE) || WandBinding.take(player) != null) {
            data.remove(SOURCE);
            data.remove(WORLD);
            player.sendActionBar(Component.text("已取消绑定选择"));
        } else if (data.has(MANUAL)) {
            data.remove(MANUAL);
            player.sendActionBar(Component.text("绑定模式  潜行右击发射器，再右击目标方块"));
        } else {
            data.set(MANUAL, PersistentDataType.BYTE, (byte) 1);
            player.sendActionBar(Component.text("功能模式  潜行右击发射器表面调整角度"));
        }
        wand.setItemMeta(meta);
        player.getInventory().setItemInMainHand(wand);
    }

    static boolean use(Player player, Block target, Vector hit, boolean verticalFace) {
        var world = target.getWorld();
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        if (storage == null) return false;
        var wand = player.getInventory().getItemInMainHand();
        var meta = wand.getItemMeta();
        var data = meta.getPersistentDataContainer();
        int[] source = data.get(SOURCE, PersistentDataType.INTEGER_ARRAY);
        var pos = new BlockPos(target.getX(), target.getY(), target.getZ());
        if (source != null) {
            String origin = data.get(WORLD, PersistentDataType.STRING);
            data.remove(SOURCE);
            data.remove(WORLD);
            wand.setItemMeta(meta);
            player.getInventory().setItemInMainHand(wand);
            if (source.length != 3 || !world.getUID().toString().equals(origin)
                    || !world.isChunkLoaded(source[0] >> 4, source[2] >> 4)) {
                player.sendActionBar(Component.text("发射器不在当前世界或区块未加载，已取消选择"));
                return true;
            }
            var start = new BlockPos(source[0], source[1], source[2]);
            var spreader = SpreaderController.at(storage, start);
            if (spreader == null || start.equals(pos)) {
                player.sendActionBar(Component.text("已取消发射器选择"));
                return true;
            }
            spreader.aimAt(target);
            player.sendActionBar(Component.text("发射器已瞄准  " + spreader.facingName()));
            return true;
        }

        var spreader = SpreaderController.at(storage, pos);
        if (spreader == null) {
            var entity = storage.getBlockEntityAtIfLoaded(pos);
            if (entity == null) return false;
            var table = entity.controller.get(TurntableController.class, 0);
            if (table != null) return table.interact(player, EquipmentSlot.HAND, wand);
            var flower = entity.controller.get(FlowerController.class, 0);
            if (flower == null || flower.type() == null || flower.flowerId().equals("manastar")) return false;
            WandBinding.select(player, pos.x() + "," + pos.y() + "," + pos.z());
            player.sendActionBar(Component.text("已选中花  再潜行右击发射器完成绑定"));
            return true;
        }

        String flower = WandBinding.take(player);
        if (flower != null) {
            var flowerPos = parsePosition(flower);
            var entity = flowerPos == null ? null : storage.getBlockEntityAtIfLoaded(flowerPos);
            var controller = entity == null ? null : entity.controller.get(FlowerController.class, 0);
            if (controller != null && controller.bindCollector(pos)) {
                player.sendActionBar(Component.text("花已绑定到魔力发射器"));
            } else {
                player.sendActionBar(Component.text("绑定失败：花与发射器需在同一世界且相距 6 格以内"));
            }
        } else if (data.has(MANUAL)) {
            if (hit == null) return false;
            spreader.aimByHand(hit, verticalFace);
            player.sendActionBar(Component.text("发射方向  " + spreader.facingName()));
        } else {
            data.set(SOURCE, PersistentDataType.INTEGER_ARRAY, new int[]{pos.x(), pos.y(), pos.z()});
            data.set(WORLD, PersistentDataType.STRING, world.getUID().toString());
            wand.setItemMeta(meta);
            player.getInventory().setItemInMainHand(wand);
            player.sendActionBar(Component.text("已选中发射器  潜行右击目标方块，重复点击取消"));
        }
        return true;
    }

    private static BlockPos parsePosition(String value) {
        if (value == null || value.isEmpty()) return null;
        String[] parts = value.split(",");
        if (parts.length != 3) return null;
        try {
            return new BlockPos(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
