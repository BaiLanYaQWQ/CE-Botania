package net.bailanya.cebotania.bauble;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** Personal flight HUD built from vanilla bars so it can coexist with action-bar messages. */
final class FlugelHud {
    private final BossBar flight = BossBar.bossBar(
            Component.translatable("botania.item.flight_tiara", "天翼族之冠"),
            1, BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_10);
    private final BossBar dash = BossBar.bossBar(
            Component.translatable("botania.hud.flight_dash", "冲刺冷却"),
            1, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
    private boolean visible;
    private boolean dashVisible;

    void update(Player player, float remainingFlight, float remainingDash) {
        flight.progress(remainingFlight);
        if (!visible) {
            player.showBossBar(flight);
            visible = true;
        }
        if (remainingDash > 0) {
            dash.progress(remainingDash);
            if (!dashVisible) {
                player.showBossBar(dash);
                dashVisible = true;
            }
        } else if (dashVisible) {
            player.hideBossBar(dash);
            dashVisible = false;
        }
    }

    void hide(Player player) {
        if (dashVisible) player.hideBossBar(dash);
        if (visible) player.hideBossBar(flight);
        dashVisible = false;
        visible = false;
    }
}
