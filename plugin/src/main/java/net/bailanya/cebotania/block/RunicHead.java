package net.bailanya.cebotania.block;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

final class RunicHead {
    private static final Pattern URL = Pattern.compile("https?://(?!bugs\\.|education\\.|feedback\\.)\\w+\\.(?:minecraft\\.net|mojang\\.com)/[^\\s]+");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");

    static ResolvableProfile profile(List<ItemStack> slots) {
        var plain = PlainTextComponentSerializer.plainText();
        for (var stack : slots) {
            if (stack.getType() == Material.NAME_TAG) {
                var name = stack.getItemMeta().customName();
                if (name == null || plain.serialize(name).isBlank()) return null;
                try {
                    return ResolvableProfile.resolvableProfile().name(plain.serialize(name)).build();
                } catch (IllegalArgumentException invalidName) {
                    return null;
                }
            }
            if (stack.getType() != Material.WRITTEN_BOOK || !(stack.getItemMeta() instanceof BookMeta book)
                    || !book.hasAuthor() || !book.hasTitle() || book.getTitle().isBlank()) continue;
            for (int i = 1; i <= Math.min(2, book.getPageCount()); i++) {
                String texture = textureUrl(plain.serialize(book.page(i)));
                if (texture == null) continue;
                var skin = new JsonObject();
                skin.addProperty("url", texture);
                var textures = new JsonObject();
                textures.add("SKIN", skin);
                var payload = new JsonObject();
                payload.add("textures", textures);
                String encoded = Base64.getEncoder().encodeToString(payload.toString().getBytes(StandardCharsets.UTF_8));
                var builder = ResolvableProfile.resolvableProfile()
                        .uuid(UUID.nameUUIDFromBytes(encoded.getBytes(StandardCharsets.UTF_8)))
                        .addProperty(new ProfileProperty("textures", encoded));
                // A book title may contain characters the modern profile name component rejects.
                try { builder.name(book.getTitle()); } catch (IllegalArgumentException ignored) { }
                return builder.build();
            }
        }
        return null;
    }

    private static String textureUrl(String page) {
        if (HASH.matcher(page).matches()) return "https://textures.minecraft.net/texture/" + page;
        if (URL.matcher(page).matches()) return page;
        if (page.length() < 100) return null;
        try {
            String json = new String(Base64.getDecoder().decode(page), StandardCharsets.UTF_8);
            var skin = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("textures").getAsJsonObject("SKIN");
            String url = skin.get("url").getAsString();
            return URL.matcher(url).matches() ? url : null;
        } catch (RuntimeException invalidPage) {
            return null;
        }
    }
}
