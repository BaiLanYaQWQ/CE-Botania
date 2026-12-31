package net.bailanya.cebotania.block;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A single bitmap glyph lets the vanilla client blend the supplied RGBA texture at any opacity. */
final class ManaSprite {
    private static final Key FONT = Key.key("botania:mana_burst");
    static final char WISP = '\uE000';
    static final char SPARKLE = '\uE001';

    private ManaSprite() {}

    static Component glyph(int code, int rgb) {
        return Component.text(String.valueOf((char) code), TextColor.color(rgb)).font(FONT);
    }

    static TextDisplay spawn(Location at, Component glyph, int opacity, float diameter) {
        return at.getWorld().spawn(at, TextDisplay.class, display -> {
            display.setPersistent(false);
            display.setBillboard(Display.Billboard.CENTER);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTeleportDuration(1);
            display.setDefaultBackground(false);
            display.setBackgroundColor(Color.fromARGB(0));
            display.setShadowed(false);
            display.setSeeThrough(false);
            display.text(glyph);
            display.setTextOpacity((byte) opacity);
            resize(display, diameter, 0);
        });
    }

    static void resize(TextDisplay display, float diameter, int ticks) {
        // A glyph is 8 px wide. Its centre is 5 px above the display origin.
        float scale = diameter * 5;
        DeviceController.pose(display, new Vector3f(0, -.125f * scale, 0), new Quaternionf(), new Vector3f(scale), ticks);
    }
}
