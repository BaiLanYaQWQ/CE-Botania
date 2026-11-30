package net.bailanya.cebotania.bauble;

import org.bukkit.NamespacedKey;

/** The first two slots keep the exact 1.0.3 storage keys and menu positions. */
enum BaubleSlot {
    FIRST_RING("ring_0", 3, "ring", "戒指槽 1"), SECOND_RING("ring_1", 5, "ring", "戒指槽 2"),
    BELT("belt", 1, "belt", "腰带槽"), NECKLACE("necklace", 7, "necklace", "项链槽"),
    HEAD("head", 0, "head", "头部槽"),
    FACE("face", 2, "face", "面部槽"),
    BODY("body", 4, "body", "身体槽"),
    CHARM("charm", 6, "charm", "护符槽");

    static final BaubleSlot[] ALL = values();
    final NamespacedKey itemKey;
    final NamespacedKey idKey;
    final NamespacedKey ownerKey;
    final int menuIndex;
    final NamespacedKey emptyModel;
    final String label;

    BaubleSlot(String key, int menuIndex, String icon, String label) {
        this.itemKey = new NamespacedKey("cebotania", key);
        this.idKey = new NamespacedKey("cebotania", key + "_id");
        this.ownerKey = new NamespacedKey("cebotania", key + "_owner");
        this.menuIndex = menuIndex;
        this.emptyModel = new NamespacedKey("botania", "gui/baubles/" + icon);
        this.label = label;
    }

    boolean accepts(String id) {
        return switch (this) {
            case FIRST_RING, SECOND_RING -> BaubleEquipment.isRingId(id);
            case BELT -> TravelSash.fromId(id) != null || BaubleEquipment.KNOCKBACK_BELT.equals(id);
            case HEAD -> FlugelTiara.ID.equals(id);
            case FACE -> Spectator.ID.equals(id);
            case BODY -> ThirdEye.ID.equals(id);
            case CHARM -> TinyPlanet.ID.equals(id);
            case NECKLACE -> net.bailanya.cebotania.brew.BrewItems.PENDANT.equals(id) || BaubleEquipment.FIRE_PENDANT.equals(id) || BaubleEquipment.CRIMSON_PENDANT.equals(id)
                    || BaubleEquipment.SNOWFLAKE_PENDANT.equals(id) || CloudAmulets.jumpLimit(id) > 0;
        };
    }
}
