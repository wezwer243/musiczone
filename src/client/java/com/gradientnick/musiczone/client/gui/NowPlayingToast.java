package com.gradientnick.musiczone.client.gui;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.gui.widget.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;

/**
 * 곡이 바뀔 때 화면 오른쪽 위에 몇 초 동안 뜨는 카드 ("♪ 지금 재생 · 구역" / 곡 제목).
 * HUD 렌더 콜백에서 매 프레임 그린다. 채팅을 어지럽히지 않으려고 채팅 알림 대신 기본값으로 쓴다.
 */
public final class NowPlayingToast {
    private static final long SHOW_MS = 4_000;
    private static final long ANIM_MS = 250;
    private static final int MAX_W = 200;
    private static final int MARGIN = 6;

    private String title = "";
    private String sub = "";
    private long shownAt = -1;

    /** 새 알림. 이미 떠 있으면 내용만 바꾸고 시간을 다시 잰다(미끄러져 들어오는 동작은 생략). */
    public void show(String title, String sub) {
        long now = Util.getMeasuringTimeMs();
        boolean visible = shownAt >= 0 && now - shownAt < SHOW_MS;
        this.title = title == null ? "" : title;
        this.sub = sub == null ? "" : sub;
        shownAt = visible ? now - ANIM_MS : now;
    }

    public void render(DrawContext ctx) {
        if (shownAt < 0) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden) return;
        long t = Util.getMeasuringTimeMs() - shownAt;
        if (t > SHOW_MS + ANIM_MS) {
            shownAt = -1;
            return;
        }
        // 들어올 때·나갈 때 오른쪽에서 미끄러지며 (ease-out)
        float p;
        if (t < ANIM_MS) p = t / (float) ANIM_MS;
        else if (t > SHOW_MS) p = 1f - (t - SHOW_MS) / (float) ANIM_MS;
        else p = 1f;
        p = 1f - (1f - p) * (1f - p);

        TextRenderer tr = mc.textRenderer;
        String head = "♪ " + Lang.t("toast.now_playing") + (sub.isEmpty() ? "" : " · " + sub);
        int textW = Math.max(tr.getWidth(head), tr.getWidth(title));
        int w = Math.min(MAX_W, textW + 16);
        int h = 28;
        int screenW = ctx.getScaledWindowWidth();
        int x = Math.round(screenW - MARGIN - w + (w + MARGIN) * (1f - p));
        // 상태 효과 아이콘(오른쪽 위)과 겹치지 않게 그 아래로
        int y = MARGIN + (mc.player != null && !mc.player.getStatusEffects().isEmpty() ? 50 : 0);

        int alpha = Math.round(0xE8 * p);
        Theme.rect(ctx, x, y, w, h, Theme.withAlpha(Theme.CARD, alpha));
        Theme.outline(ctx, x, y, w, h, Theme.withAlpha(Theme.PANEL_BORDER, Math.round(0x30 * p)));
        ctx.fill(x, y, x + 2, y + h, Theme.withAlpha(Theme.ACCENT, Math.round(0xFF * p)));
        int textAlpha = Math.max(0x08, Math.round(0xFF * p));
        Theme.textFit(ctx, tr, head, x + 8, y + 5, w - 12, Theme.withAlpha(Theme.ACCENT, textAlpha));
        Theme.textFit(ctx, tr, title, x + 8, y + 16, w - 12, Theme.withAlpha(Theme.TEXT, textAlpha));
    }
}
