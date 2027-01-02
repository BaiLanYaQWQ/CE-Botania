package net.bailanya.cebotania.block.lens;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** 名字与资源包中的 lens_ 后缀一致；同一属性组不能复合。 */
public enum Lens {
    NORMAL, SPEED, POWER(Group.POWER), TIME, EFFICIENCY, BOUNCE(Group.TOUCH),
    GRAVITY(Group.ORIENTATION), MINE(Group.TOUCH, Group.INTERACTION), DAMAGE(Group.DAMAGE),
    PHANTOM(Group.TOUCH), MAGNET(Group.ORIENTATION), EXPLOSIVE(Group.DAMAGE, Group.TOUCH, Group.INTERACTION),
    INFLUENCE, WEIGHT(Group.TOUCH, Group.INTERACTION), PAINT(Group.TOUCH, Group.INTERACTION),
    FIRE(Group.DAMAGE, Group.TOUCH, Group.INTERACTION), PISTON(Group.TOUCH, Group.INTERACTION),
    LIGHT(Group.TOUCH, Group.INTERACTION), WARP, REDIRECT(Group.TOUCH, Group.INTERACTION),
    FIREWORK(Group.TOUCH), FLARE(Group.CONTROL), MESSENGER(Group.POWER), TRIPWIRE(Group.CONTROL), STORM;

    private enum Group { POWER, ORIENTATION, TOUCH, INTERACTION, DAMAGE, CONTROL }
    private final int groups;
    private static final Map<String, Lens> IDS = new HashMap<>();
    static {
        for (var lens : values()) IDS.put("botania:lens_" + lens.name().toLowerCase(Locale.ROOT), lens);
    }

    Lens(Group... flags) {
        int bits = 0;
        for (Group flag : flags) bits |= 1 << flag.ordinal();
        groups = bits;
    }

    public static Lens of(ItemStack stack) { return IDS.get(BotaniaItems.idOf(stack)); }

    boolean combines(Lens other) {
        return this != NORMAL && other != null && other != NORMAL && this != other && (groups & other.groups) == 0;
    }

    /** 棱镜只改起始值，不按新起始值重填或裁掉束内已有魔力。 */
    public static final class Properties {
        public long startingMana;
        public int delay;
        public float loss, gravity;
        public int color;

        public Properties(long startingMana, int delay, float loss, int color) {
            this.startingMana = startingMana;
            this.delay = delay;
            this.loss = loss;
            this.color = color;
        }

        public float apply(Lens lens) {
            switch (lens) {
                case SPEED -> {
                    startingMana *= .75f;
                    delay /= 3f;
                    loss *= 2;
                    return 2;
                }
                case POWER -> {
                    startingMana = Math.min(Integer.MAX_VALUE, startingMana * 2);
                    loss *= 2;
                    return .85f;
                }
                case TIME -> {
                    delay *= 2.25f;
                    return .8f;
                }
                case GRAVITY -> {
                    gravity = .0015f;
                    delay *= 1.2f;
                }
                case EFFICIENCY -> {
                    loss /= 5;
                    delay *= 1.1f;
                }
                case MESSENGER -> {
                    startingMana /= 5;
                    delay = (int) Math.min(Integer.MAX_VALUE, delay * 3L);
                    return 3;
                }
                default -> { }
            }
            return 1;
        }
    }
}
