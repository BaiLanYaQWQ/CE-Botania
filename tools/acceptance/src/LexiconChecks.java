package acceptance;

import net.bailanya.cebotania.lexicon.Lexicon;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.HashSet;
import java.util.List;

final class LexiconChecks {
    private static final Key ICONS = Key.key("botania:lexicon_index");
    private static final Key PICTURES = Key.key("botania:lexicon");

    private static int linkedIcons(Component node, boolean linked) {
        var click = node.clickEvent();
        if (click != null) {
            require(click.payload() instanceof ClickEvent.Payload.Custom custom
                            && custom.key().namespace().equals("cebotania")
                            && (custom.key().value().equals("lexicon") || custom.key().value().startsWith("lexicon/")),
                    "Index link would close the book: " + click);
        }
        boolean clickable = linked || click != null;
        int icons = ICONS.equals(node.font()) && clickable ? 1 : 0;
        for (var child : node.children()) icons += linkedIcons(child, clickable);
        return icons;
    }

    private static void checkIndex(ItemStack book, int expected) {
        var meta = (BookMeta) book.getItemMeta();
        require(meta.getPageCount() > 0 && meta.getPageCount() <= 100, "Index page count");
        int icons = meta.pages().stream().mapToInt(p -> linkedIcons(p, false)).sum();
        require(icons == expected, "Clickable index icons " + icons + "/" + expected);
    }

    static String run(Lexicon lexicon) {
        require(lexicon.categories().size() == 11 && !lexicon.catalog().isEmpty(), "Missing chapters");
        checkIndex(lexicon.contentsBook(false), lexicon.categories().size() + 1);
        checkIndex(lexicon.contentsBook(true), lexicon.catalog().size());
        var glyphs = new HashSet<String>();
        int entries = 0;
        int illustrations = 0;
        int multiVolume = 0;
        int checkedIndexes = 0;
        for (var section : List.of(lexicon.categories(), lexicon.catalog())) {
            for (var category : section) {
                checkIndex(lexicon.categoryBook(category), category.entries().size());
                checkedIndexes += category.entries().size();
                for (var entry : category.entries()) {
                    if (!category.catalog()) entries++;
                    int pages = 0;
                    int recipePages = 0;
                    int volumes = lexicon.volumeCount(entry);
                    if (volumes > 1) multiVolume++;
                    for (int volume = 0; volume < volumes; volume++) {
                        var book = (BookMeta) lexicon.entryBook(category, entry, volume).getItemMeta();
                        require(book.getPageCount() <= 100, "Oversized volume " + entry.id());
                        pages += book.getPageCount() - 1;
                        linkedIcons(book.pages().getLast(), false); // return links and cross-volume navigation
                        for (var page : book.pages()) {
                            for (var child : page.children()) {
                                if (!PICTURES.equals(child.font())) continue;
                                var glyph = ((TextComponent) child).content();
                                if (glyph.codePointAt(0) < 0xe100) illustrations++;
                                else {
                                    glyphs.add(glyph);
                                    recipePages++;
                                    if (entry.id().equals("basics_apothecary")) {
                                        require(glyph.equals("\ue101") && page.equals(book.pages().get(7)),
                                                "Wrong apothecary recipe");
                                        require(book.pages().getFirst().children().stream().anyMatch(c ->
                                                ClickEvent.changePage(8).equals(c.clickEvent())), "Recipe shortcut");
                                    }
                                }
                            }
                        }
                    }
                    require(pages == entry.pages().size(), "Lost pages in " + entry.id());
                    if (entry.id().equals("basics_apothecary")) require(recipePages == 1, "Apothecary variants");
                }
            }
        }
        require(entries == 246 && illustrations == 17 && glyphs.size() >= 900 && multiVolume > 0,
                "Book coverage " + entries + "/" + illustrations + "/" + glyphs.size() + "/" + multiVolume);
        return "entries=" + entries + " illustrations=" + illustrations + " recipes=" + glyphs.size()
                + " clickable_entry_icons=" + checkedIndexes + " multi_volume=" + multiVolume + " apothecary=cobblestone navigation=custom_click";
    }

    private static void require(boolean condition, String error) {
        if (!condition) throw new IllegalStateException(error);
    }
}
