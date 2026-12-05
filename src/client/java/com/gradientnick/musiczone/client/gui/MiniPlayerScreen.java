package com.gradientnick.musiczone.client.gui;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.audio.MusicController;
import com.gradientnick.musiczone.client.config.Settings;
import com.gradientnick.musiczone.client.gui.widget.FlatButton;
import com.gradientnick.musiczone.client.gui.widget.SliderRow;
import com.gradientnick.musiczone.client.gui.widget.Theme;
import com.gradientnick.musiczone.client.pack.TrackSpec;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;

/**
 * 단축키로 열고 닫는 작은 재생 패널 (화면 오른쪽 위).
 * 게임은 멈추지 않고 화면도 어둡게 하지 않는다. 클릭하려면 커서가 필요해서 패널이 떠 있는 동안만 커서가 나온다.
 * 같은 단축키나 Esc, 패널 바깥 클릭으로 닫는다.
 */
public final class MiniPlayerScreen extends Screen {
    private static final int W = 210;
    private static final int H = 64;
    private static final int MARGIN = 6;

    private final ZoneMusicClient mod = ZoneMusicClient.get();
    private final KeyBinding toggleKey;
    private int px, py;
    private int barX, barY, barW;
    private boolean builtPaused;

    public MiniPlayerScreen(KeyBinding toggleKey) {
        super(Text.translatable("musiczone.mini.title"));
        this.toggleKey = toggleKey;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        // 설정한 모서리에. 오른쪽 위는 상태 효과 아이콘, 아래쪽은 핫바·체력줄 높이를 피한다
        String pos = mod.settings().miniPlayerPos;
        boolean right = pos.equals(Settings.POS_TOP_RIGHT) || pos.equals(Settings.POS_BOTTOM_RIGHT);
        boolean top = pos.equals(Settings.POS_TOP_RIGHT) || pos.equals(Settings.POS_TOP_LEFT);
        px = right ? width - W - MARGIN : MARGIN;
        if (top) {
            boolean effects = right && client != null && client.player != null && !client.player.getStatusEffects().isEmpty();
            py = MARGIN + (effects ? 50 : 0);
        } else {
            py = height - H - MARGIN;
            // 가운데 핫바(폭 182)와 가로로 겹치면 핫바·체력줄(약 40) 위로
            boolean overHotbar = right ? px < width / 2 + 91 : px + W > width / 2 - 91;
            if (overHotbar) py -= 40;
        }
        MusicController music = mod.music();
        builtPaused = music.isPaused();

        int by = py + H - 22;
        int x = px + 6;
        String pauseLabel = builtPaused ? "▶ " + Lang.t("player.play") : "|| " + Lang.t("player.pause");
        int pw = Math.max(40, textRenderer.getWidth(pauseLabel) + 10);
        addDrawableChild(new FlatButton(x, by, pw, 16, pauseLabel,
                builtPaused ? FlatButton.Style.PRIMARY : FlatButton.Style.NORMAL, () -> {
            music.togglePause();
            clearAndInit();
        }).tooltip(builtPaused ? Lang.t("player.play.tip") : Lang.t("player.pause.tip")));
        x += pw + 2;
        addDrawableChild(new FlatButton(x, by, 34, 16, "▶▶", music::skip).tooltip(Lang.t("player.next.tip")));
        x += 36;
        int fullW = 18;
        int volW = px + W - 6 - fullW - 4 - x;
        addDrawableChild(new SliderRow(x, by, volW, 16, Lang.t("mini.volume"), 50, mod.settings().volume, 100,
                v -> Math.round(v * 100) + "%", v -> mod.settings().volume = (float) v, mod::saveSettings));
        addDrawableChild(new FlatButton(px + W - 6 - fullW, by, fullW, 16, "⚙", () -> client.setScreen(new ZoneMusicScreen(null)))
                .tooltip(Lang.t("mini.open_full")));
    }

    @Override
    public void tick() {
        // 명령어 등 다른 곳에서 멈춤·재생이 바뀌면 버튼 글자 갱신
        if (mod.music().isPaused() != builtPaused) clearAndInit();
    }

    /** 화면을 흐리게·어둡게 하지 않고 패널만. */
    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        Theme.rect(ctx, px, py, W, H, Theme.withAlpha(Theme.CARD, 0xF0));
        Theme.outline(ctx, px, py, W, H, Theme.PANEL_BORDER);
        ctx.fill(px, py, px + 2, py + H, Theme.ACCENT);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        MusicController.NowPlaying np = mod.music().nowPlayingInfo();
        int x = px + 8;
        int w = W - 14;

        // 첫 줄: 상태 · 구역
        String state;
        int stateColor;
        if (np == null) {
            state = "♪ " + Lang.t("player.nothing");
            stateColor = Theme.TEXT_MUTED;
        } else if (np.paused()) {
            state = "|| " + Lang.t("player.paused");
            stateColor = Theme.WARN;
        } else if (np.loading()) {
            state = "… " + Lang.t("player.loading");
            stateColor = Theme.TEXT_DIM;
        } else {
            state = "♪ " + Lang.t("toast.now_playing");
            stateColor = Theme.ACCENT;
        }
        Theme.text(ctx, textRenderer, state, x, py + 5, stateColor);
        if (np != null && np.zone() != null) {
            String zone = np.zone().pack().isDefaultZone(np.zone().zone()) ? Lang.t("zone.default_music") : np.zone().zone().name;
            int stateW = textRenderer.getWidth(state) + 8;
            String fitted = Theme.ellipsize(textRenderer, zone, w - stateW);
            Theme.textRight(ctx, textRenderer, fitted, px + W - 6, py + 5, Theme.TEXT_MUTED);
        }

        // 둘째 줄: 제목
        Theme.textFit(ctx, textRenderer, np == null ? Lang.t("player.enter_zone") : np.title(), x, py + 17, w,
                np == null ? Theme.TEXT_MUTED : Theme.TEXT);

        // 셋째 줄: 진행 막대 (클릭하면 그 위치로) + 시간
        String time = "";
        float frac = 0;
        if (np != null && !np.loading()) {
            if (np.durationMs() > 0) {
                time = TrackSpec.format(np.positionMs()) + " / " + TrackSpec.format(np.durationMs());
                frac = np.positionMs() / (float) np.durationMs();
            } else {
                time = TrackSpec.format(np.positionMs());
            }
        }
        int timeW = textRenderer.getWidth(time);
        barX = x;
        barY = py + 31;
        barW = Math.max(20, w - timeW - (time.isEmpty() ? 0 : 6));
        boolean seekable = np != null && np.seekable();
        if (!seekable) dragging = false;
        boolean hover = seekable && (dragging || overBar(mouseX, mouseY));
        if (dragging) frac = dragFrac;
        int barH = hover ? 5 : 3;
        int barTop = barY - (hover ? 1 : 0);
        Theme.progress(ctx, barX, barTop, barW, barH, frac);
        if (hover) {
            int knobX = barX + Math.round(barW * Math.max(0f, Math.min(1f, frac)));
            ctx.fill(knobX - 1, barTop - 2, knobX + 2, barTop + barH + 2, Theme.TEXT);
        }
        if (!time.isEmpty()) Theme.textRight(ctx, textRenderer, time, px + W - 6, barY - 3, Theme.TEXT_DIM);
        if (hover) {
            float at = dragging ? dragFrac : fracAt(mouseX);
            long ms = Math.max(np.minPositionMs(), Math.round(at * (double) np.durationMs()));
            ctx.drawTooltip(textRenderer, Text.literal(TrackSpec.format(ms)), mouseX, mouseY);
        }
    }

    // ---- 진행 막대: 꾹 눌러 끌면 위치를 미리 보여 주고, 놓을 때 이동 ----
    private boolean dragging;
    private float dragFrac;

    private boolean overBar(double mx, double my) {
        return mx >= barX - 2 && mx <= barX + barW + 2 && my >= barY - 4 && my <= barY + 7;
    }

    private float fracAt(double mx) {
        return (float) Math.max(0, Math.min(1, (mx - barX) / (double) barW));
    }

    // 입력 메서드는 1.21.9 에서 인자가 Click·KeyInput 으로 바뀌었다. 본문은 아래 공용 메서드에.
    //? if >=1.21.9 {
    /*@Override
    public boolean mouseDragged(net.minecraft.client.gui.Click click, double deltaX, double deltaY) {
        return dragTo(click.x()) || super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.gui.Click click) {
        return releaseSeek(click.button()) || super.mouseReleased(click);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        return pressSeek(click.x(), click.y(), click.button()) || super.mouseClicked(click, doubled)
                || closeIfOutside(click.x(), click.y());
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        // 여는 단축키를 한 번 더 누르면 닫기
        if (toggleKey != null && toggleKey.matchesKey(input)) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }
    *///?} else {
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return dragTo(mouseX) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return releaseSeek(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return pressSeek(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button)
                || closeIfOutside(mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 여는 단축키를 한 번 더 누르면 닫기
        if (toggleKey != null && toggleKey.matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    //?}

    private boolean dragTo(double mouseX) {
        if (!dragging) return false;
        dragFrac = fracAt(mouseX);
        return true;
    }

    private boolean releaseSeek(int button) {
        if (!dragging || button != 0) return false;
        dragging = false;
        MusicController.NowPlaying np = mod.music().nowPlayingInfo();
        if (np != null && np.seekable()) mod.music().seek(Math.round(dragFrac * (double) np.durationMs()));
        return true;
    }

    private boolean pressSeek(double mouseX, double mouseY, int button) {
        MusicController.NowPlaying np = mod.music().nowPlayingInfo();
        if (button != 0 || np == null || !np.seekable() || !overBar(mouseX, mouseY)) return false;
        dragging = true;
        dragFrac = fracAt(mouseX);
        return true;
    }

    /** 패널 바깥을 누르면 닫기. */
    private boolean closeIfOutside(double mouseX, double mouseY) {
        if (mouseX >= px && mouseX <= px + W && mouseY >= py && mouseY <= py + H) return false;
        close();
        return true;
    }
}
