package net.bailanya.cebotania.recipe;

import java.util.List;

public record Brew(String id, int mana, int color, boolean pendant, boolean incense, List<Ingredient> ingredients, List<Effect> effects) {
    public record Effect(String type, int duration, int amplifier) {}
}
