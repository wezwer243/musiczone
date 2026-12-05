package com.gradientnick.musiczone.client.gui.widget;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * 왼쪽에 이름·값, 오른쪽에 막대가 있는 슬라이더 한 줄. 값은 0~1.
 * onChange 는 끄는 동안 계속(즉시 반영용), onCommit 은 놓을 때·키로 바꿀 때 한 번(저장용).
 */
public final class SliderRow extends ClickableWidget {
    private final String label;
    private final DoubleFunction<String> format;
    private final DoubleConsumer onChange;
    private final Runnable onCommit;
    private final double step;
    private final int labelWidth;
    private double value;
    private boolean dragging;

    /**
     * @param labelWidth 이름·값 영역 폭. 나머지가 막대.
     * @param steps      값을 몇 칸으로 나눌지 (예: 100 → 1% 단위)
     */
    public SliderRow(int x, int y, int w, int h, String label, int labelWidth, double initial, int steps,
                     DoubleFunction<String> format, DoubleConsumer onChange, Runnable onCommit) {
        super(x, y, w, h, Text.literal(label));
        this.label = label;
        this.labelWidth = labelWidth;
        this.value = clamp(initial);
        this.step = 1.0 / Math.max(1, steps);
        this.format = format;
        this.onChange = onChange;
        this.onCommit = onCommit;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private int trackX() {
        return getX() + labelWidth;
    }

    private int trackW() {
        return Math.max(10, getWidth() - labelWidth - 6);
    }

    private void setValue(double v) {
        double snapped = clamp(Math.round(clamp(v) / step) * step);
        if (snapped != value) {
            value = snapped;
            onChange.accept(value);
        }
    }

    private void setFromMouse(double mouseX) {
        setValue((mouseX - trackX()) / trackW());
    }

    // 입력 메서드는 1.21.9 에서 인자가 Click·KeyInput 으로 바뀌었다. 본문은 아래 공용 메서드에.
    //? if >=1.21.9 {
    /*@Override
    public void onClick(net.minecraft.client.gui.Click click, boolean doubled) {
        pressAt(click.x());
    }

    @Override
    protected void onDrag(net.minecraft.client.gui.Click click, double deltaX, double deltaY) {
        setFromMouse(click.x());
    }

    @Override
    public void onRelease(net.minecraft.client.gui.Click click) {
        release();
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return keyDown(input.key());
    }
    *///?} else {
    @Override
    public void onClick(double mouseX, double mouseY) {
        pressAt(mouseX);
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
        setFromMouse(mouseX);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        release();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return keyDown(keyCode);
    }
    //?}

    private void pressAt(double mouseX) {
        dragging = true;
        setFromMouse(mouseX);
    }

    private void release() {
        if (dragging) {
            dragging = false;
            onCommit.run();
        }
    }

    @Override
    public void playDownSound(net.minecraft.client.sound.SoundManager soundManager) {
        // 끌 때마다 딸깍 소리 나지 않게
    }

    private boolean keyDown(int keyCode) {
        if (!active) return false;
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            setValue(value + (keyCode == GLFW.GLFW_KEY_LEFT ? -step : step));
            onCommit.run();
            return true;
        }
        return false;
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && (isHovered() || isFocused() || dragging);
        if (hot) Theme.rect(ctx, x, y, w, h, Theme.ROW_HOVER);

        String valueText = format.apply(value);
        int textY = y + (h - 8) / 2;
        int valueW = tr.getWidth(valueText);
        Theme.textFit(ctx, tr, label, x + 4, textY, labelWidth - valueW - 12, active ? Theme.TEXT : Theme.TEXT_MUTED);
        Theme.textRight(ctx, tr, valueText, x + labelWidth - 6, textY, active ? Theme.ACCENT : Theme.TEXT_MUTED);

        int tx = trackX(), tw = trackW();
        int ty = y + h / 2 - 2;
        Theme.rect(ctx, tx, ty, tw, 4, Theme.TRACK);
        int filled = (int) Math.round(tw * value);
        if (filled > 0) Theme.rect(ctx, tx, ty, filled, 4, active ? Theme.ACCENT_DARK : Theme.BUTTON_DISABLED);
        int kx = tx + filled - 3;
        Theme.rect(ctx, kx, y + h / 2 - 5, 6, 10, !active ? Theme.TEXT_MUTED : hot ? Theme.ACCENT_HOVER : Theme.ACCENT);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        builder.put(NarrationPart.TITLE, Text.literal(label + ": " + format.apply(value)));
    }
}
