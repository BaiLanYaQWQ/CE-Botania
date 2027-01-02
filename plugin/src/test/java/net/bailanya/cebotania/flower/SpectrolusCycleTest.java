package net.bailanya.cebotania.flower;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.DyeColor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.bukkit.DyeColor.*;
import static org.junit.jupiter.api.Assertions.*;

class SpectrolusCycleTest {
    @Test void seedOrderAndWrap() {
        var colors = SpectrolusCycle.defaultSequence(0L);
        assertEquals(List.of(WHITE, YELLOW, BLUE, GREEN, ORANGE, RED, CYAN, BROWN,
                BLACK, LIGHT_GRAY, GRAY, MAGENTA, LIME, PINK, PURPLE, LIGHT_BLUE), colors);
        assertNotEquals(colors, SpectrolusCycle.defaultSequence(1L));
        var cycle = new SpectrolusCycle();
        cycle.restore(colors, null, null);
        assertEquals(0, cycle.consume(BLUE, 1200));
        for (DyeColor color : colors) {
            assertEquals(color, cycle.color());
            assertEquals(1200, cycle.consume(color, 1200));
        }
        assertEquals(WHITE, cycle.color());
    }

    @Test void customSequenceSurvivesSaveAndReload() {
        var cycle = new SpectrolusCycle();
        var colors = List.of(RED, BLUE, LIGHT_GRAY);
        cycle.restore(colors, BLUE, null);
        assertEquals(5000, cycle.consume(BLUE, 5000));
        var tag = new CompoundTag();
        cycle.save(tag);
        assertArrayEquals(new byte[]{14, 11, 8}, tag.getByteArray("colors"));
        assertEquals(8, tag.getByte("nextColor"));
        var restored = new SpectrolusCycle();
        restored.load(tag);
        assertEquals(colors, restored.sequence(null));
        assertEquals(1, restored.consume(LIGHT_GRAY, 1));
        assertEquals(RED, restored.color());
    }

    @Test void customSequenceUsesFirstMatchingPosition() {
        var cycle = new SpectrolusCycle();
        cycle.restore(List.of(RED, BLUE, RED, ORANGE), RED, null);
        cycle.consume(RED, 1200);
        cycle.consume(BLUE, 1200);
        cycle.consume(RED, 1200);
        assertEquals(BLUE, cycle.color());
        cycle.restore(List.of(BROWN), null, null);
        assertEquals(1200, cycle.consume(BROWN, 1200));
        assertEquals(BROWN, cycle.color());
    }
}
