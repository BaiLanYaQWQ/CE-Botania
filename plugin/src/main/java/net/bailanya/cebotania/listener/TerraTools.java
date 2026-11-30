package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.bauble.TemperanceStone;
import net.bailanya.cebotania.relic.LokiRing;
import net.bailanya.cebotania.relic.RelicBlockActions;
import org.bukkit.GameMode;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.Set;

/**
 * 泰拉工具的特殊能力。
 *
 * <ul>
 *   <li><b>泰拉粉碎者</b>：按档位与命中面挖掘</li>
 *   <li><b>泰拉断裂者</b>：破坏原木时连锁砍倒整棵树</li>
 *   <li><b>泰拉之刃</b>：右键释放剑气，命中前方第一个生物</li>
 * </ul>
 */
public final class TerraTools implements Listener {

    /** 剑气最大距离。 */
    private static final double BEAM_RANGE = 12.0;
    /** 剑气伤害。 */
    private static final double BEAM_DAMAGE = 9.0;

    private final Plugin plugin;
    private final TerraShatterer shatterer;
    private final LokiRing loki;
    private static final int MINING_CHECKS_PER_TICK = 256;
    private final Set<UUID> expanding = new HashSet<>();

    public TerraTools(Plugin plugin, TerraShatterer shatterer, LokiRing loki) {
        this.plugin = plugin;
        this.shatterer = shatterer;
        this.loki = loki;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        String id = BotaniaItems.idOf(tool);
        if (expanding.contains(player.getUniqueId()) || player.getGameMode() == GameMode.SPECTATOR) return;
        Block origin = event.getBlock();
        boolean pick = TerraShatterer.ID.equals(id);
        boolean axe = "botania:terra_axe".equals(id);
        if ((!pick && !axe) || (pick && !TerraShatterer.canMine(origin, tool))
                || (axe && !Tag.LOGS.isTagged(origin.getType()))) return;
        var hit = player.rayTraceBlocks(10, org.bukkit.FluidCollisionMode.NEVER);
        BlockFace face = hit != null && origin.equals(hit.getHitBlock()) ? hit.getHitBlockFace() : null;
        var original = origin.getBlockData();
        int slot = player.getInventory().getHeldItemSlot();
        var cursors = loki.miningTargets(player, origin);
        var initial = new ArrayList<Block>();
        if (pick && face != null) shatterer.expand(player, tool, origin, face, initial::add);
        if (axe && !player.isSneaking() && !TemperanceStone.active(player)) addTree(player, origin, initial);
        if (initial.isEmpty() && cursors.isEmpty()) return;

        var targets = Stream.concat(initial.stream(), cursors.stream().flatMap(cursor -> {
            if (!RelicBlockActions.mayInteract(player, cursor)) return Stream.empty();
            var blocks = new ArrayList<Block>();
            blocks.add(cursor);
            if (pick && face != null && TerraShatterer.canMine(cursor, tool)) {
                shatterer.expand(player, tool, cursor, face, blocks::add);
            }
            return blocks.stream();
        })).iterator();

        // Commit the original break first. Limit secondary work per tick, even with many Loki cursors.
        UUID playerId = player.getUniqueId();
        expanding.add(playerId);
        new BukkitRunnable() {
            private final Set<Block> attempted = new HashSet<>(Set.of(origin));

            @Override
            public void run() {
                if (event.isCancelled() || !player.isConnected() || player.isDead()
                        || !origin.getWorld().equals(player.getWorld())
                        || slot != player.getInventory().getHeldItemSlot()
                        || !id.equals(BotaniaItems.idOf(player.getInventory().getItemInMainHand()))
                        || !RelicBlockActions.mayInteract(player, origin) || origin.getBlockData().equals(original)) {
                    finish();
                    return;
                }
                try {
                    int checks = 0;
                    while (checks++ < MINING_CHECKS_PER_TICK && targets.hasNext()) {
                        var current = player.getInventory().getItemInMainHand();
                        if (!id.equals(BotaniaItems.idOf(current))) {
                            finish();
                            return;
                        }
                        Block target = targets.next();
                        if (!attempted.add(target) || !RelicBlockActions.mayInteract(player, target)) continue;
                        if (pick ? TerraShatterer.canMine(target, current) : Tag.LOGS.isTagged(target.getType())) {
                            player.breakBlock(target);
                        }
                    }
                    if (!targets.hasNext()) finish();
                } catch (RuntimeException failure) {
                    finish();
                    throw failure;
                }
            }

            private void finish() {
                expanding.remove(playerId);
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static void addTree(Player player, Block origin, List<Block> targets) {
        Set<Block> visited = new HashSet<>();
        ArrayDeque<Block> queue = new ArrayDeque<>();
        queue.add(origin);
        visited.add(origin);
        int logs = 0;
        while (!queue.isEmpty() && logs < 128) {
            Block current = queue.poll();
            if (!RelicBlockActions.mayInteract(player, current) || !Tag.LOGS.isTagged(current.getType())) continue;
            targets.add(current);
            logs++;
            for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
                    BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                Block next = current.getRelative(face);
                if (visited.add(next)) queue.add(next);
            }
        }
    }

    // —— 泰拉之刃：剑气 ——

    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (!BotaniaItems.idOf(tool).equals("botania:terra_sword")) {
            return;
        }
        event.setCancelled(true);
        var world = player.getWorld();
        var eye = player.getEyeLocation();
        var direction = eye.getDirection().normalize();

        // 沿视线找第一个生物
        LivingEntity target = null;
        RayTraceResult hit = world.rayTraceEntities(
                eye, direction, BEAM_RANGE, 0.8,
                entity -> entity instanceof LivingEntity living
                        && !(entity instanceof Player p2 && p2.getUniqueId().equals(player.getUniqueId())));
        if (hit != null && hit.getHitEntity() instanceof LivingEntity living) {
            target = living;
        }

        // 画剑气
        try {
            for (int i = 1; i <= 20; i++) {
                var point = eye.clone().add(direction.clone().multiply(i * 0.6));
                world.spawnParticle(org.bukkit.Particle.SWEEP_ATTACK, point, 1, 0, 0, 0, 0);
                world.spawnParticle(org.bukkit.Particle.END_ROD, point, 1, 0.05, 0.05, 0.05, 0);
            }
        } catch (Throwable ignored) {
            // 粒子缺失不影响伤害
        }

        if (target != null) {
            target.damage(BEAM_DAMAGE, player);
            world.playSound(target.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_ATTACK_SWEEP,
                    1f, 1.2f);
        } else {
            world.playSound(eye, org.bukkit.Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f, 1.4f);
        }
    }
}
