package net.bailanya.cebotania.bauble;

import com.google.gson.JsonParser;
import net.bailanya.cebotania.listener.ManaRepair;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Upstream SortableTool items, in inventory order with a strict priority comparison. */
public final class CorrectionRing implements Runnable {
    private final BaubleEquipment equipment;

    private final ManaRepair mana;

    public CorrectionRing(BaubleEquipment equipment, ManaRepair mana) {
        this.mana = mana;
        this.equipment = equipment;
    }

    @Override
    public void run() {
        Bukkit.getOnlinePlayers().forEach(this::tick);
    }

    public void tick(Player player) {
        if (!equipment.hasEquipped(player, BaubleEquipment.CORRECTION_RING)
                || !RingNativeEffects.isDestroyingBlock(player)) return;
        var inventory = player.getInventory();
        var held = inventory.getItemInMainHand();
        Tool current = Tool.of(held);
        if (current == null) return;
        var hit = player.rayTraceBlocks(4.5, FluidCollisionMode.NEVER);
        if (hit == null || hit.getHitBlock() == null) return;
        Block block = hit.getHitBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        String customId = state == null || state.isEmpty() ? null : state.owner().value().id().asString();
        int best = current.priority(held, block, customId, mana);
        int bestSlot = -1;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (slot == inventory.getHeldItemSlot()) continue;
            var candidate = inventory.getItem(slot);
            Tool tool = Tool.of(candidate);
            if (tool == null) continue;
            int priority = tool.priority(candidate, block, customId, mana);
            if (priority > best) {
                best = priority;
                bestSlot = slot;
            }
        }
        if (bestSlot >= 0) {
            var replacement = inventory.getItem(bestSlot);
            inventory.setItem(bestSlot, held);
            inventory.setItemInMainHand(replacement);
        }
    }

    private enum Tool {
        PICK(Material.IRON_PICKAXE, "pickaxe"), AXE(Material.IRON_AXE, "axe"),
        SHOVEL(Material.IRON_SHOVEL, "shovel"), HOE(Material.IRON_HOE, "hoe"), SHEARS(Material.SHEARS, null);

        private static final Set<String> BOTANIA_GLASS = Set.of("botania:mana_glass", "botania:elf_glass",
                "botania:bifrost_perm", "botania:mana_glass_pane", "botania:elf_glass_pane", "botania:bifrost_pane");
        private static final int[] SHATTERER_RANK_THRESHOLDS = {10_000, 1_000_000, 10_000_000, 100_000_000, 1_000_000_000};
        private final ItemStack vanillaTool;
        private final Set<String> mineable = new HashSet<>();

        Tool(Material material, String tag) {
            vanillaTool = new ItemStack(material);
            if (tag == null) return;
            // CraftEngine carrier blocks do not have the mining tags of the original Botania blocks.
            try (var input = CorrectionRing.class.getResourceAsStream("/data/mineable/" + tag + ".json");
                 var reader = new InputStreamReader(java.util.Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
                JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("values")
                        .forEach(value -> mineable.add(value.getAsString()));
            } catch (IOException e) {
                throw new IllegalStateException("Could not load Botania mining tag " + tag, e);
            }
        }

        static Tool of(ItemStack stack) {
            return switch (BotaniaItems.idOf(stack)) {
                case "botania:manasteel_pick", "botania:elementium_pickaxe", "botania:terra_pick", "botania:glass_pickaxe" -> PICK;
                case "botania:manasteel_axe", "botania:elementium_axe", "botania:terra_axe" -> AXE;
                case "botania:manasteel_shovel", "botania:elementium_shovel" -> SHOVEL;
                case "botania:manasteel_hoe", "botania:elementium_hoe" -> HOE;
                case "botania:manasteel_shears", "botania:elementium_shears" -> SHEARS;
                default -> null;
            };
        }

        int priority(ItemStack stack, Block block, String customId, ManaRepair mana) {
            // CE tools can have a blanket default speed. Use the tool family's base effectiveness.
            boolean effective = customId == null ? block.getDestroySpeed(vanillaTool, false) > 1f : mineable.contains(customId);
            if (!effective) return -1;
            String id = BotaniaItems.idOf(stack);
            if (id.equals("botania:glass_pickaxe")) {
                boolean glass = customId == null ? block.getType().name().endsWith("GLASS")
                        || block.getType().name().endsWith("GLASS_PANE") : BOTANIA_GLASS.contains(customId);
                return glass ? Integer.MAX_VALUE : 0;
            }
            int base = id.startsWith("botania:terra_") ? 2000 : id.startsWith("botania:elementium_") ? 1100 : 1000;
            if (id.equals("botania:terra_pick")) {
                long stored = mana.stored(stack);
                for (int threshold : SHATTERER_RANK_THRESHOLDS) {
                    if (stored < threshold) break;
                    base += 10;
                }
            }
            return base + stack.getEnchantmentLevel(Enchantment.EFFICIENCY);
        }
    }
}
