package net.bailanya.cebotania.platform;

import net.bailanya.cebotania.block.ManaPoolController;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.UUID;

/** 魔力手镜只保存绑定坐标，耗魔时直接从对应的魔力池取用。 */
public final class ManaMirror {

    private static final String ID = "botania:mana_mirror";
    private static final NamespacedKey WORLD = new NamespacedKey("cebotania", "mirror_world");
    private static final NamespacedKey POS = new NamespacedKey("cebotania", "mirror_pos");
    private static final NamespacedKey LABEL = new NamespacedKey("cebotania", "mirror_label");

    private ManaMirror() {
    }

    public static boolean bind(ItemStack stack, Block block) {
        if (!isMirror(stack) || block == null) {
            return false;
        }
        World world = block.getWorld();
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (loadedPool(world, pos) == null) {
            return false;
        }
        var meta = stack.getItemMeta();
        var data = meta.getPersistentDataContainer();
        String previous = data.get(LABEL, PersistentDataType.STRING);
        String label = world.getName() + " [" + pos.x() + ", " + pos.y() + ", " + pos.z() + "]";
        data.set(WORLD, PersistentDataType.STRING, world.getUID().toString());
        data.set(POS, PersistentDataType.INTEGER_ARRAY, new int[] {pos.x(), pos.y(), pos.z()});
        data.set(LABEL, PersistentDataType.STRING, label);

        var existing = meta.lore();
        var lore = existing == null ? new ArrayList<Component>() : new ArrayList<>(existing);
        if (previous != null) {
            lore.removeIf(bindingLine(previous)::equals);
        }
        lore.add(bindingLine(label));
        meta.lore(lore);
        return stack.setItemMeta(meta);
    }

    public static ManaPoolController pool(ItemStack stack) {
        if (!isMirror(stack)) {
            return null;
        }
        var data = stack.getPersistentDataContainer();
        String worldId = data.get(WORLD, PersistentDataType.STRING);
        int[] coords = data.get(POS, PersistentDataType.INTEGER_ARRAY);
        if (worldId == null || coords == null || coords.length != 3) {
            return null;
        }
        World world;
        try {
            world = Bukkit.getWorld(UUID.fromString(worldId));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        if (world == null || coords[1] < world.getMinHeight() || coords[1] >= world.getMaxHeight()
                || Math.abs((long) coords[0]) >= 30_000_000L || Math.abs((long) coords[2]) >= 30_000_000L) {
            return null;
        }
        int chunkX = coords[0] >> 4;
        int chunkZ = coords[2] >> 4;
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            if (!world.isChunkGenerated(chunkX, chunkZ)) {
                return null;
            }
            // loadChunk 会保留插件区块票。这里只请求一次已有的区块。
            world.getChunkAt(chunkX, chunkZ);
        }
        return loadedPool(world, new BlockPos(coords[0], coords[1], coords[2]));
    }

    public static boolean isMirror(ItemStack stack) {
        return ID.equals(BotaniaItems.idOf(stack)) && stack.getAmount() == 1;
    }

    private static Component bindingLine(String label) {
        return Component.text(label, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false);
    }

    private static ManaPoolController loadedPool(World world, BlockPos pos) {
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        if (storage == null) {
            return null;
        }
        var entity = storage.getBlockEntityAtIfLoaded(pos);
        return entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
    }
}
