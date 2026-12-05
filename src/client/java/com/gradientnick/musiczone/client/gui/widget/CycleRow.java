package com.gradientnick.musiczone.client.gui.widget;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 여러 값 중 하나를 고르는 줄. 왼쪽 클릭 = 다음, 오른쪽 클릭 = 이전.
 * label 이 null 이면 이름 없이 값만 가운데에 (버튼 모양).
 */
public final class CycleRow<T> extends ClickableWidget {
    private final String label;
    private final List<T> values;
    private final Function<T, String> format;
    private final Function<T, String> tooltip;
    private final Consumer<T> onChange;
    private int index;

    public CycleRow(int x, int y, int w, int h, String label, List<T> values, T initial,
                    Function<T, String> format, Function<T, String> tooltip, Consumer<T> onChange) {
        super(x, y, w, h, Text.literal(label == null ? "" : label));
        this.label = label;
        this.values = List.copyOf(values);
        this.format = format;
        this.tooltip = tooltip;
        this.onChange = onChange;
        this.index = Math.max(0, this.values.indexOf(initial));
        updateTooltip();
    }

    public CycleRow(int x, int y, int w, int h, String label, List<T> values, T initial,
                    Function<T, String> format, Consumer<T> onChange) {
        this(x, y, w, h, label, values, initial, format, null, onChange);
    }

    public T value() {
        return values.isEmpty() ? null : values.get(index);
    }

    private void updateTooltip() {
        if (tooltip == null || values.isEmpty()) return;
        String t = tooltip.apply(value());
        setTooltip(t == null ? null : Tooltip.of(Text.literal(t)));
    }

    private void cycle(int dir) {
        if (values.size() < 2) return;
        index = Math.floorMod(index + dir, values.size());
        updateTooltip();
        onChange.accept(value());
    }

    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        return clickAt(click.x(), click.y(), click.button());
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return keyDown(input.key());
    }
    *///?} else {
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return clickAt(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return keyDown(keyCode);
    }
    //?}

    private boolean clickAt(double mouseX, double mouseY, int button) {
        if (!active || !visible || !isMouseOver(mouseX, mouseY)) return false;
        if (button != 0 && button != 1) return false;
        playDownSound(MinecraftClient.getInstance().getSoundManager());
        cycle(button == 1 ? -1 : 1);
        return true;
    }

    private boolean keyDown(int keyCode) {
        if (!active) return false;
        switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_RIGHT -> cycle(1);
            case GLFW.GLFW_KEY_LEFT -> cycle(-1);
            default -> {
                return false;
            }
        }
        playDownSound(MinecraftClient.getInstance().getSoundManager());
        return true;
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && (isHovered() || isFocused());
        int textY = y + (h - 8) / 2;
        String shown = values.isEmpty() ? "-" : format.apply(value());

        if (label == null) {
            // 버튼 모양
            Theme.rect(ctx, x, y, w, h, !active ? Theme.BUTTON_DISABLED : hot ? Theme.BUTTON_HOVER : Theme.BUTTON);
            String arrow = values.size() > 1 ? " ▾" : "";
            String full = Theme.ellipsize(tr, shown, w - 10 - tr.getWidth(arrow)) + arrow;
            Theme.textCenter(ctx, tr, full, x + w / 2, textY, active ? Theme.TEXT : Theme.TEXT_MUTED);
            return;
        }

        if (hot) Theme.rect(ctx, x, y, w, h, Theme.ROW_HOVER);
        int maxValueW = w / 2;
        String valueText = Theme.ellipsize(tr, shown, maxValueW - 18);
        int right = x + w - 4;
        int arrowsColor = !active ? Theme.TEXT_MUTED : hot ? Theme.ACCENT : Theme.TEXT_DIM;
        boolean many = values.size() > 1;
        if (many) Theme.textRight(ctx, tr, "›", right, textY, arrowsColor);
        int valueRight = many ? right - 8 : right;
        Theme.textRight(ctx, tr, valueText, valueRight, textY, active ? Theme.ACCENT : Theme.TEXT_MUTED);
        if (many) Theme.textRight(ctx, tr, "‹", valueRight - tr.getWidth(valueText) - 4, textY, arrowsColor);
        Theme.textFit(ctx, tr, label, x + 4, textY, w - maxValueW - 8, active ? Theme.TEXT : Theme.TEXT_MUTED);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        builder.put(NarrationPart.TITLE, Text.literal((label == null ? "" : label + ": ")
                + (values.isEmpty() ? "" : format.apply(value()))));
    }
}
