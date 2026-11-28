package com.gradientnick.musiczone.client.gui.widget;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** 색과 공통 그리기. 색은 모두 ARGB. 바닐라 텍스처 없이 사각형과 글자만으로 그린다. */
public final class Theme {
    private Theme() {}

    // 바탕
    public static final int SCRIM = 0x90000000;
    public static final int PANEL = 0xD0161A1F;
    public static final int PANEL_BORDER = 0x30FFFFFF;
    public static final int CARD = 0xFF1D2228;
    public static final int CARD_BORDER = 0x20FFFFFF;
    public static final int DIVIDER = 0x18FFFFFF;
    public static final int HEADER = 0xF0111418;

    // 강조
    public static final int ACCENT = 0xFF3DDC84;
    public static final int ACCENT_HOVER = 0xFF5AE89A;
    public static final int ACCENT_DARK = 0xFF1F7A48;
    public static final int ACCENT_TINT = 0x2A3DDC84;
    public static final int DANGER = 0xFFE5534B;
    public static final int DANGER_HOVER = 0xFFF06A62;
    public static final int WARN = 0xFFE3B341;

    // 글자
    public static final int TEXT = 0xFFE9EDF1;
    public static final int TEXT_DIM = 0xFF9BA5AF;
    public static final int TEXT_MUTED = 0xFF66707A;
    public static final int TEXT_ON_ACCENT = 0xFF0B1A12;

    // 버튼·입력
    public static final int BUTTON = 0xFF2A3038;
    public static final int BUTTON_HOVER = 0xFF36404A;
    public static final int BUTTON_DISABLED = 0xFF1F2328;
    public static final int FIELD = 0xFF0F1215;
    public static final int FIELD_BORDER = 0xFF343B44;
    public static final int FOCUS = 0xFF3DDC84;
    public static final int ROW_HOVER = 0x14FFFFFF;
    public static final int ROW_SELECTED = 0x223DDC84;
    public static final int TRACK = 0xFF2C333B;

    // 음원 종류 배지
    public static final int BADGE_LOCAL = 0xFF4B8BBE;
    public static final int BADGE_LINK = 0xFF8E6BD8;
    public static final int BADGE_YOUTUBE = 0xFFE0453A;

    /** 모서리 한 픽셀을 깎은 사각형 (살짝 둥근 느낌). */
    public static void rect(DrawContext ctx, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** 테두리만 (모서리 깎음). */
    public static void outline(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x + 1, y, x + w - 1, y + 1, color);
        ctx.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** 반투명 패널 + 얇은 테두리. */
    public static void panel(DrawContext ctx, int x, int y, int w, int h) {
        rect(ctx, x, y, w, h, PANEL);
        outline(ctx, x, y, w, h, PANEL_BORDER);
    }

    /** 불투명 카드. */
    public static void card(DrawContext ctx, int x, int y, int w, int h) {
        rect(ctx, x, y, w, h, CARD);
        outline(ctx, x, y, w, h, CARD_BORDER);
    }

    public static void text(DrawContext ctx, TextRenderer tr, String s, int x, int y, int color) {
        ctx.drawText(tr, s, x, y, color, false);
    }

    /** 폭을 넘으면 …으로 자른다. */
    public static String ellipsize(TextRenderer tr, String s, int maxWidth) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxWidth) return s;
        int dots = tr.getWidth("…");
        if (maxWidth <= dots) return "";
        return tr.trimToWidth(s, maxWidth - dots) + "…";
    }

    public static void textFit(DrawContext ctx, TextRenderer tr, String s, int x, int y, int maxWidth, int color) {
        text(ctx, tr, ellipsize(tr, s, maxWidth), x, y, color);
    }

    public static void textRight(DrawContext ctx, TextRenderer tr, String s, int right, int y, int color) {
        text(ctx, tr, s, right - tr.getWidth(s), y, color);
    }

    public static void textCenter(DrawContext ctx, TextRenderer tr, String s, int cx, int y, int color) {
        text(ctx, tr, s, cx - tr.getWidth(s) / 2, y, color);
    }

    /** 작은 색 배지. 그린 폭을 돌려준다. */
    public static int badge(DrawContext ctx, TextRenderer tr, String label, int x, int y, int color) {
        int w = tr.getWidth(label) + 6;
        rect(ctx, x, y, w, 10, color);
        text(ctx, tr, label, x + 3, y + 1, 0xFFFFFFFF);
        return w;
    }

    /** 진행 막대. fraction 0~1, 음수면 빈 막대. */
    public static void progress(DrawContext ctx, int x, int y, int w, int h, float fraction) {
        rect(ctx, x, y, w, h, TRACK);
        if (fraction <= 0) return;
        int filled = Math.max(1, Math.round(w * Math.min(1f, fraction)));
        rect(ctx, x, y, filled, h, ACCENT);
    }

    /** 색의 알파만 바꾼다. */
    public static int withAlpha(int color, int alpha) {
        return (alpha & 0xFF) << 24 | (color & 0xFFFFFF);
    }
}
