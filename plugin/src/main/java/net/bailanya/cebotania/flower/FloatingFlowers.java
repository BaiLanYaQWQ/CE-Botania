package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.FurniturePlaceEvent;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** CE persists the hitbox and handles drops. The animated display is rebuilt on chunk load. */
public final class FloatingFlowers implements Listener, Runnable {
    private static final int STEP = 4;
    private static final org.bukkit.NamespacedKey FURNITURE_ID =
            new org.bukkit.NamespacedKey("craftengine", "furniture_id");
    private final Plugin plugin;
    private final Map<UUID, Flower> flowers = new HashMap<>();

    public FloatingFlowers(Plugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(FurniturePlaceEvent event) { schedule(event.furniture().baseEntity()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(FurnitureBreakEvent event) { forget(event.furniture().baseEntity()); }

    @EventHandler
    public void onLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) if (entity instanceof ItemDisplay) schedule(entity);
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) if (entity instanceof ItemDisplay) forget(entity);
    }

    @EventHandler
    public void onStart(ServerLoadEvent event) { refresh(); }

    @EventHandler
    public void onReload(CraftEngineReloadEvent event) { refresh(); }

    private void refresh() {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            close();
            for (var world : Bukkit.getWorlds()) {
                for (var display : world.getEntitiesByClass(ItemDisplay.class)) register(display);
            }
        }, 3L);
    }

    private void schedule(Entity entity) {
        // CE registers chunk metadata after Bukkit publishes the entity list.
        Bukkit.getScheduler().runTaskLater(plugin, () -> register(entity), 2L);
    }

    private void register(Entity entity) {
        if (!entity.isValid() || flowers.containsKey(entity.getUniqueId())) return;
        // CE 26.9.2 retains the metadata of furniture whose definition was removed.
        var retired = entity.getPersistentDataContainer().get(FURNITURE_ID,
                org.bukkit.persistence.PersistentDataType.STRING);
        if (retired != null && retired.startsWith("botania:") && retired.endsWith("_floating_flower")
                && CraftEngineFurniture.byId(net.momirealms.craftengine.core.util.Key.of(retired)) == null) {
            var refund = BotaniaItems.create(retired.replace("_floating_flower", "_shiny_flower"));
            if (refund != null) {
                entity.getWorld().dropItem(entity.getLocation().add(0, .5, 0), refund);
                entity.remove();
            }
            return;
        }
        if (!CraftEngineFurniture.isFurniture(entity)) return;
        var furniture = CraftEngineFurniture.getLoadedFurnitureByMetaEntity(entity);
        if (furniture == null || !"botania".equals(furniture.id().namespace())) return;
        String id = furniture.id().value();
        if (!id.startsWith("floating_")) return;
        String name = id.substring("floating_".length());
        if (!FlowerType.isFunctional(name)) return;
        Block block = furniture.location().getBlock();
        int seed = (block.getY() + block.getZ() * 31) * 31 + block.getX();
        var flower = new Flower(entity, block, name, new Random(seed).nextInt(1000));
        flowers.put(entity.getUniqueId(), flower);
        if ("bergamute".equals(name)) BotaniaRuntime.tickBus().bergamute(entity.getUniqueId(), block);
    }

    private void forget(Entity entity) {
        Flower old = flowers.remove(entity.getUniqueId());
        if (old != null) old.close();
    }

    @Override public void run() {
        flowers.values().removeIf(flower -> {
            if (!flower.anchor.isValid() || !CraftEngineFurniture.isFurniture(flower.anchor)) {
                flower.close();
                return true;
            }
            flower.tick();
            return false;
        });
    }

    public void close() {
        flowers.values().forEach(Flower::close);
        flowers.clear();
    }

    private static final class Flower {
        final Entity anchor;
        final Block block;
        final String name;
        final FlowerType type;
        final int phase;
        ItemDisplay display;
        int ticks;

        Flower(Entity anchor, Block block, String name, int phase) {
            this.anchor = anchor;
            this.block = block;
            this.name = name;
            this.type = FlowerType.byId(name);
            this.phase = phase;
        }

        void tick() {
            if (ticks++ % STEP == 0) {
                long time = block.getWorld().getGameTime() + phase;
                if (display == null || !display.isValid()) {
                    display = block.getWorld().spawn(block.getLocation().add(.5, .5, .5), ItemDisplay.class, d -> {
                        d.setPersistent(false);
                        d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                        d.setItemStack(BotaniaItems.create("botania:floating_" + name));
                        d.setBrightness(new Display.Brightness(15, 15));
                        d.setTransformation(pose(time));
                        d.setInterpolationDuration(STEP);
                    });
                } else {
                    display.setTransformation(pose(time));
                    display.setInterpolationDelay(0);
                }
            }
            if ("magnet_suppression".equals(type.logic)) {
                int range = name.endsWith("_chibi") ? SolegnoliaIndex.CHIBI_RANGE : SolegnoliaIndex.RANGE;
                BotaniaRuntime.tickBus().updateFloatingSolegnolia(anchor.getUniqueId(), block,
                        block.getBlockPower() > 0 ? 0 : range);
            } else if (ticks % type.intervalTicks == 0) {
                FunctionalFlowers.pulse(block, type);
            }
        }

        void close() {
            if (display != null) display.remove();
            var bus = BotaniaRuntime.tickBus();
            if (bus != null && "bergamute".equals(name)) bus.bergamute(anchor.getUniqueId(), null);
            if (bus != null) bus.updateFloatingSolegnolia(anchor.getUniqueId(), block, 0);
        }
    }

    // FloatingFlowerBlockEntityRenderer uses a corner origin. ItemDisplay uses the centre.
    static Transformation pose(long time) {
        float yaw = (float) Math.toRadians(-.5 * (time % 720));
        float pitch = (float) Math.toRadians(4 * Math.sin(time * .04));
        var rotation = new Quaternionf().rotateY(yaw).rotateX(pitch).rotateY((float) (Math.PI / 2));
        var offset = new Vector3f(.5f, .5f, .5f).rotate(rotation)
                .add(new Vector3f(-.5f, (float) (.1 * Math.sin(time * .05)), .5f).rotateY(yaw))
                .sub(0, .5f, 0);
        return new Transformation(offset, rotation, new Vector3f(1), new Quaternionf());
    }
}
