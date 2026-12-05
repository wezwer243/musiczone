package com.gradientnick.musiczone.client.gui.widget;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * 스크롤 목록. 각 줄은 호출자가 {@link RowRenderer} 로 직접 그린다 (매 프레임 그리므로 제목처럼 나중에 도착하는 정보도 바로 보임).
 * 선택이 바뀌면 인덱스를 알린다. 위·아래 키로 이동, 휠·스크롤바로 스크롤.
 */
public final class FlatList<T> extends ClickableWidget {
    @FunctionalInterface
    public interface RowRenderer<T> {
        void render(DrawContext ctx, T item, int index, int x, int y, int w, int h, boolean hovered, boolean selected);
    }

    private static final int SCROLLBAR_W = 4;
    private static final int SCROLLBAR_GRAB_W = 10;

    private final int rowHeight;
    private final RowRenderer<T> renderer;
    private final IntConsumer onSelect;
    private final Function<T, String> narration;
    private List<T> items = new ArrayList<>();
    private int selected = -1;
    private double scroll;
    private boolean draggingBar;
    private String emptyText = "";

    public FlatList(int x, int y, int w, int h, int rowHeight, RowRenderer<T> renderer,
                    Function<T, String> narration, IntConsumer onSelect) {
        super(x, y, w, h, Text.empty());
        this.rowHeight = rowHeight;
        this.renderer = renderer;
        this.narration = narration;
        this.onSelect = onSelect;
    }

    public void setItems(List<T> items, int selected) {
        this.items = new ArrayList<>(items);
        this.selected = selected >= 0 && selected < items.size() ? selected : -1;
        clampScroll();
        // ensureVisible 은 선택 줄이 화면 밖일 때만 스크롤을 옮긴다
        ensureVisible(this.selected);
    }

    public void setEmptyText(String text) {
        this.emptyText = text == null ? "" : text;
    }

    public double scroll() {
        return scroll;
    }

    /** setItems 전에 부르면 항목을 넣은 뒤 범위에 맞춰 잘린다. */
    public void setScroll(double value) {
        scroll = Math.max(0, value);
        if (!items.isEmpty()) clampScroll();
    }

    public int selected() {
        return selected;
    }

    private int contentHeight() {
        return items.size() * rowHeight;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight() - getHeight());
    }

    private void clampScroll() {
        scroll = MathHelper.clamp(scroll, 0, maxScroll());
    }

    private boolean hasScrollbar() {
        return contentHeight() > getHeight();
    }

    private int rowWidth() {
        return getWidth() - (hasScrollbar() ? SCROLLBAR_W + 2 : 0);
    }

    public void ensureVisible(int index) {
        if (index < 0) return;
        int top = index * rowHeight;
        if (top < scroll) scroll = top;
        else if (top + rowHeight > scroll + getHeight()) scroll = top + rowHeight - getHeight();
        clampScroll();
    }

    private int indexAt(double mouseY) {
        int i = (int) ((mouseY - getY() + scroll) / rowHeight);
        return i >= 0 && i < items.size() ? i : -1;
    }

    private void select(int index) {
        if (index < 0 || index >= items.size() || index == selected) return;
        selected = index;
        ensureVisible(index);
        onSelect.accept(index);
    }

    //? if >=1.21.9 {
    /*@Override
    public void onClick(net.minecraft.client.gui.Click click, boolean doubled) {
        pressAt(click.x(), click.y());
    }

    @Override
    protected void onDrag(net.minecraft.client.gui.Click click, double deltaX, double deltaY) {
        if (draggingBar) scrollToMouse(click.y());
    }

    @Override
    public void onRelease(net.minecraft.client.gui.Click click) {
        draggingBar = false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return keyDown(input.key());
    }
    *///?} else {
    @Override
    public void onClick(double mouseX, double mouseY) {
        pressAt(mouseX, mouseY);
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (draggingBar) scrollToMouse(mouseY);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        draggingBar = false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return keyDown(keyCode);
    }
    //?}

    private void pressAt(double mouseX, double mouseY) {
        // 막대는 4px 이지만 잡기 쉽게 오른쪽 10px 를 잡는 영역으로
        if (hasScrollbar() && mouseX >= getX() + getWidth() - SCROLLBAR_GRAB_W) {
            draggingBar = true;
            // 손잡이를 잡았으면 잡은 지점을 유지, 막대 빈 곳을 눌렀으면 손잡이 가운데를 그 위치로
            int thumbY = thumbY();
            int thumbH = thumbHeight();
            grabOffset = mouseY >= thumbY && mouseY <= thumbY + thumbH ? mouseY - thumbY : thumbH / 2.0;
            scrollToMouse(mouseY);
            return;
        }
        select(indexAt(mouseY));
    }

    /** 끌기 시작할 때 손잡이 위쪽 끝에서 마우스까지 거리. */
    private double grabOffset;

    private int thumbHeight() {
        int h = getHeight();
        return Math.max(12, h * h / Math.max(1, contentHeight()));
    }

    private int thumbY() {
        return getY() + (int) ((getHeight() - thumbHeight()) * (scroll / Math.max(1, maxScroll())));
    }

    private void scrollToMouse(double mouseY) {
        double track = Math.max(1, getHeight() - thumbHeight());
        double frac = (mouseY - grabOffset - getY()) / track;
        scroll = frac * maxScroll();
        clampScroll();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (!isMouseOver(mouseX, mouseY) || !hasScrollbar()) return false;
        scroll -= verticalAmount * rowHeight * 1.5;
        clampScroll();
        return true;
    }

    private boolean keyDown(int keyCode) {
        if (items.isEmpty()) return false;
        if (keyCode == GLFW.GLFW_KEY_UP) {
            select(selected <= 0 ? 0 : selected - 1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN) {
            select(selected < 0 ? 0 : Math.min(items.size() - 1, selected + 1));
            return true;
        }
        return false;
    }

    @Override
    public void playDownSound(net.minecraft.client.sound.SoundManager soundManager) {
        // 목록 클릭은 조용히
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        if (items.isEmpty()) {
            if (!emptyText.isEmpty()) {
                var tr = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
                List<net.minecraft.text.OrderedText> lines = tr.wrapLines(Text.literal(emptyText), w - 16);
                int ty = y + Math.max(6, (h - lines.size() * 10) / 2);
                for (var line : lines) {
                    ctx.drawText(tr, line, x + (w - tr.getWidth(line)) / 2, ty, Theme.TEXT_MUTED, false);
                    ty += 10;
                }
            }
            return;
        }
        int rw = rowWidth();
        boolean mouseIn = isMouseOver(mouseX, mouseY) && mouseX < x + rw;
        int hoveredIndex = mouseIn ? indexAt(mouseY) : -1;
        ctx.enableScissor(x, y, x + w, y + h);
        int first = (int) (scroll / rowHeight);
        for (int i = first; i < items.size(); i++) {
            int ry = y + i * rowHeight - (int) scroll;
            if (ry >= y + h) break;
            boolean sel = i == selected;
            boolean hov = i == hoveredIndex;
            if (sel) {
                Theme.rect(ctx, x, ry, rw, rowHeight - 1, Theme.ROW_SELECTED);
                ctx.fill(x, ry + 1, x + 2, ry + rowHeight - 2, Theme.ACCENT);
            } else if (hov) {
                Theme.rect(ctx, x, ry, rw, rowHeight - 1, Theme.ROW_HOVER);
            }
            renderer.render(ctx, items.get(i), i, x, ry, rw, rowHeight, hov, sel);
        }
        ctx.disableScissor();

        if (hasScrollbar()) {
            int bx = x + w - SCROLLBAR_W;
            Theme.rect(ctx, bx, y, SCROLLBAR_W, h, 0x30FFFFFF);
            int thumbH = thumbHeight();
            int thumbY = thumbY();
            boolean barHover = isMouseOver(mouseX, mouseY) && mouseX >= x + w - SCROLLBAR_GRAB_W;
            Theme.rect(ctx, bx, thumbY, SCROLLBAR_W, thumbH,
                    draggingBar ? Theme.ACCENT : barHover ? 0xE0FFFFFF : 0xA0FFFFFF);
        }
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        if (selected >= 0 && selected < items.size()) {
            builder.put(NarrationPart.TITLE, Text.literal(narration.apply(items.get(selected))));
        }
    }
}
