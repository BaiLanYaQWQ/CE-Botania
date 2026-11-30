package net.bailanya.cebotania.boss;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 只替换盖亚的可见外观，原实体继续负责碰撞和受击。 */
final class GaiaAppearance implements AutoCloseable {
    private static final NamespacedKey MODEL = new NamespacedKey("botania", "gaia_shadow");

    private final Mob guardian;
    private final boolean originallyInvisible;
    private final ItemStack model;
    private ItemDisplay shadow;
    private boolean closed;

    GaiaAppearance(Mob guardian) {
        this.guardian = guardian;
        this.originallyInvisible = guardian.isInvisible();
        this.model = new ItemStack(Material.PAPER);
        this.model.editMeta(meta -> meta.setItemModel(MODEL));
        tick();
    }

    void tick() {
        if (closed) return;
        if (!guardian.isValid() || guardian.isDead()) {
            close();
            return;
        }

        Location at = guardian.getLocation();
        at.setPitch(0);
        if (shadow != null && (!shadow.isValid() || !shadow.getWorld().equals(at.getWorld()))) {
            shadow.remove();
            shadow = null;
        }
        if (shadow == null) {
            if (!at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) {
                setReplaced(false);
                return;
            }
            shadow = spawn(at);
            setReplaced(shadow.isValid());
        } else {
            // 瞬移时一起到达，不让轮廓沿攻击路径滑过去。
            setReplaced(shadow.getLocation().equals(at) || shadow.teleport(at));
        }
    }

    private void setReplaced(boolean replaced) {
        boolean invisible = replaced || originallyInvisible;
        if (guardian.isInvisible() != invisible) guardian.setInvisible(invisible);
    }

    private ItemDisplay spawn(Location at) {
        // 物品模型以 y=8 为中心；将模型的足底（y=0）移回实体原点。
        float scale = (float) guardian.getHeight() / 2.0f;
        return at.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.setBillboard(Display.Billboard.FIXED);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setItemStack(model);
            display.setTeleportDuration(0);
            display.setTransformation(new Transformation(new Vector3f(0, scale / 2, 0),
                    new Quaternionf(), new Vector3f(scale), new Quaternionf()));
        });
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (shadow != null) shadow.remove();
        if (guardian.isValid() && !guardian.isDead()) setReplaced(false);
    }
}
