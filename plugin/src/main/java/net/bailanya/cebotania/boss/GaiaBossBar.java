package net.bailanya.cebotania.boss;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.util.GameEdition;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 盖亚专用血条；标题上的位图边框不改变任何原版血条资源。仅在服务端主线程使用。 */
final class GaiaBossBar {
    private static final Key FRAME_FONT = Key.key("botania", "gaia_boss_bar");
    private static final Key TITLE_FONT = Key.key("minecraft", "uniform");
    private static final TextColor TITLE_COLOR = TextColor.color(0xA2018C);
    private static final int JAVA_26_3_PROTOCOL = 777;

    private final Map<Player, BossBar> viewers = new LinkedHashMap<>();
    private final Component plainName;
    private final Component framedName;
    private float progress;

    GaiaBossBar(boolean hardMode) {
        plainName = Component.text(hardMode ? "盖亚守护者·强化" : "盖亚守护者");
        // 原版 26.3 标题在槽顶上方 9 像素处绘制，位图顶 = 标题 y + 7 - ascent。
        // 边框宽 185、步进 186，故左端位于中心 -93；透明窗从局部 (2, 3) 开始，
        // 在屏幕上恰好覆盖中心 -91 起的 182×5 原版进度槽。位图关闭阴影，避免阴影渗进槽内。
        // uniform 下汉字步进 9·5 / 9·7，间隔号步进 2。两组空白分别抵消 45 / 65，
        // 因此两个版本的标题总步进始终为 186，文字则回拨到中心 -22 / -32 处。
        framedName = Component.text()
                .append(Component.text(hardMode ? "\uE000\uE003" : "\uE000\uE001")
                        .font(FRAME_FONT).shadowColor(ShadowColor.none()))
                .append(plainName.font(TITLE_FONT).color(TITLE_COLOR))
                .append(Component.text(hardMode ? "\uE004" : "\uE002").font(FRAME_FONT))
                .build();
    }

    void addPlayer(Player player) {
        if (viewers.containsKey(player)) return;
        BossBar bar = BossBar.bossBar(nameFor(player), progress, BossBar.Color.PINK,
                BossBar.Overlay.PROGRESS, Set.of(BossBar.Flag.CREATE_WORLD_FOG));
        viewers.put(player, bar);
        player.showBossBar(bar);
    }

    void removePlayer(Player player) {
        BossBar bar = viewers.remove(player);
        if (bar != null) player.hideBossBar(bar);
    }

    List<Player> getPlayers() {
        return List.copyOf(viewers.keySet());
    }

    void setProgress(double progress) {
        this.progress = (float) progress;
        viewers.forEach((player, bar) -> {
            // 资源包可在战斗中加载完成；只更新标题，不重插 BossEvent（保留 HUD 中的顺序）。
            Component name = nameFor(player);
            if (bar.name() != name) bar.name(name);
            bar.progress(this.progress);
        });
    }

    void removeAll() {
        viewers.forEach(Player::hideBossBar);
        viewers.clear();
    }

    private Component nameFor(Player player) {
        // 对未知版式及未成功加载包的客户端保留普通血条，避免显示私用区缺字。
        if (!player.hasResourcePack() || player.getProtocolVersion() != JAVA_26_3_PROTOCOL) return plainName;
        var user = BukkitCraftEngine.instance().networkManager().getOnlineUser(player.getUniqueId());
        return user != null && user.gameEdition() == GameEdition.JAVA ? framedName : plainName;
    }
}
