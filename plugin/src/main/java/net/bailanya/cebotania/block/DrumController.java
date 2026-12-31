package net.bailanya.cebotania.block;

import io.papermc.paper.entity.Shearable;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Armadillo;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Goat;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.MushroomCow;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SuspiciousStewMeta;
import org.bukkit.util.BoundingBox;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class DrumController extends DeviceController {
    enum Kind {
        WILD("drum_wild", 12, 3, 32), CANOPY("drum_canopy", 9, 7, 48), GATHERING("drum_gathering", 10, 10, 5);
        final String id;
        final int radius, height, limit;
        Kind(String id, int radius, int height, int limit) {
            this.id = id;
            this.radius = radius;
            this.height = height;
            this.limit = limit;
        }
    }

    private final Kind kind;
    DrumController(BlockEntity entity, Kind kind) {
        super(entity, 0, 0);
        this.kind = kind;
    }
    @Override protected String rootKey() { return "cebotania:drum"; }
    @Override String bodyVariant() { return kind.id; }

    @Override void onBurst() {
        Block drum = block();
        var mutes = BotaniaRuntime.tickBus().activeBergamutes(drum);
        if (kind == Kind.GATHERING) gather(drum, mutes);
        else harvest(drum, mutes);
        var center = drum.getLocation().toCenterLocation();
        drum.getWorld().playSound(center, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 1f, 1f);
        drum.getWorld().spawnParticle(Particle.NOTE, center.add(0, .7, 0), 0, 1.0 / 24, 0, 0, 1);
    }

    private static boolean muted(List<Location> mutes, Location target) {
        for (var mute : mutes) if (mute.distanceSquared(target) <= 16) return true;
        return false;
    }

    private void harvest(Block drum, List<Location> mutes) {
        var world = drum.getWorld();
        var targets = new ArrayList<Block>();
        int low = Math.max(world.getMinHeight(), drum.getY() - kind.height);
        int high = Math.min(world.getMaxHeight() - 1, drum.getY() + kind.height);
        for (int x = drum.getX() - kind.radius; x <= drum.getX() + kind.radius; x++) {
            for (int z = drum.getZ() - kind.radius; z <= drum.getZ() + kind.radius; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = low; y <= high; y++) {
                    var block = world.getBlockAt(x, y, z);
                    if (matches(block) && !muted(mutes, block.getLocation().toCenterLocation())) targets.add(block);
                }
            }
        }
        Collections.shuffle(targets);
        for (int i = 0; i < Math.min(kind.limit, targets.size()); i++) {
            var block = targets.get(i);
            // Breaking the lower half of a plant may already have removed this candidate.
            if (!matches(block)) continue;
            var state = CraftEngineBlocks.getCustomBlockState(block);
            if (state == null || state.isEmpty()) {
                block.breakNaturally();
            } else {
                var id = state.owner().value().id();
                if (CraftEngineBlocks.remove(block, false)) {
                    var drop = BotaniaItems.create(id.asString());
                    if (drop != null) world.dropItemNaturally(block.getLocation().toCenterLocation(), drop);
                }
            }
        }
    }

    private boolean matches(Block block) {
        if (block.isEmpty()) return false;
        Object raw = BlockStateUtils.getBlockState(block);
        var custom = BlockStateUtils.getNullableCustomBlockState(raw);
        if (custom != null && !custom.isEmpty()) {
            var id = custom.owner().value().id();
            if (kind != Kind.WILD || !"botania".equals(id.namespace())) return false;
            return id.value().endsWith("_mystical_flower") || id.value().endsWith("_double_flower")
                    && "lower".equals(custom.getNbtToSave().getCompound("properties").getString("half", ""));
        }
        Material type = block.getType();
        if (kind == Kind.WILD) return type == Material.MOSS_CARPET || VEGETATION.isInstance(BlockStateUtils.getBlockOwner(raw));
        return Tag.LEAVES.isTagged(type) || switch (type) {
            case VINE, CAVE_VINES, CAVE_VINES_PLANT, TWISTING_VINES, TWISTING_VINES_PLANT,
                 WEEPING_VINES, WEEPING_VINES_PLANT -> true;
            default -> false;
        };
    }

    // The vanilla BushBlock base class was renamed in 26.x.
    private static final Class<?> VEGETATION;
    static {
        try { VEGETATION = Class.forName("net.minecraft.world.level.block.VegetationBlock"); }
        catch (ClassNotFoundException e) { throw new ExceptionInInitializerError(e); }
    }

    private void gather(Block drum, List<Location> mutes) {
        var shear = new ArrayList<Shearable>();
        var area = BoundingBox.of(drum).expand(kind.radius);
        for (var entity : drum.getWorld().getNearbyEntities(area)) {
            if (!(entity instanceof Mob mob) || mob.isDead() || muted(mutes, mob.getLocation())) continue;
            if (mob instanceof Chicken hen && hen.isAdult() && !hen.isChickenJockey()) {
                int time = hen.getEggLayTime();
                if (time > 600) hen.setEggLayTime(Math.max(600, time / 2));
                else if (time > 1 && time < 200) {
                    hen.setEggLayTime(1);
                    hen.getWorld().playSound(hen, Sound.ENTITY_CHICKEN_HURT, 1f, 1f);
                }
            }
            if (mob instanceof Armadillo armadillo) Scutes.accelerate(armadillo);
            if (mob instanceof org.bukkit.entity.Animals animal && animal.isAdult()
                    && (animal instanceof Cow || animal instanceof Goat || animal instanceof MushroomCow)) fillContainers(mob);
            if (mob instanceof Shearable candidate && !(mob instanceof MushroomCow) && candidate.readyToBeSheared()) {
                shear.add(candidate);
            }
        }
        // Upstream breaks when the number already sheared is greater than four.
        Collections.shuffle(shear);
        for (int i = 0; i < Math.min(kind.limit, shear.size()); i++) {
            shear.get(i).shear(net.kyori.adventure.sound.Sound.Source.BLOCK);
        }
    }

    private static void fillContainers(Mob mob) {
        var world = mob.getWorld();
        for (var entity : world.getNearbyEntities(mob.getBoundingBox())) {
            if (!(entity instanceof Item item) || item.isDead()) continue;
            var stack = item.getItemStack();
            boolean bowl = stack.getType() == Material.BOWL && mob instanceof MushroomCow;
            if (!bowl && stack.getType() != Material.BUCKET) continue;
            while (stack.getAmount() > 0) {
                var output = ItemStack.of(bowl ? Material.MUSHROOM_STEW : Material.MILK_BUCKET);
                if (bowl && mob instanceof MushroomCow cow && cow.getVariant() == MushroomCow.Variant.BROWN
                        && cow.hasEffectsForNextStew()) {
                    output = ItemStack.of(Material.SUSPICIOUS_STEW);
                    output.editMeta(SuspiciousStewMeta.class, meta -> cow.getStewEffects()
                            .forEach(effect -> meta.addCustomEffect(effect, true)));
                }
                if (!world.dropItem(mob.getLocation().add(0, 1, 0), output).isValid()) break;
                if (output.getType() == Material.SUSPICIOUS_STEW) ((MushroomCow) mob).clearEffectsForNextStew();
                stack.setAmount(stack.getAmount() - 1);
            }
            if (stack.isEmpty()) item.remove();
            else item.setItemStack(stack);
        }
    }

    // Paper exposes rollUp(), but neither the scute timer nor the duration of the danger memory.
    private static final class Scutes {
        private static final Field TIME;
        private static final Method HANDLE, BRAIN, EXPIRY, REMEMBER, SCARED;
        private static final Object DANGER;
        static {
            try {
                HANDLE = Class.forName("org.bukkit.craftbukkit.entity.CraftArmadillo").getMethod("getHandle");
                var type = Class.forName("net.minecraft.world.entity.animal.armadillo.Armadillo");
                TIME = type.getField("scuteTime");
                SCARED = type.getMethod("isScared");
                BRAIN = type.getMethod("getBrain");
                var memory = Class.forName("net.minecraft.world.entity.ai.memory.MemoryModuleType");
                DANGER = memory.getField("DANGER_DETECTED_RECENTLY").get(null);
                EXPIRY = BRAIN.getReturnType().getMethod("getTimeUntilExpiry", memory);
                REMEMBER = BRAIN.getReturnType().getMethod("setMemoryWithExpiry", memory, Object.class, long.class);
            } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
        }

        static void accelerate(Armadillo mob) {
            long seed = Math.abs(mob.getUniqueId().getMostSignificantBits());
            boolean startle = !mob.isAdult() || mob.getTicksLived() > 10 && seed % 11 < Math.log(mob.getTicksLived());
            try {
                var armadillo = HANDLE.invoke(mob);
                if (mob.isAdult()) TIME.setInt(armadillo, Math.max(TIME.getInt(armadillo) / 2 - 20,
                        !startle || (boolean) SCARED.invoke(armadillo) ? 0 : 5));
                var brain = BRAIN.invoke(armadillo);
                if (startle && (long) EXPIRY.invoke(brain, DANGER) < 50) {
                    REMEMBER.invoke(brain, DANGER, true, 50L + (int) seed % 20);
                }
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    }
}
