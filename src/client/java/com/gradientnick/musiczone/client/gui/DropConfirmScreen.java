package com.gradientnick.musiczone.client.gui;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.gui.widget.FlatButton;
import com.gradientnick.musiczone.client.gui.widget.FlatList;
import com.gradientnick.musiczone.client.gui.widget.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** 파일 끌어다 놓기 확인: 넣을 파일 목록을 보여주고 추가 / 취소. */
public final class DropConfirmScreen extends Screen {
    private static final int LINE_H = 11;

    /** 목록 한 줄: 파일명과 크기. */
    public record Entry(String name, long size) {}

    private final Screen parent;
    private final String zoneLabel;
    private final List<Entry> entries;
    private final int skipped;
    private final Runnable onConfirm;
    private int cardX, cardY, cardW, cardH;

    public DropConfirmScreen(Screen parent, String zoneLabel, List<Entry> entries, int skipped, Runnable onConfirm) {
        super(Text.translatable("musiczone.drop.title"));
        this.parent = parent;
        this.zoneLabel = zoneLabel;
        this.entries = entries;
        this.skipped = skipped;
        this.onConfirm = onConfirm;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    protected void init() {
        cardW = Math.min(360, width - 24);
        cardH = Math.min(height - 24, 30 + 14 + Math.max(3, entries.size()) * LINE_H + 52);
        cardX = (width - cardW) / 2;
        cardY = (height - cardH) / 2;

        int listTop = cardY + 26 + 14;
        int listH = cardH - 26 - 14 - 46;
        FlatList<Entry> list = new FlatList<>(cardX + 8, listTop, cardW - 16, listH, LINE_H,
                (ctx, e, i, x, y, w, h, hov, sel) -> {
                    String size = formatSize(e.size());
                    int sizeW = textRenderer.getWidth(size);
                    Theme.textFit(ctx, textRenderer, e.name(), x + 4, y + 1, w - 16 - sizeW, Theme.TEXT);
                    Theme.textRight(ctx, textRenderer, size, x + w - 4, y + 1, Theme.TEXT_MUTED);
                },
                Entry::name, i -> {});
        list.setItems(entries, -1);
        addDrawableChild(list);

        int by = cardY + cardH - 28;
        int gap = 4;
        int w = (cardW - 16 - gap) / 2;
        int x = cardX + 8;
        addDrawableChild(new FlatButton(x, by, w, 20, Lang.t("drop.add", entries.size()), FlatButton.Style.PRIMARY, () -> {
            close();
            onConfirm.run();
        }).tooltip(Lang.t("drop.add.tip")));
        addDrawableChild(new FlatButton(x + w + gap, by, cardW - 16 - w - gap, 20, Lang.t("common.cancel"),
                FlatButton.Style.GHOST, this::close));
    }

    static String formatSize(long bytes) {
        if (bytes < 1024 * 1024) return Math.max(1, bytes / 1024) + "KB";
        return String.format("%.1fMB", bytes / (1024.0 * 1024.0));
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);
        ctx.fill(0, 0, width, height, Theme.withAlpha(0, 0x60));
        Theme.panel(ctx, cardX, cardY, cardW, cardH);
        ctx.fill(cardX + 6, cardY + 21, cardX + cardW - 6, cardY + 22, Theme.DIVIDER);
        ctx.fill(cardX + 6, cardY + cardH - 36, cardX + cardW - 6, cardY + cardH - 35, Theme.DIVIDER);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Theme.text(ctx, textRenderer, "+", cardX + 8, cardY + 7, Theme.ACCENT);
        ctx.drawText(textRenderer, title.copy().formatted(Formatting.BOLD), cardX + 20, cardY + 7, Theme.TEXT, false);
        long total = 0;
        for (Entry e : entries) total += e.size();
        Theme.textRight(ctx, textRenderer, Lang.t("drop.count", entries.size()) + " · " + formatSize(total),
                cardX + cardW - 8, cardY + 7, Theme.TEXT_MUTED);
        String target = "→ " + Lang.t("drop.target", zoneLabel) + (skipped > 0 ? "  " + Lang.t("drop.skipped", skipped) : "");
        Theme.textFit(ctx, textRenderer, target, cardX + 8, cardY + 27, cardW - 16, Theme.ACCENT);
    }
}
