package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.entity.furniture.Furniture;

/**
 * 规避 CraftEngine 26.9.2 的家具快照残留问题（上游 #807）：
 * 家具切换 variant 后，移除时 CE 会隐藏缓存的旧快照，留下当前快照的客户端
 * 贴图/命中框直到重登。拆除前由我们显式隐藏当前快照，CE 再隐藏旧快照，二者都清理。
 */
final class FurnitureSnapshots {
    private FurnitureSnapshots() {}

    static void hideCurrent(Furniture furniture) {
        if (furniture == null) return;
        try {
            var snapshot = furniture.snapshotState();
            if (snapshot == null) return;
            for (var player : furniture.trackedBy()) {
                snapshot.hide(player);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // 清理路径不能反过来阻断拆除
        }
    }
}
