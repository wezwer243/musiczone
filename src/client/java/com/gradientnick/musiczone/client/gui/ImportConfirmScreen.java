package com.gradientnick.musiczone.client.gui;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.gui.widget.FlatButton;
import com.gradientnick.musiczone.client.gui.widget.FlatList;
import com.gradientnick.musiczone.client.gui.widget.Theme;
import com.gradientnick.musiczone.client.pack.ImportPreview;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/** 가져오기 2단계: 미리보기를 보여주고 저장 / 현재 월드용으로 저장 / 취소. */
public final class ImportConfirmScreen extends Screen {
    private static final int LINE_H = 11;

    private final Screen parent;
    private final ImportPreview preview;
    private final Consumer<ZonePack> onSaved;
    private final ZoneMusicClient mod = ZoneMusicClient.get();
    private String error = "";
    private int cardX, cardY, cardW, cardH;

    public ImportConfirmScreen(Screen parent, ImportPreview preview, Consumer<ZonePack> onSaved) {
        super(Text.translatable("musiczone.import.title"));
        this.parent = parent;
        this.preview = preview;
        this.onSaved = onSaved;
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
        List<String> lines = preview.summarize(mod.tracker().context(), mod.packs());
        cardW = Math.min(420, width - 24);
        cardH = Math.min(height - 24, 30 + Math.max(4, lines.size()) * LINE_H + 52);
        cardX = (width - cardW) / 2;
        cardY = (height - cardH) / 2;

        int listTop = cardY + 26;
        int listH = cardH - 26 - 46;
        FlatList<String> list = new FlatList<>(cardX + 8, listTop, cardW - 16, listH, LINE_H,
                (ctx, line, i, x, y, w, h, hov, sel) ->
                        Theme.textFit(ctx, textRenderer, line, x + 4, y + 1, w - 8, Theme.TEXT),
                line -> line, i -> {});
        list.setItems(lines, -1);
        addDrawableChild(list);

        boolean inWorld = mod.tracker().context() != null;
        int by = cardY + cardH - 28;
        int gap = 4;
        int w = (cardW - 16 - gap * 2) / 3;
        int x = cardX + 8;
        addDrawableChild(new FlatButton(x, by, w, 20, Lang.t("import.save"), FlatButton.Style.PRIMARY, () -> confirm(false))
                .tooltip(Lang.t("import.save.tip")));
        addDrawableChild(new FlatButton(x + w + gap, by, w, 20, Lang.t("import.save_here"), () -> confirm(true))
                .enabled(inWorld)
                .tooltip(inWorld ? Lang.t("import.save_here.tip") : Lang.t("common.in_world_only")));
        addDrawableChild(new FlatButton(x + (w + gap) * 2, by, cardW - 16 - (w + gap) * 2, 20, Lang.t("common.cancel"),
                FlatButton.Style.GHOST, this::close));
    }

    private void confirm(boolean retarget) {
        ZonePack pack = preview.pack;
        pack.name = preview.uniqueName(mod.packs());
        if (retarget) {
            WorldContext wc = mod.tracker().context();
            if (wc == null) {
                error = Lang.t("common.not_in_world");
                return;
            }
            pack.targetTo(wc);
            pack.rebindSingleWorld(wc); // 한 월드짜리 팩이면 구역도 지금 월드로
        }
        try {
            mod.packs().add(pack);
        } catch (IOException e) {
            error = Lang.t("common.save_failed", e.getMessage());
            return;
        }
        mod.setActivePack(pack);
        mod.tracker().invalidate();
        onSaved.accept(pack);
        close();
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
        Theme.text(ctx, textRenderer, "⇩", cardX + 8, cardY + 7, Theme.ACCENT);
        ctx.drawText(textRenderer, title.copy().formatted(Formatting.BOLD), cardX + 20, cardY + 7, Theme.TEXT, false);
        int titleW = textRenderer.getWidth(title.copy().formatted(Formatting.BOLD)) + 28;
        String note = error.isEmpty() ? Lang.t("import.preview") : Theme.ellipsize(textRenderer, error, cardW - 16 - titleW);
        Theme.textRight(ctx, textRenderer, note, cardX + cardW - 8, cardY + 7, error.isEmpty() ? Theme.TEXT_MUTED : Theme.DANGER);
    }
}
