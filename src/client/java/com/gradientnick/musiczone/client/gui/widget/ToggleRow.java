package com.gradientnick.musiczone.client.gui.widget;

import com.gradientnick.musiczone.client.Lang;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/** 왼쪽에 이름, 오른쪽에 켬/끔 스위치가 있는 한 줄. 줄 어디를 눌러도 바뀐다. */
public final class ToggleRow extends ClickableWidget {
    private static final int SWITCH_W = 22;
    private static final int SWITCH_H = 12;

    private final String label;
    private final Consumer<Boolean> onChange;
    private boolean value;
    /** 스위치 손잡이 위치 0~1 (부드럽게 움직이기용). */
    private float knob;

    public ToggleRow(int x, int y, int w, int h, String label, boolean initial, Consumer<Boolean> onChange) {
        super(x, y, w, h, Text.literal(label));
        this.label = label;
        this.value = initial;
        this.knob = initial ? 1f : 0f;
        this.onChange = onChange;
    }

    public ToggleRow tooltip(String text) {
        setTooltip(Tooltip.of(Text.literal(text)));
        return this;
    }

    public boolean value() {
        return value;
    }

    private void press() {
        value = !value;
        onChange.accept(value);
    }

    // 누르기: 클릭과 Enter·Space. PressableWidget 은 1.21.11 에서 renderWidget 이 final 이 돼 못 쓴다.
    //? if >=1.21.9 {
    /*@Override
    public void onClick(net.minecraft.client.gui.Click click, boolean doubled) {
        press();
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return pressByKey(input.key());
    }
    *///?} else {
    @Override
    public void onClick(double mouseX, double mouseY) {
        press();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return pressByKey(keyCode);
    }
    //?}

    private boolean pressByKey(int keyCode) {
        if (!active || !visible) return false;
        if (keyCode != GLFW.GLFW_KEY_ENTER && keyCode != GLFW.GLFW_KEY_KP_ENTER && keyCode != GLFW.GLFW_KEY_SPACE) return false;
        playDownSound(MinecraftClient.getInstance().getSoundManager());
        press();
        return true;
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && (isHovered() || isFocused());
        if (hot) Theme.rect(ctx, x, y, w, h, Theme.ROW_HOVER);

        knob += ((value ? 1f : 0f) - knob) * Math.min(1f, delta * 0.6f + 0.25f);
        int sx = x + w - SWITCH_W - 4;
        int sy = y + (h - SWITCH_H) / 2;
        int trackColor = value ? Theme.ACCENT_DARK : Theme.TRACK;
        Theme.rect(ctx, sx, sy, SWITCH_W, SWITCH_H, active ? trackColor : Theme.BUTTON_DISABLED);
        int kx = sx + 1 + Math.round((SWITCH_W - SWITCH_H) * knob);
        Theme.rect(ctx, kx, sy + 1, SWITCH_H - 2, SWITCH_H - 2, !active ? Theme.TEXT_MUTED : value ? Theme.ACCENT : Theme.TEXT_DIM);

        String state = Lang.onOff(value);
        int stateW = tr.getWidth(state);
        Theme.text(ctx, tr, state, sx - 4 - stateW, y + (h - 8) / 2, value ? Theme.ACCENT : Theme.TEXT_MUTED);
        Theme.textFit(ctx, tr, label, x + 4, y + (h - 8) / 2, w - SWITCH_W - stateW - 16, active ? Theme.TEXT : Theme.TEXT_MUTED);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        builder.put(NarrationPart.TITLE, Text.literal(label + ": " + Lang.onOff(value)));
    }
}
