package com.gradientnick.musiczone.client.gui.widget;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * 테마에 맞춘 입력칸. 바닐라 텍스처 배경을 끄고 직접 상자를 그린다.
 * 바닐라 위젯은 배경을 끄면 글자를 위젯 왼쪽 위에 바로 그리므로, 위젯 자체는 상자 안쪽 글자 줄 크기로 두고
 * 클릭 판정만 바깥 상자로 넓힌다.
 */
public final class FlatTextField extends TextFieldWidget {
    private static final int INSET_X = 6;

    private final int boxX, boxY, boxW, boxH;

    public FlatTextField(TextRenderer tr, int x, int y, int w, int h, String placeholder) {
        super(tr, x + INSET_X, y + (h - 8) / 2, w - INSET_X * 2, 9, Text.literal(placeholder));
        this.boxX = x;
        this.boxY = y;
        this.boxW = w;
        this.boxH = h;
        setDrawsBackground(false);
        setEditableColor(Theme.TEXT);
        setPlaceholder(Text.literal(placeholder).formatted(Formatting.DARK_GRAY));
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return isVisible() && mouseX >= boxX && mouseX < boxX + boxW && mouseY >= boxY && mouseY < boxY + boxH;
    }

    // 상자 여백을 눌러도 글자 줄을 누른 것으로 처리
    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (!isVisible() || !isMouseOver(click.x(), click.y())) return false;
        return super.mouseClicked(
                new net.minecraft.client.gui.Click(clampX(click.x()), getY() + 4, click.buttonInfo()), doubled);
    }
    *///?} else {
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!isVisible() || !isMouseOver(mouseX, mouseY)) return false;
        return super.mouseClicked(clampX(mouseX), getY() + 4, button);
    }
    //?}

    private double clampX(double mouseX) {
        return Math.max(getX(), Math.min(getX() + getWidth() - 1, mouseX));
    }

    @Override
    public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (!isVisible()) return;
        boolean hover = isMouseOver(mouseX, mouseY);
        Theme.rect(ctx, boxX, boxY, boxW, boxH, Theme.FIELD);
        int border = isFocused() ? Theme.FOCUS : hover ? 0xFF4A535E : Theme.FIELD_BORDER;
        Theme.outline(ctx, boxX, boxY, boxW, boxH, border);
        super.renderWidget(ctx, mouseX, mouseY, delta);
    }
}
