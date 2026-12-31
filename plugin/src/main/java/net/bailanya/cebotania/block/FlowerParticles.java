package net.bailanya.cebotania.block;

import net.bailanya.cebotania.flower.FlowerLogic;
import org.bukkit.DyeColor;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/** Work cues and fill-level sparkles share at most one temporary sprite per generating flower. */
final class FlowerParticles {
    private TextDisplay sprite;
    private int age;
    private int color;
    private boolean wisp;
    private boolean wasGenerating;

    FlowerParticles(String id) {
        color = switch (id) {
            case "narslimmus" -> 0x71C373;
            case "shulk_me_not" -> 0x815598;
            case "dandelifeon" -> 0x9C0A7E;
            case "endoflame" -> 0x785000;
            case "hydroangeas" -> 0x532FE0;
            case "thermalily" -> 0xD03C00;
            case "entropinnyum" -> 0xCB0000;
            case "kekimurus" -> 0x935D28;
            case "gourmaryllis" -> 0xD3D604;
            case "munchdew" -> 0x79C42F;
            case "rosa_arcana" -> 0xFF8EF8;
            case "rafflowsia" -> 0x502C76;
            default -> 0xF9FFFE;
        };
    }

    void consumed(Block flower, FlowerLogic.Consumed input) {
        var world = flower.getWorld();
        if (input.tnt != null) {
            world.spawnParticle(Particle.EXPLOSION, input.tnt.getLocation(), 1, 0, 0, 0, 0);
        } else if (input.entity instanceof Item item) {
            crumbs(flower, item.getItemStack());
        } else if (input.block != null) {
            var material = input.block.getType();
            if (material.name().endsWith("_WOOL")) {
                color = DyeColor.valueOf(material.name().replace("_WOOL", "")).getColor().asRGB();
            }
            if (material.isItem()) crumbs(flower, ItemStack.of(material));
        }
    }

    private void crumbs(Block flower, ItemStack food) {
        flower.getWorld().spawnParticle(Particle.ITEM, flower.getLocation().add(.5, .72, .5),
                5, .1, .08, .1, .035, food);
    }

    void tick(Block flower, String id, boolean generating, long mana, long capacity) {
        var random = ThreadLocalRandom.current();
        var world = flower.getWorld();
        boolean started = generating && !wasGenerating;
        wasGenerating = generating;
        if (sprite != null) animate();
        if (generating && id.equals("endoflame") && (started || random.nextInt(10) == 0)) {
            world.spawnParticle(Particle.FLAME, flower.getLocation().add(.5, .7, .5), 1, .06, 0, .06, 0);
        }
        if (sprite != null) return;
        boolean hot = id.equals("thermalily");
        boolean fluid = hot || id.equals("hydroangeas");
        boolean burn = generating && fluid && (started || random.nextInt(8) == 0);
        // Use the upstream fill ratio. Skip ambient flicker in chunks nobody is watching.
        if (!started && !burn && (mana <= 0 || random.nextDouble() >= mana / (3.5 * capacity)
                || world.getPlayersSeeingChunk(flower.getX() >> 4, flower.getZ() >> 4).isEmpty())) return;
        age = 0;
        wisp = burn;
        if (burn) {
            var at = flower.getLocation().add(random.nextDouble(.4, .6),
                    (hot ? .9 : .55) + random.nextDouble(-.1, .1), random.nextDouble(.4, .6));
            sprite = ManaSprite.spawn(at, ManaSprite.glyph(ManaSprite.WISP, hot ? 0xB30D0D : 0x0D0DB3), 155, .15f);
            sprite.setTeleportDuration(8);
            sprite.teleport(at.add(0, random.nextDouble(.04, .13), 0));
        } else {
            var at = flower.getLocation().add(random.nextDouble(.25, .75), random.nextDouble(.5, 1),
                    random.nextDouble(.25, .75));
            sprite = ManaSprite.spawn(at, ManaSprite.glyph(ManaSprite.SPARKLE, color), 191, random.nextFloat(.09f, .25f));
        }
    }

    private void animate() {
        int lifetime = wisp ? 8 : 15;
        if (!sprite.isValid() || ++age >= lifetime) {
            clear();
            return;
        }
        if (age == 1) ManaSprite.resize(sprite, .015f, lifetime - 1);
        if (!wisp && age % 4 == 0) sprite.text(ManaSprite.glyph(ManaSprite.SPARKLE + age / 4, color));
    }

    void clear() {
        if (sprite != null) sprite.remove();
        sprite = null;
    }
}
