package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.entity.BlockEntity;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.BlockFace;

public final class LifeImbuerController extends DeviceController {
    private static final int FULL = 160, COST = 6;
    private ImbuedSpawner ticker;

    LifeImbuerController(BlockEntity entity) { super(entity, 3 * FULL, 0); }
    @Override protected String rootKey() { return "cebotania:spawner_claw"; }
    @Override String bodyVariant() { return "spawner_claw"; }

    // The soft limit controls targeting. Bursts already in flight can overshoot it.
    @Override public long room() { return mana >= FULL ? 0 : capacity - mana; }
    @Override public long insert(long amount) {
        long accepted = Math.min(amount, capacity - mana);
        if (accepted <= 0) return 0;
        mana += accepted;
        markChanged();
        return accepted;
    }

    boolean canOperate() { return mana >= COST; }

    @Override public void serverTick() {
        if (!canOperate()) return;
        var cage = block().getRelative(BlockFace.DOWN);
        if (cage.getType() != Material.SPAWNER) return;
        if (ticker == null) ticker = new ImbuedSpawner();
        if (ticker.advance(cage)) {
            extract(COST);
            var world = cage.getWorld();
            if (world.getGameTime() % 2 == 0) world.spawnParticle(Particle.DUST,
                    cage.getLocation().add(.5, .84, .5), 1, .16, .1, .25, 0,
                    new Particle.DustOptions(Color.fromRGB(132, 25, 142), .55f));
        }
    }
}
