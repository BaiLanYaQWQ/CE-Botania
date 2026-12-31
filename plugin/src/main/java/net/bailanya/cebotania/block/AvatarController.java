package net.bailanya.cebotania.block;

import net.bailanya.cebotania.brew.BrewEffects;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class AvatarController extends DeviceController {
    private static final int FULL = 6400;
    private static final Set<String> RODS = Set.of("botania:dirt_rod", "botania:divining_rod", "botania:fire_rod",
            "botania:missile_rod", "botania:rainbow_rod", "botania:tornado_rod");
    private final Map<UUID, Integer> cooldowns = new HashMap<>();
    private ItemStack rod;
    private String id = "";
    private int elapsed;
    private boolean enabled;

    @Override String bodyVariant() {
        return switch (facing()) {
            case EAST, WEST -> "avatar_x";
            default -> "avatar_z";
        };
    }

    public AvatarController(BlockEntity entity) { super(entity, FULL * 3, 2); }
    @Override protected String rootKey() { return "cebotania:avatar"; }
    public String rodId() { return id; }
    public int elapsed() { return elapsed; }
    public boolean enabled() { return enabled; }

    // A spreader checks isFull before launching. Incoming bursts have a separate hard cap.
    @Override public long room() { return rod == null || mana >= FULL ? 0 : capacity - mana; }
    @Override public long insert(long amount) {
        if (amount <= 0 || rod == null) return 0;
        long accepted = Math.min(amount, capacity - mana);
        if (accepted > 0) {
            mana += accepted;
            markChanged();
        }
        return accepted;
    }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (rod != null) {
            var stack = rod;
            rod = null;
            id = "";
            giveBack(player, stack);
        } else {
            var key = BotaniaItems.idOf(held);
            if (!RODS.contains(key)) return false;
            rod = held.asOne();
            id = key;
            held.subtract();
            player.getInventory().setItem(hand, held.isEmpty() ? null : held);
        }
        clearParts();
        markChanged();
        return true;
    }

    @Override public void serverTick() {
        var block = block();
        if (block == null) return;
        enabled = !block.isBlockIndirectlyPowered() && !block.isBlockPowered();
        if (rod != null) {
            render(block);
            if (id.equals("botania:tornado_rod") && !cooldowns.isEmpty()) {
                cooldowns.replaceAll((uuid, ticks) -> ticks - 1);
                cooldowns.values().removeIf(ticks -> ticks <= 0);
                markChanged();
            }
        }
        if (!enabled) return;
        if (mana > 0 && rod != null) act(block);
        elapsed++;
        markChanged();
    }

    private void act(Block block) {
        switch (id) {
            case "botania:dirt_rod" -> {
                if (mana < 75 || elapsed % 4 != 0 || ThreadLocalRandom.current().nextInt(8) != 0) return;
                var dir = facing();
                var front = block.getRelative(dir.stepX(), 0, dir.stepZ());
                if (!block.getWorld().isChunkLoaded(front.getX() >> 4, front.getZ() >> 4) || !front.getType().isAir()) return;
                var next = front.getState();
                next.setType(Material.DIRT);
                if (!new BlockSpreadEvent(front, block, next).callEvent() || !front.getType().isAir()) return;
                front.setType(Material.DIRT);
                if (front.getType() != Material.DIRT) return;
                front.getWorld().spawnParticle(Particle.BLOCK, front.getLocation().toCenterLocation(),
                        12, .4, .4, .4, 0, front.getBlockData());
                extract(75);
            }
            case "botania:divining_rod" -> {
                if (mana >= 3000 && elapsed % 200 == 0) {
                    AvatarEffects.highlight(block);
                    extract(3000);
                }
            }
            case "botania:fire_rod" -> {
                if (mana >= 900 && elapsed % 300 == 0) {
                    BotaniaRuntime.tickBus().avatarEffects().flame(block);
                    extract(900);
                }
            }
            case "botania:missile_rod" -> {
                if (mana >= 40 && elapsed % 3 == 0 && BotaniaRuntime.tickBus().avatarEffects().missile(block)) extract(40);
            }
            case "botania:tornado_rod" -> boost(block);
            case "botania:rainbow_rod" -> bridge(block);
        }
    }

    private void boost(Block block) {
        if (mana < 350) return;
        var world = block.getWorld();
        for (var player : world.getNearbyPlayers(block.getLocation().toCenterLocation(), 5.5, 3.5, 5.5)) {
            if (mana < 350) break;
            if (player.isSneaking() || cooldowns.containsKey(player.getUniqueId())) continue;
            var v = player.getVelocity();
            if (player.isGliding()) {
                double speed = v.length();
                if (speed <= .2 || speed >= 5) continue;
                player.setVelocity(v.add(player.getLocation().getDirection().multiply(1.25 * Math.exp(-.5 * speed))));
                cooldowns.put(player.getUniqueId(), 20);
            } else {
                if (v.getY() <= .3 || v.getY() >= 2) continue;
                player.setVelocity(v.setY(2.8));
            }
            world.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1, 1);
            world.spawnParticle(Particle.CLOUD, player.getLocation(), 20, .4, .1, .4, .1);
            BrewEffects.featherFeet(player);
            extract(350);
        }
    }

    private void bridge(Block block) {
        var world = block.getWorld();
        if (mana < 100 || block.getY() <= world.getMinHeight()) return;
        int dx = facing().stepX(), dz = facing().stepZ();
        var corridor = BoundingBox.of(block.getRelative(dx, 0, dz), block.getRelative(20*dx, 0, 20*dz))
                .expand(Math.abs(dz), 1, Math.abs(dx), Math.abs(dz), 0, Math.abs(dx));
        for (var entity : world.getNearbyEntities(corridor, e -> e instanceof Player)) {
            var feet = entity.getLocation();
            int y = feet.getBlockY() - 1;
            if (y < world.getMinHeight()) continue;
            for (int x = feet.getBlockX() - 2; x <= feet.getBlockX() + 2; x++) {
                for (int z = feet.getBlockZ() - 2; z <= feet.getBlockZ() + 2; z++) {
                    if (mana < 4) return;
                    if (!corridor.contains(x + .5, y + 1, z + .5) || !world.isChunkLoaded(x >> 4, z >> 4)) continue;
                    if (BifrostBehavior.extend(world(), block, world.getBlockAt(x, y, z))) extract(4);
                }
            }
        }
    }

    private void render(Block block) {
        var hand = display(0, block, id, false);
        var overlay = display(1, block, "botania:render/avatar_" + id.substring(8, id.length() - 4), true);
        if (block.getWorld().getGameTime() % 5 == 0) {
            int light = 10 + (int) Math.round(Math.sin(block.getWorld().getGameTime() / 20.0) * 5);
            overlay.setBrightness(new Display.Brightness(light, light));
        }
        if (hand.getTicksLived() <= 1 || overlay.getTicksLived() <= 1) {
            float yaw = switch (facing()) { case EAST -> -90; case SOUTH -> 180; case WEST -> 90; default -> 0; };
            var rotation = new Quaternionf().rotateY((float) Math.toRadians(yaw));
            hand.setItemStack(rod);
            hand.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.THIRDPERSON_RIGHTHAND);
            pose(hand, new Vector3f(.3f, -.1f, -.15f).rotate(rotation),
                    new Quaternionf(rotation).rotateY((float) Math.PI).rotateX((float) Math.toRadians(-70)),
                    new Vector3f(.6f), 0);
            pose(overlay, new Vector3f(), rotation.rotateY((float) Math.PI), new Vector3f(1.01f), 0);
        }
    }

    @Override protected void saveExtra(CompoundTag tag) {
        if (rod != null) tag.putByteArray("rod", rod.serializeAsBytes());
        tag.putInt("elapsed", elapsed);
        if (cooldowns.isEmpty()) return;
        long[] pairs = new long[cooldowns.size() * 3];
        int i = 0;
        for (var entry : cooldowns.entrySet()) {
            pairs[i++] = entry.getKey().getMostSignificantBits();
            pairs[i++] = entry.getKey().getLeastSignificantBits();
            pairs[i++] = entry.getValue();
        }
        tag.putLongArray("cooldowns", pairs);
    }

    @Override protected void loadExtra(CompoundTag tag) {
        byte[] data = tag.getByteArray("rod");
        rod = data == null || data.length == 0 ? null : ItemStack.deserializeBytes(data);
        id = BotaniaItems.idOf(rod);
        elapsed = tag.getInt("elapsed", 0);
        cooldowns.clear();
        long[] pairs = tag.getLongArray("cooldowns", new long[0]);
        for (int i = 0; i + 2 < pairs.length; i += 3) {
            cooldowns.put(new UUID(pairs[i], pairs[i + 1]), (int) pairs[i + 2]);
        }
    }

    @Override public void onRemove() {
        var block = block();
        if (block != null && rod != null) {
            block.getWorld().dropItemNaturally(block.getLocation().toCenterLocation(), rod);
            rod = null;
            id = "";
        }
        super.onRemove();
    }
}
