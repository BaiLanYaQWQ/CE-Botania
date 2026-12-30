package net.bailanya.cebotania.lexicon;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Upstream chapters, entries and illustrations rendered inside vanilla written books. */
public final class Lexicon {
    private static final Key PICTURES = Key.key("botania:lexicon");
    static final Key OPEN = Key.key("cebotania:lexicon");
    private static final Key ICONS = Key.key("botania:lexicon_index");
    private static final int PAGES_PER_VOLUME = 96;

    public record Entry(String id, String title, String icon, List<Component> pages) {}
    public record Category(String id, String name, String icon, List<Entry> entries, boolean catalog) {}

    private final List<Category> categories = new ArrayList<>();

    private final List<Category> catalog = new ArrayList<>();
    private String catalogIcon;

    public List<Category> catalog() {
        return List.copyOf(catalog);
    }

    public List<Category> categories() {
        return List.copyOf(categories);
    }

    // —— 加载 ——

    public static Lexicon load(ClassLoader loader) {
        Lexicon lexicon = new Lexicon();
        try (InputStream in = loader.getResourceAsStream("data/lexicon/lexicon.json")) {
            if (in == null) {
                return lexicon;
            }
            JsonObject root = JsonParser.parseReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            lexicon.catalogIcon = root.get("catalogIcon").getAsString();
            for (var key : List.of("categories", "catalog")) {
                boolean catalog = key.equals("catalog");
                var destination = catalog ? lexicon.catalog : lexicon.categories;
                for (JsonElement element : root.getAsJsonArray(key)) {
                    JsonObject category = element.getAsJsonObject();
                    List<Entry> entries = new ArrayList<>();
                    for (JsonElement e : category.getAsJsonArray("entries")) {
                        JsonObject entry = e.getAsJsonObject();
                        List<Component> pages = new ArrayList<>();
                        for (JsonElement p : entry.getAsJsonArray("pages")) {
                            pages.add(renderPage(p.getAsJsonObject()));
                        }
                        entries.add(new Entry(entry.get("id").getAsString(), entry.get("title").getAsString(),
                                entry.get("iconGlyph").getAsString(), List.copyOf(pages)));
                    }
                    destination.add(new Category(category.get("id").getAsString(), category.get("name").getAsString(),
                            category.get("iconGlyph").getAsString(), List.copyOf(entries), catalog));
                }
            }
        } catch (Exception e) {
            // 数据坏了不影响服务器启动，只是辞典打不开
            Bukkit.getLogger().warning("[植物魔法] 辞典数据加载失败：" + e);
        }
        return lexicon;
    }

    private static Component renderPage(JsonObject page) {
        String text = page.get("text").getAsString();
        Component body = page.has("translation")
                ? Component.translatable(page.get("translation").getAsString(), text)
                : Component.text(text);
        if (page.has("glyph")) {
            var picture = Component.text(page.get("glyph").getAsString(), NamedTextColor.WHITE).font(PICTURES);
            var illustrated = Component.empty();
            boolean recipe = page.get("type").getAsString().equals("recipe");
            if (recipe) {
                illustrated = illustrated.append(Component.text(page.get("title").getAsString(), NamedTextColor.DARK_GREEN))
                        .append(Component.text("\n\n"));
            }
            return illustrated.append(picture).append(Component.text("\n".repeat(recipe ? 8 : 9))).append(body);
        }
        if (page.has("recipePage")) {
            return body.append(Component.text("\n\n")).append(Component.text("查看合成配方 ›", NamedTextColor.DARK_GREEN)
                    .clickEvent(ClickEvent.changePage(page.get("recipePage").getAsInt())));
        }
        return body;
    }

    public String summary() {
        int entries = this.categories.stream().mapToInt(c -> c.entries().size()).sum();
        int pages = this.categories.stream()
                .flatMap(c -> c.entries().stream())
                .mapToInt(e -> e.pages().size()).sum();
        return "辞典 " + this.categories.size() + " 章 / " + entries + " 词条 / " + pages + " 页";
    }

    public void openCategories(Player player) {
        if (categories.isEmpty()) {
            player.sendMessage(Component.text("辞典数据没有加载。", NamedTextColor.RED));
            return;
        }
        player.openBook(contentsBook(false));
    }

    public ItemStack contentsBook(boolean recipes) {
        var links = new ArrayList<Component>();
        for (var c : recipes ? catalog : categories) {
            links.add(iconLink(c.icon(), c.name(), c.id()));
        }
        if (!recipes) links.add(iconLink(catalogIcon, "配方索引", "recipes"));
        return indexBook(recipes ? "配方索引" : "植物魔法辞典", links, recipes ? link("‹ 总目录") : null);
    }

    public ItemStack categoryBook(Category category) {
        var links = category.entries().stream().map(e -> iconLink(e.icon(), e.title(), category.id(), e.id())).toList();
        return indexBook(category.name(), links, category.catalog() ? link("‹ 配方索引", "recipes") : link("‹ 总目录"));
    }

    public void navigate(Player player, String[] path) {
        if (path.length == 1 && path[0].equals("recipes")) {
            player.openBook(contentsBook(true));
            return;
        }
        if (path.length > 0 && path.length <= 3) {
            for (var section : List.of(categories, catalog)) {
                for (var category : section) {
                    if (!category.id().equals(path[0])) continue;
                    if (path.length == 1) {
                        player.openBook(categoryBook(category));
                        return;
                    }
                    int volume = 0;
                    if (path.length == 3) {
                        try {
                            volume = Integer.parseInt(path[2]);
                        } catch (NumberFormatException invalid) {
                            break;
                        }
                    }
                    for (var entry : category.entries()) {
                        if (entry.id().equals(path[1]) && volume >= 0 && volume < volumeCount(entry)) {
                            player.openBook(entryBook(category, entry, volume));
                            return;
                        }
                    }
                }
            }
        }
        openCategories(player);
    }

    public int volumeCount(Entry entry) {
        return Math.max(1, Math.ceilDiv(entry.pages().size(), PAGES_PER_VOLUME));
    }

    public ItemStack entryBook(Category category, Entry entry, int volume) {
        int start = volume * PAGES_PER_VOLUME;
        int end = Math.min(start + PAGES_PER_VOLUME, entry.pages().size());
        var pages = new ArrayList<>(entry.pages().subList(start, end));
        var navigation = Component.text(entry.title(), NamedTextColor.DARK_GREEN);
        if (end < entry.pages().size()) {
            navigation = navigation.append(Component.text("\n\n")).append(link("继续阅读 ›", category.id(), entry.id(), Integer.toString(volume + 1)));
        }
        if (volume > 0) {
            navigation = navigation.append(Component.newline()).append(link("‹ 上一册", category.id(), entry.id(), Integer.toString(volume - 1)));
        }
        pages.add(navigation.append(Component.text("\n\n")).append(link("‹ " + category.name(), category.id()))
                .append(Component.newline()).append(link("‹ 总目录")));
        return book(entry.title(), pages);
    }

    // A custom click keeps BookViewScreen open while the server sends the destination book.
    private static ClickEvent<?> openLink(String... path) {
        return ClickEvent.custom(path.length == 0 ? OPEN
                : Key.key(OPEN.namespace(), OPEN.value() + "/" + String.join("/", path)));
    }

    private static Component link(String label, String... path) {
        return Component.text(label, NamedTextColor.DARK_GREEN).clickEvent(openLink(path));
    }

    private static Component iconLink(String icon, String label, String... path) {
        // Leave 16 pixels for the pictogram and its margin in a 114-pixel book line.
        int end = 0;
        int width = 0;
        for (int cp : label.codePoints().toArray()) {
            int advance = cp < 128 ? 6 : 9;
            if (width + advance > 91) break;
            width += advance;
            end += Character.charCount(cp);
        }
        var display = end == label.length() ? label : label.substring(0, end) + "…";
        return Component.empty().clickEvent(openLink(path))
                .hoverEvent(HoverEvent.showText(Component.text(label)))
                .append(Component.text(icon, NamedTextColor.WHITE).font(ICONS))
                .append(Component.text(" " + display, NamedTextColor.DARK_GREEN));
    }

    private static ItemStack indexBook(String title, List<Component> links, Component back) {
        var pages = new ArrayList<Component>();
        int rows = back == null ? 6 : 5;
        for (int i = 0; i < links.size(); i += rows) {
            var page = Component.text(title, NamedTextColor.DARK_RED);
            for (var link : links.subList(i, Math.min(i + rows, links.size()))) {
                page = page.append(Component.text("\n\n")).append(link);
            }
            if (back != null) page = page.append(Component.text("\n\n")).append(back);
            pages.add(page);
        }
        return book(title, pages);
    }

    private static ItemStack book(String title, List<Component> pages) {
        var stack = new ItemStack(Material.WRITTEN_BOOK);
        var meta = (BookMeta) stack.getItemMeta();
        meta.setTitle(title);
        meta.setAuthor("Vazkii");
        meta.pages(pages);
        stack.setItemMeta(meta);
        return stack;
    }
}
