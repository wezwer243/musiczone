package com.gradientnick.musiczone.client.gui.widget;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** 평평한 버튼. 텍스처 없이 색 사각형으로 그린다. */
public class FlatButton extends ClickableWidget {
    public enum Style { NORMAL, PRIMARY, DANGER, GHOST, TAB, TAB_ACTIVE }

    private final Runnable onPress;
    private Style style;

    public FlatButton(int x, int y, int w, int h, String label, Style style, Runnable onPress) {
        super(x, y, w, h, Text.literal(label));
        this.style = style;
        this.onPress = onPress;
    }

    public FlatButton(int x, int y, int w, int h, String label, Runnable onPress) {
        this(x, y, w, h, label, Style.NORMAL, onPress);
    }

    public FlatButton tooltip(String text) {
        setTooltip(Tooltip.of(Text.literal(text)));
        return this;
    }

    public FlatButton enabled(boolean enabled) {
        this.active = enabled;
        return this;
    }

    public void setStyle(Style style) {
        this.style = style;
    }

    private void press() {
        onPress.run();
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
        boolean hot = active && (isHovered() || isFocused());
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        int bg, fg;
        switch (style) {
            case PRIMARY -> {
                bg = !active ? Theme.BUTTON_DISABLED : hot ? Theme.ACCENT_HOVER : Theme.ACCENT;
                fg = !active ? Theme.TEXT_MUTED : Theme.TEXT_ON_ACCENT;
            }
            case DANGER -> {
                bg = !active ? Theme.BUTTON_DISABLED : hot ? Theme.DANGER_HOVER : 0xFF3A2224;
                fg = !active ? Theme.TEXT_MUTED : hot ? 0xFFFFFFFF : 0xFFF2A49F;
            }
            case GHOST -> {
                bg = hot ? Theme.BUTTON_HOVER : 0;
                fg = !active ? Theme.TEXT_MUTED : hot ? Theme.TEXT : Theme.TEXT_DIM;
            }
            case TAB -> {
                bg = hot ? Theme.BUTTON_HOVER : 0;
                fg = hot ? Theme.TEXT : Theme.TEXT_DIM;
            }
            case TAB_ACTIVE -> {
                bg = Theme.ACCENT_TINT;
                fg = Theme.ACCENT;
            }
            default -> {
                bg = !active ? Theme.BUTTON_DISABLED : hot ? Theme.BUTTON_HOVER : Theme.BUTTON;
                fg = !active ? Theme.TEXT_MUTED : Theme.TEXT;
            }
        }
        if (bg != 0) Theme.rect(ctx, x, y, w, h, bg);
        if (style == Style.TAB_ACTIVE) ctx.fill(x + 2, y + h - 2, x + w - 2, y + h, Theme.ACCENT);
        if (isFocused() && style != Style.TAB_ACTIVE) Theme.outline(ctx, x, y, w, h, Theme.withAlpha(Theme.FOCUS, 0x90));
        String label = Theme.ellipsize(tr, getMessage().getString(), w - 6);
        Theme.textCenter(ctx, tr, label, x + w / 2, y + (h - 8) / 2, fg);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
