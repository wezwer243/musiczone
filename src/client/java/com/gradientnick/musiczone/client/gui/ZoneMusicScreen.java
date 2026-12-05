package com.gradientnick.musiczone.client.gui;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.audio.MusicController;
import com.gradientnick.musiczone.client.audio.TrackTitles;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.config.Settings;
import com.gradientnick.musiczone.client.gui.widget.CycleRow;
import com.gradientnick.musiczone.client.gui.widget.FlatButton;
import com.gradientnick.musiczone.client.gui.widget.FlatList;
import com.gradientnick.musiczone.client.gui.widget.FlatTextField;
import com.gradientnick.musiczone.client.gui.widget.SliderRow;
import com.gradientnick.musiczone.client.gui.widget.Theme;
import com.gradientnick.musiczone.client.gui.widget.ToggleRow;
import com.gradientnick.musiczone.client.pack.ImportPreview;
import com.gradientnick.musiczone.client.pack.PackCodec;
import com.gradientnick.musiczone.client.pack.TrackSpec;
import com.gradientnick.musiczone.client.pack.Zone;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import com.gradientnick.musiczone.client.zone.ZoneTracker;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * 팩·구역 편집 + 설정 화면. /zm gui, 키 바인드, ModMenu 설정 버튼으로 연다.
 * 모든 편집은 즉시 팩 파일에 저장된다. 구역 좌표 자체는 지팡이/pos1·pos2로 잡고 여기서 "구역 생성"만 한다.
 *
 * 화면 구성: 위 머리줄(제목·탭·팩 선택·닫기) / 가운데 본문(탭별) / 아래 재생 막대(지금 곡·진행·조작).
 * 바닐라 텍스처 없이 {@link Theme} 색으로 직접 그린다. 480×270(1080p 자동 배율)에서도 겹치지 않게 맞췄다.
 */
public final class ZoneMusicScreen extends Screen {
    private enum Tab { ZONES, PACKS, SETTINGS }

    private static final int PAD = 6;
    private static final int GAP = 4;
    private static final int ROW = 20;
    private static final int HEADER_H = 22;
    private static final int FOOTER_H = 34;
    private static final int ZONE_ROW_H = 18;
    private static final int TRACK_ROW_H = 24;
    private static final int STATUS_TICKS = 100;
    private static final int CONFIRM_TICKS = 60;

    private final Screen parent;
    private final ZoneMusicClient mod = ZoneMusicClient.get();

    private Tab tab = Tab.ZONES;
    /** -1 = 기본 음악, 0.. = pack.zones 인덱스 */
    private int selectedZone = -1;
    private int selectedTrack = -1;
    private String sourceDraft = "";
    private String zoneNameDraft = "";
    private String status = "";
    private boolean statusError;
    private int statusTicks;
    /** 삭제 버튼을 한 번 눌러 확인 대기 중인 동작 ("zone" / "clear"), 아니면 null. */
    private String armedDelete;
    private int armedTicks;

    // 레이아웃 (init 에서 계산, render 에서 사용)
    private int fx0, fy0, fx1, fy1;
    private int bodyTop, bodyBottom;
    private int leftX, leftW, rightX, rightW;
    private int createTop;
    private int prioTextX = -1, prioTextY;
    private int[] settingsCards = new int[0];
    private String[] settingsCardTitles = new String[0];

    /** 다시 그릴 때 목록 스크롤 유지. */
    private double zoneScroll, trackScroll;
    private FlatList<Zone> zoneList;
    private FlatList<String> trackList;
    private FlatTextField sourceField;
    private FlatTextField zoneNameField;

    public ZoneMusicScreen(Screen parent) {
        super(Text.literal("ZoneMusic"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    // ---- 공통 ----

    private ZonePack pack() {
        return mod.activePack();
    }

    /** 선택된 구역. 기본 음악이면 이 월드의 기본 음악 항목. 팩이 없으면 null. */
    private Zone zone() {
        ZonePack p = pack();
        if (p == null) return null;
        if (selectedZone < 0 || selectedZone >= p.zones.size()) {
            selectedZone = -1;
            return p.defaultForEdit(mod.tracker().context());
        }
        return p.zones.get(selectedZone);
    }

    private boolean isDefaultSelected() {
        return selectedZone < 0;
    }

    private void setStatus(String msg, boolean error) {
        status = msg;
        statusError = error;
        statusTicks = STATUS_TICKS;
    }

    private boolean save() {
        ZonePack p = pack();
        if (p == null) return false;
        try {
            mod.packs().save(p);
            mod.tracker().invalidate();
            return true;
        } catch (IOException e) {
            setStatus(Lang.t("common.save_failed", e.getMessage()), true);
            return false;
        }
    }

    private void rebuild() {
        if (zoneList != null) zoneScroll = zoneList.scroll();
        if (trackList != null) trackScroll = trackList.scroll();
        if (sourceField != null) sourceDraft = sourceField.getText();
        if (zoneNameField != null) zoneNameDraft = zoneNameField.getText();
        clearAndInit();
    }

    // ---- 레이아웃 ----

    @Override
    protected void init() {
        sourceField = null;
        zoneNameField = null;
        zoneList = null;
        trackList = null;
        prioTextX = -1;
        settingsCards = new int[0];
        settingsCardTitles = new String[0];

        fx0 = PAD;
        fy0 = PAD;
        fx1 = width - PAD;
        fy1 = height - PAD;
        bodyTop = fy0 + HEADER_H + GAP;
        bodyBottom = fy1 - FOOTER_H - GAP;

        packNameField = null;
        packList = null;
        zoneRenameField = null;
        if (pack() != builtForPack) renamingZone = false;
        builtForPack = pack();
        initHeader();
        if (tab == Tab.ZONES) initZonesTab();
        else if (tab == Tab.PACKS) initPacksTab();
        else initSettingsTab();
        initFooter();
    }

    private void initHeader() {
        int hy = fy0 + 2;
        int hh = HEADER_H - 4;
        int x = fx0 + 8 + textRenderer.getWidth("♪ ZoneMusic") + 12;
        String tZones = Lang.t("gui.tab.zones"), tPacks = Lang.t("gui.tab.packs"), tSettings = Lang.t("gui.tab.settings");
        int wZ = btnW(tZones, 40), wP = btnW(tPacks, 40), wS = btnW(tSettings, 40);
        addDrawableChild(new FlatButton(x, hy, wZ, hh, tZones,
                tab == Tab.ZONES ? FlatButton.Style.TAB_ACTIVE : FlatButton.Style.TAB, () -> switchTab(Tab.ZONES)));
        addDrawableChild(new FlatButton(x + wZ + 2, hy, wP, hh, tPacks,
                tab == Tab.PACKS ? FlatButton.Style.TAB_ACTIVE : FlatButton.Style.TAB, () -> switchTab(Tab.PACKS)));
        addDrawableChild(new FlatButton(x + wZ + wP + 4, hy, wS, hh, tSettings,
                tab == Tab.SETTINGS ? FlatButton.Style.TAB_ACTIVE : FlatButton.Style.TAB, () -> switchTab(Tab.SETTINGS)));

        int closeW = hh;
        addDrawableChild(new FlatButton(fx1 - 2 - closeW, hy, closeW, hh, "✕", FlatButton.Style.GHOST, this::close)
                .tooltip(Lang.t("gui.close")));

        // 팩 선택: 누르면 펼쳐지는 목록 (그리기·클릭은 renderPackMenu / mouseClicked 에서)
        packMenuW = Math.min(170, Math.max(100, (fx1 - fx0) / 3));
        packMenuX = fx1 - 2 - closeW - GAP - packMenuW;
        packMenuY = hy;
        packMenuH = hh;
        ZonePack current = pack();
        String label = (current == null ? Lang.t("gui.no_pack") : Lang.t("gui.pack_label", current.name));
        packButton = new FlatButton(packMenuX, hy, packMenuW, hh, label + " ▾", () -> {
            packMenuOpen = !packMenuOpen;
        });
        packButton.tooltip(current == null ? Lang.t("gui.pack_button.none")
                : current.name + "\n" + packStateText(current) + "\n" + Lang.t("preview.target", current.describeTarget()));
        addDrawableChild(packButton);
    }

    private void switchTab(Tab t) {
        packMenuOpen = false;
        renamingZone = false;
        zoneRenameDraft = null;
        if (tab == t) return;
        tab = t;
        armedDelete = null;
        rebuild();
    }

    /** 버튼 폭: 글자가 잘리지 않게 (언어마다 길이가 달라서). */
    private int btnW(String label, int min) {
        return Math.max(min, textRenderer.getWidth(label) + 10);
    }

    // ---- 팩 상태 (목록·드롭다운·팩 탭 공용) ----

    private enum PackState { HERE, SEED_DIFFERS, ELSEWHERE, NO_WORLD, DISABLED }

    private PackState packState(ZonePack p) {
        WorldContext wc = mod.tracker().context();
        if (!p.enabled) return PackState.DISABLED;
        if (wc == null) return PackState.NO_WORLD;
        if (p.matches(wc)) return PackState.HERE;
        if (p.matchesExceptSeed(wc)) return PackState.SEED_DIFFERS;
        return PackState.ELSEWHERE;
    }

    private static int packStateColor(PackState s) {
        return switch (s) {
            case HERE -> Theme.ACCENT;
            case SEED_DIFFERS -> Theme.WARN;
            case DISABLED -> Theme.DANGER;
            default -> Theme.TEXT_MUTED;
        };
    }

    private static String packStateDot(PackState s) {
        return switch (s) {
            case HERE -> "●";
            case SEED_DIFFERS -> "◐";
            case DISABLED -> "×";
            default -> "○";
        };
    }

    private String packStateText(ZonePack p) {
        return switch (packState(p)) {
            case HERE -> "● " + Lang.t("pack.status.here");
            case SEED_DIFFERS -> "◐ " + Lang.t("pack.status.seed");
            case ELSEWHERE -> "○ " + Lang.t("pack.status.elsewhere");
            case NO_WORLD -> Lang.t("pack.status.no_world");
            case DISABLED -> "× " + Lang.t("pack.status.disabled");
        };
    }

    /** 팩을 편집 대상으로 고르고 화면을 그 팩 기준으로 다시 그린다. */
    private void selectPack(ZonePack p) {
        mod.setActivePack(p);
        selectedZone = -1;
        selectedTrack = -1;
        zoneScroll = 0;
        trackScroll = 0;
        armedDelete = null;
        packNameDraft = null;
        rebuild();
    }

    /** 지금 월드용 새 팩. */
    private void createPackHere() {
        try {
            ZonePack p = mod.createPackHere();
            selectPack(p);
            setStatus(Lang.t("gui.pack_created", p.name, p.describeTarget()), false);
        } catch (IOException | PackCodec.InvalidPackException e) {
            setStatus(Lang.t("gui.pack_create_failed", e.getMessage()), true);
        }
    }

    // ---- 머리줄 팩 드롭다운 ----

    private static final int MENU_ROW_H = 14;
    private FlatButton packButton;
    private boolean packMenuOpen;
    private int packMenuX, packMenuY, packMenuW, packMenuH;

    /** 드롭다운 항목: 팩들 + 새 팩 + 팩 관리. */
    private int packMenuRows() {
        return mod.packs().all().size() + 2;
    }

    private int packMenuTop() {
        return packMenuY + packMenuH + 1;
    }

    private int packMenuRowAt(double mx, double my) {
        int top = packMenuTop();
        if (mx < packMenuX || mx >= packMenuX + packMenuW || my < top) return -1;
        int row = (int) ((my - top - 2) / MENU_ROW_H);
        return row >= 0 && row < packMenuRows() ? row : -1;
    }

    private void renderPackMenu(DrawContext ctx, int mouseX, int mouseY) {
        if (!packMenuOpen) return;
        List<ZonePack> packs = mod.packs().all();
        int top = packMenuTop();
        int h = packMenuRows() * MENU_ROW_H + 4;
        // 다른 위젯·툴팁 위에. 1.21.6 부터는 GUI 행렬이 2D 라 z 가 없고 나중에 그린 것이 위에 온다(맨 끝에 그림)
        //? if <1.21.6 {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 400);
        //?}
        Theme.rect(ctx, packMenuX, top, packMenuW, h, Theme.CARD);
        Theme.outline(ctx, packMenuX, top, packMenuW, h, Theme.PANEL_BORDER);
        int hover = packMenuRowAt(mouseX, mouseY);
        ZonePack current = pack();
        for (int i = 0; i < packMenuRows(); i++) {
            int ry = top + 2 + i * MENU_ROW_H;
            if (i == hover) Theme.rect(ctx, packMenuX + 1, ry, packMenuW - 2, MENU_ROW_H, Theme.ROW_HOVER);
            int ty = ry + 3;
            if (i < packs.size()) {
                ZonePack p = packs.get(i);
                PackState s = packState(p);
                if (p == current) Theme.rect(ctx, packMenuX + 1, ry, 2, MENU_ROW_H, Theme.ACCENT);
                Theme.text(ctx, textRenderer, packStateDot(s), packMenuX + 6, ty, packStateColor(s));
                String count = Lang.t("gui.zone_count_short", p.zones.size());
                int cw = textRenderer.getWidth(count);
                Theme.textRight(ctx, textRenderer, count, packMenuX + packMenuW - 5, ty, Theme.TEXT_MUTED);
                Theme.textFit(ctx, textRenderer, p.name, packMenuX + 16, ty, packMenuW - 26 - cw,
                        p == current ? Theme.TEXT : 0xFFD0D6DC);
            } else if (i == packs.size()) {
                boolean inWorld = mod.tracker().context() != null;
                Theme.text(ctx, textRenderer, "+ " + Lang.t("gui.new_pack_here"), packMenuX + 6, ty, inWorld ? Theme.ACCENT : Theme.TEXT_MUTED);
            } else {
                Theme.text(ctx, textRenderer, Lang.t("gui.manage_packs") + "…", packMenuX + 6, ty, Theme.TEXT_DIM);
            }
        }
        //? if <1.21.6
        ctx.getMatrices().pop();
    }

    /** 드롭다운이 열려 있을 때의 클릭. 처리했으면 true. */
    private boolean packMenuClick(double mx, double my) {
        // 버튼 자체를 다시 누르면 닫기
        if (mx >= packMenuX && mx < packMenuX + packMenuW && my >= packMenuY && my < packMenuY + packMenuH) {
            packMenuOpen = false;
            return true;
        }
        int row = packMenuRowAt(mx, my);
        packMenuOpen = false;
        if (row < 0) return true; // 바깥 클릭: 닫기만
        List<ZonePack> packs = mod.packs().all();
        if (row < packs.size()) {
            selectPack(packs.get(row));
        } else if (row == packs.size()) {
            if (mod.tracker().context() == null) setStatus(Lang.t("gui.create_in_world_only"), true);
            else createPackHere();
        } else {
            switchTab(Tab.PACKS);
        }
        return true;
    }

    private void initFooter() {
        int by = fy1 - FOOTER_H + (FOOTER_H - ROW) / 2;
        int x = fx1 - 6;
        String importLabel = Lang.t("gui.import"), exportLabel = Lang.t("gui.export");
        int iw = btnW(importLabel, 52);
        x -= iw;
        addDrawableChild(new FlatButton(x, by, iw, ROW, importLabel, this::importClipboard)
                .tooltip(Lang.t("gui.import.tip")));
        int ew = btnW(exportLabel, 52);
        x -= GAP + ew;
        addDrawableChild(new FlatButton(x, by, ew, ROW, exportLabel, this::exportClipboard)
                .tooltip(Lang.t("gui.export.tip")));
        boolean paused = mod.music().isPaused();
        builtPaused = paused;
        String pauseLabel = paused ? "▶ " + Lang.t("player.play") : "|| " + Lang.t("player.pause");
        int pw = btnW(pauseLabel, 40);
        x -= GAP * 3 + pw;
        addDrawableChild(new FlatButton(x, by, pw, ROW, pauseLabel,
                paused ? FlatButton.Style.PRIMARY : FlatButton.Style.NORMAL, () -> {
            boolean now = mod.music().togglePause();
            setStatus(Lang.t(now ? "gui.paused" : "gui.resumed"), false);
            rebuild();
        }).tooltip(Lang.t(paused ? "player.play.tip" : "player.pause.tip") + " (/zm pause)"));
        String nextLabel = "▶▶ " + Lang.t("gui.next");
        int nw = btnW(nextLabel, 48);
        x -= GAP + nw;
        addDrawableChild(new FlatButton(x, by, nw, ROW, nextLabel, FlatButton.Style.PRIMARY, () ->
                setStatus(Lang.t(mod.music().skip() ? "cmd.skipped" : "seek.nothing"), false))
                .tooltip(Lang.t("player.next.tip")));
        footerButtonsX = x;
    }

    private int footerButtonsX;
    /** 재생 막대를 짤 때의 일시정지 상태. 다음 곡·명령어로 바뀌면 tick 에서 버튼 글자를 갱신한다. */
    private boolean builtPaused;
    /** 구역 머리줄: 이름 칸 오른쪽 끝, "우선" 글자 오른쪽 끝. */
    private int nameRight, prioLabelRight;
    /** 구역 이름 바꾸는 중 (이름 자리가 입력 칸). */
    private boolean renamingZone;
    private FlatTextField zoneRenameField;
    private String zoneRenameDraft;
    /** 마지막으로 화면을 짤 때의 편집 대상 팩. 바뀌면 tick 에서 다시 짠다. */
    private ZonePack builtForPack;
    /** 구역 탭 왼쪽 제목 옆 경고 (편집 중인 팩이 여기서 재생 안 될 때). */
    private String zoneWarnText;

    // ---- 구역 탭 ----

    private void initZonesTab() {
        ZonePack p = pack();
        int bodyW = fx1 - fx0;
        leftW = Math.max(130, Math.min(200, bodyW / 3));
        leftX = fx0;
        rightX = leftX + leftW + GAP;
        rightW = fx1 - rightX;

        // 왼쪽: 구역 목록
        int sectionH = 22 + ROW + GAP + 16 + 2 + 16;
        createTop = bodyBottom - 6 - sectionH;
        int listTop = bodyTop + 20;
        int listH = Math.max(ZONE_ROW_H * 2, createTop - 6 - listTop);
        // 목록 순서: 기본 음악(이 월드) → 이 월드의 구역 → 다른 월드(채널·차원)의 구역(흐리게)
        WorldContext wc = mod.tracker().context();
        List<Zone> zones = new ArrayList<>();
        if (p != null) {
            if (selectedZone >= p.zones.size()) selectedZone = -1;
            zones.add(p.defaultForEdit(wc));
            for (Zone z : p.zones) if (wc == null || z.appliesIn(wc)) zones.add(z);
            for (Zone z : p.zones) if (wc != null && !z.appliesIn(wc)) zones.add(z);
        }
        List<Zone> listed = zones;
        zoneList = new FlatList<>(leftX + 4, listTop, leftW - 8, listH, ZONE_ROW_H,
                this::renderZoneRow, z -> z.name, idx -> {
            ZonePack pk = pack();
            if (pk == null || idx < 0 || idx >= listed.size()) return;
            int newSel = pk.isDefaultZone(listed.get(idx)) ? -1 : pk.zones.indexOf(listed.get(idx));
            if (newSel != selectedZone) {
                selectedZone = newSel;
                selectedTrack = -1;
                trackScroll = 0;
                armedDelete = null;
                renamingZone = false;
                zoneRenameDraft = null;
                rebuild();
            }
        });
        zoneList.setEmptyText(wc != null
                ? Lang.t("gui.zones.empty_server") : Lang.t("gui.zones.empty"));
        zoneList.setScroll(zoneScroll);
        zoneList.setItems(zones, p == null ? -1 : zones.indexOf(zone()));
        addDrawableChild(zoneList);

        // 지금 편집 중인 팩이 이 서버에서 재생되지 않으면: 맞는 팩으로 전환 / 새 팩 버튼
        zoneWarnText = null;
        if (p != null && wc != null && packState(p) != PackState.HERE) {
            ZonePack here = mod.packFor(wc);
            zoneWarnText = "⚠ " + Lang.t(!p.enabled ? "gui.warn.disabled"
                    : packState(p) == PackState.SEED_DIFFERS ? "gui.warn.seed" : "gui.warn.other_server");
            String fixLabel = Lang.t(here != null && here != p ? "gui.warn.switch" : "gui.warn.new_pack");
            int bw = btnW(fixLabel, 40);
            FlatButton fix = here != null && here != p
                    ? new FlatButton(leftX + leftW - 4 - bw, bodyTop + 3, bw, 14, fixLabel, () -> selectPack(here))
                    .tooltip(Lang.t("gui.warn.not_here", p.name) + "\n" + Lang.t("gui.warn.switch.tip", here.name))
                    : new FlatButton(leftX + leftW - 4 - bw, bodyTop + 3, bw, 14, fixLabel, this::createPackHere)
                    .tooltip(Lang.t("gui.warn.not_here", p.name) + "\n"
                            + Lang.t(p.enabled ? "gui.warn.new_pack.tip" : "gui.warn.new_pack.tip_disabled"));
            addDrawableChild(fix);
        }

        // 왼쪽 아래: 새 구역
        int cy = createTop + 22;
        String createLabel = Lang.t("gui.create");
        int createW = btnW(createLabel, 40);
        zoneNameField = new FlatTextField(textRenderer, leftX + 6, cy, leftW - 12 - createW - GAP, ROW, Lang.t("gui.new_zone_name"));
        zoneNameField.setMaxLength(PackCodec.MAX_NAME_LENGTH);
        zoneNameField.setText(zoneNameDraft);
        addDrawableChild(zoneNameField);
        boolean hasSelection = mod.pos1 != null && mod.pos2 != null;
        addDrawableChild(new FlatButton(leftX + leftW - 6 - createW, cy, createW, ROW, createLabel, FlatButton.Style.PRIMARY, this::createZone)
                .enabled(hasSelection)
                .tooltip(Lang.t(hasSelection ? "gui.create.tip" : "gui.need_pos")));
        cy += ROW + GAP;
        addDrawableChild(new ToggleRow(leftX + 4, cy, leftW - 8, 16, Lang.t("gui.wand"), mod.settings().wandEnabled, v -> {
            mod.settings().wandEnabled = v;
            mod.saveSettings();
        }).tooltip(Lang.t("gui.wand.tip")));
        cy += 18;
        addDrawableChild(new ToggleRow(leftX + 4, cy, leftW - 8, 16, Lang.t("gui.show_zones"), mod.settings().showZones, v -> {
            mod.settings().showZones = v;
            mod.saveSettings();
        }));

        // 오른쪽: 구역 머리줄
        Zone z = zone();
        boolean hasPack = p != null;
        // 한 줄: [이름 ……] [이름][범위]  우선 [−] n [+]  [구역 삭제]   아래 줄: 좌표·월드 설명 (전체 폭)
        int hy = bodyTop + 4;
        int bh = 14;
        int hx = rightX + rightW - 6;
        zoneRenameField = null;
        nameRight = hx;
        if (hasPack && z != null) {
            if (isDefaultSelected()) {
                renamingZone = false;
                boolean armed = "clear".equals(armedDelete);
                String clearLabel = Lang.t(armed ? "gui.clear.confirm" : "gui.clear");
                int cw = btnW(clearLabel, 62);
                hx -= cw;
                addDrawableChild(new FlatButton(hx, hy, cw, bh, clearLabel, FlatButton.Style.DANGER,
                        () -> confirmThen("clear", this::removeZone))
                        .enabled(!z.tracks.isEmpty()));
            } else {
                boolean armed = "zone".equals(armedDelete);
                String delLabel = Lang.t(armed ? "gui.delete.confirm" : "gui.delete_zone");
                int dw = btnW(delLabel, 56);
                hx -= dw;
                addDrawableChild(new FlatButton(hx, hy, dw, bh, delLabel, FlatButton.Style.DANGER,
                        () -> confirmThen("zone", this::removeZone)));
                hx -= GAP * 2 + 16;
                addDrawableChild(new FlatButton(hx, hy, 16, bh, "+", () -> changePriority(1))
                        .tooltip(Lang.t("gui.priority_up")));
                hx -= 22;
                prioTextX = hx + 11;
                prioTextY = hy + 3;
                hx -= 16;
                addDrawableChild(new FlatButton(hx, hy, 16, bh, "−", () -> changePriority(-1))
                        .tooltip(Lang.t("gui.priority_down")));
                prioLabelRight = hx - 3;
                hx -= 3 + textRenderer.getWidth(Lang.t("gui.priority")) + GAP * 2;

                // 범위 바꾸기: 찍어 둔 pos1·pos2 로 (두 번 눌러 확인)
                boolean hasSel = mod.pos1 != null && mod.pos2 != null;
                boolean resizeArmed = "resize".equals(armedDelete);
                hx -= 30;
                String newBounds = hasSel ? "(" + Math.min(mod.pos1.getX(), mod.pos2.getX()) + "," + Math.min(mod.pos1.getY(), mod.pos2.getY())
                        + "," + Math.min(mod.pos1.getZ(), mod.pos2.getZ()) + ") ~ (" + Math.max(mod.pos1.getX(), mod.pos2.getX())
                        + "," + Math.max(mod.pos1.getY(), mod.pos2.getY()) + "," + Math.max(mod.pos1.getZ(), mod.pos2.getZ()) + ")" : "";
                String resizeLabel = Lang.t(resizeArmed ? "gui.resize.confirm" : "gui.resize");
                int rzw = btnW(resizeLabel, 30);
                hx += 30 - rzw;
                addDrawableChild(new FlatButton(hx, hy, rzw, bh, resizeLabel,
                        resizeArmed ? FlatButton.Style.PRIMARY : FlatButton.Style.NORMAL,
                        () -> confirmThen("resize", this::resizeZone))
                        .enabled(hasSel)
                        .tooltip(hasSel ? Lang.t("gui.resize.tip") + "\n"
                                + z.describeBounds() + " → " + newBounds
                                : Lang.t("gui.need_pos_new")));

                // 이름 바꾸기: 누르면 이름 자리가 입력 칸으로
                String nameLabel = Lang.t(renamingZone ? "gui.ok" : "gui.rename_short");
                int nmw = btnW(nameLabel, 30);
                hx -= 2 + nmw;
                if (renamingZone) {
                    addDrawableChild(new FlatButton(hx, hy, nmw, bh, nameLabel, FlatButton.Style.PRIMARY, this::renameZone)
                            .tooltip(Lang.t("gui.rename.confirm_tip")));
                } else {
                    addDrawableChild(new FlatButton(hx, hy, nmw, bh, nameLabel, () -> {
                        renamingZone = true;
                        zoneRenameDraft = null;
                        rebuild();
                    }).tooltip(Lang.t("gui.rename_zone.tip")));
                }
                nameRight = hx - 4;
                if (renamingZone) {
                    zoneRenameField = new FlatTextField(textRenderer, rightX + 6, hy, nameRight - (rightX + 6), bh, Lang.t("gui.zone_name"));
                    zoneRenameField.setMaxLength(PackCodec.MAX_NAME_LENGTH);
                    zoneRenameField.setText(zoneRenameDraft != null ? zoneRenameDraft : z.name);
                    zoneRenameField.setChangedListener(t -> zoneRenameDraft = t);
                    addDrawableChild(zoneRenameField);
                    setInitialFocus(zoneRenameField);
                }
            }
            if (isDefaultSelected()) nameRight = hx - 4;
        }

        // 오른쪽: 곡 목록
        int controlsH = ROW * 2 + GAP;
        int trackTop = bodyTop + 38;
        int trackH = Math.max(TRACK_ROW_H * 2, bodyBottom - 6 - controlsH - GAP - trackTop);
        trackList = new FlatList<>(rightX + 4, trackTop, rightW - 8, trackH, TRACK_ROW_H,
                this::renderTrackRow, s -> mod.music().titles().displayTitle(s), idx -> {
            if (idx != selectedTrack) {
                selectedTrack = idx;
                rebuild(); // 삭제·▲·▼ 버튼 활성 상태 갱신
            }
        });
        List<String> tracks = new ArrayList<>();
        if (z != null) {
            tracks.addAll(z.tracks);
            for (String t : tracks) mod.music().titles().request(t);
            if (selectedTrack >= z.tracks.size()) selectedTrack = -1;
        }
        trackList.setEmptyText(!hasPack
                ? Lang.t("gui.tracks.empty_no_pack")
                : Lang.t("gui.tracks.empty"));
        trackList.setScroll(trackScroll);
        trackList.setItems(tracks, selectedTrack);
        addDrawableChild(trackList);

        // 오른쪽 아래: 음원 입력
        int ry = bodyBottom - 6 - controlsH;
        String addLabel = "+ " + Lang.t("gui.add");
        int addW = btnW(addLabel, 46);
        sourceField = new FlatTextField(textRenderer, rightX + 6, ry, rightW - 12 - addW - GAP, ROW, Lang.t("gui.source.placeholder"));
        sourceField.setMaxLength(PackCodec.MAX_SOURCE_LENGTH);
        sourceField.setText(sourceDraft);
        sourceField.setTooltip(Tooltip.of(Text.literal(
                Lang.t("gui.source.tip") + "\n"
                        + Lang.t("cmd.status.music_dir", ConfigIO.musicDir()))));
        addDrawableChild(sourceField);
        addDrawableChild(new FlatButton(rightX + rightW - 6 - addW, ry, addW, ROW, addLabel, FlatButton.Style.PRIMARY, this::addTrack)
                .enabled(hasPack)
                .tooltip(Lang.t("gui.add.tip")));

        // 오른쪽 맨 아래: 재생 방식 · 순서 · 삭제 · 볼륨
        ry += ROW + GAP;
        int rx = rightX + 6;
        CycleRow<String> mode = new CycleRow<>(rx, ry, 62, ROW, null,
                List.of(Zone.MODE_LOOP, Zone.MODE_SHUFFLE, Zone.MODE_ONCE),
                z != null ? z.mode : Zone.MODE_LOOP,
                ZoneMusicScreen::modeName,
                m -> Lang.t("gui.mode.tip", modeName(m)),
                v -> {
                    Zone sel = zone();
                    if (sel == null) return;
                    sel.mode = v; // 기본 음악도 이 월드의 기본 음악 항목(Zone)
                    save();
                });
        mode.active = hasPack;
        addDrawableChild(mode);
        rx += 62 + GAP;
        addDrawableChild(new FlatButton(rx, ry, 20, ROW, "▲", () -> moveTrack(-1))
                .enabled(z != null && selectedTrack > 0).tooltip(Lang.t("gui.move_up")));
        rx += 20 + 2;
        addDrawableChild(new FlatButton(rx, ry, 20, ROW, "▼", () -> moveTrack(1))
                .enabled(z != null && selectedTrack >= 0 && selectedTrack < z.tracks.size() - 1).tooltip(Lang.t("gui.move_down")));
        rx += 20 + 2;
        addDrawableChild(new FlatButton(rx, ry, 36, ROW, Lang.t("gui.delete"), FlatButton.Style.DANGER, this::removeTrack)
                .enabled(z != null && selectedTrack >= 0).tooltip(Lang.t("gui.delete_track.tip")));
        rx += 36 + GAP * 2;
        int volW = rightX + rightW - 6 - rx;
        if (volW >= 70) {
            SliderRow vol = new SliderRow(rx, ry, volW, ROW, Lang.t("mini.volume"), Math.min(70, volW / 2), z != null ? z.volume : 1f, 100,
                    v -> Math.round(v * 100) + "%",
                    v -> {
                        Zone sel = zone();
                        if (sel != null) sel.volume = (float) v;
                    },
                    this::save);
            vol.active = hasPack;
            vol.setTooltip(Tooltip.of(Text.literal(Lang.t("gui.zone_volume.tip"))));
            addDrawableChild(vol);
        }
    }

    /** 위험한 버튼은 두 번 눌러야 실행. 첫 번째는 확인 대기 상태로만 바꾼다. */
    private void confirmThen(String key, Runnable action) {
        if (key.equals(armedDelete)) {
            armedDelete = null;
            action.run();
        } else {
            armedDelete = key;
            armedTicks = CONFIRM_TICKS;
            rebuild();
        }
    }

    private void renderZoneRow(DrawContext ctx, Zone z, int index, int x, int y, int w, int h, boolean hovered, boolean selected) {
        ZonePack p = pack();
        boolean isDefault = p != null && p.isDefaultZone(z);
        ZoneTracker.Match here = mod.tracker().current();
        boolean inside = here != null && here.zone() == z;
        WorldContext wc = mod.tracker().context();
        boolean elsewhere = !isDefault && wc != null && !z.appliesIn(wc);
        int ty = y + (h - 8) / 2;
        String count = isDefault && z.tracks.isEmpty() ? Lang.t("common.none") : elsewhere ? Lang.t("gui.other_world") : Lang.t("drop.count", z.tracks.size());
        int countW = textRenderer.getWidth(count);
        Theme.textRight(ctx, textRenderer, count, x + w - 5, ty, Theme.TEXT_MUTED);
        int nx = x + 7;
        if (isDefault) {
            Theme.text(ctx, textRenderer, "♪", nx, ty, Theme.ACCENT);
            nx += 10;
        } else if (inside) {
            Theme.text(ctx, textRenderer, "●", nx, ty, Theme.ACCENT);
            nx += 10;
        } else if (elsewhere) {
            Theme.text(ctx, textRenderer, "○", nx, ty, Theme.TEXT_MUTED);
            nx += 10;
        }
        String name = isDefault ? Lang.t("zone.default_music") : z.name;
        Theme.textFit(ctx, textRenderer, name, nx, ty, x + w - 10 - countW - nx,
                selected ? Theme.TEXT : isDefault ? Theme.TEXT_DIM : elsewhere ? Theme.TEXT_MUTED : 0xFFD0D6DC);
    }

    private boolean isPlayingHere(String source) {
        MusicController.NowPlaying np = mod.music().nowPlayingInfo();
        return np != null && np.zone() != null && np.zone().zone() == zone() && source.equals(np.source());
    }

    private void renderTrackRow(DrawContext ctx, String source, int index, int x, int y, int w, int h, boolean hovered, boolean selected) {
        TrackTitles titles = mod.music().titles();
        TrackTitles.Info info = titles.get(source);
        boolean playing = isPlayingHere(source);
        String plain = TrackSpec.stripFragment(source);

        int numCx = x + 13;
        Theme.textCenter(ctx, textRenderer, playing ? "▶" : String.valueOf(index + 1), numCx, y + 8,
                playing ? Theme.ACCENT : Theme.TEXT_MUTED);
        int tx = x + 26;

        String right;
        if (info != null && info.durationMs > 0) right = TrackSpec.format(info.durationMs);
        else if (titles.isPending(source)) right = "…";
        else right = "";
        int rightTextW = textRenderer.getWidth(right);
        Theme.textRight(ctx, textRenderer, right, x + w - 6, y + 4, Theme.TEXT_DIM);
        Theme.textFit(ctx, textRenderer, titles.displayTitle(source), tx, y + 4, x + w - 12 - rightTextW - tx,
                playing ? Theme.ACCENT : Theme.TEXT);

        int sy = y + 13;
        int bw;
        if (plain.startsWith(PackCodec.LOCAL_PREFIX)) bw = Theme.badge(ctx, textRenderer, Lang.t("gui.badge.file"), tx, sy, Theme.BADGE_LOCAL);
        else if (PackCodec.isYoutube(plain)) bw = Theme.badge(ctx, textRenderer, "YT", tx, sy, Theme.BADGE_YOUTUBE);
        else bw = Theme.badge(ctx, textRenderer, Lang.t("gui.badge.link"), tx, sy, Theme.BADGE_LINK);
        String sub;
        if (info != null && !info.author.isBlank()) sub = info.author + "  ·  " + displaySource(plain);
        else sub = displaySource(plain);
        Theme.textFit(ctx, textRenderer, sub, tx + bw + 4, sy + 1, x + w - 8 - (tx + bw + 4), Theme.TEXT_MUTED);
    }

    /** 곡 아래 줄에 보일 음원: local: 접두어와 https:// 는 떼고. */
    private static String displaySource(String plain) {
        if (plain.startsWith(PackCodec.LOCAL_PREFIX)) return plain.substring(PackCodec.LOCAL_PREFIX.length());
        if (plain.startsWith("https://")) return plain.substring("https://".length());
        return plain;
    }

    // ---- 설정 탭 ----

    private void initSettingsTab() {
        Settings s = mod.settings();
        int bodyW = fx1 - fx0;
        // 팩 적용 대상은 팩 탭으로 옮겨서 카드가 두 개: 넓으면 나란히, 좁으면 위아래
        int cols = bodyW >= 300 ? 2 : 1;
        int colW = Math.min(260, (bodyW - GAP * (cols - 1)) / cols);
        int rowH = 18;
        int rowStep = 20;
        int head = 16;

        List<Integer> cards = new ArrayList<>();
        List<String> cardTitles = new ArrayList<>();

        // 카드 1: 재생
        int cx = fx0;
        int cy = bodyTop;
        int innerX = cx + 4, innerW = colW - 8;
        int labelW = Math.max(70, innerW * 11 / 20);
        int y = cy + head + 2;
        addDrawableChild(new SliderRow(innerX, y, innerW, rowH, Lang.t("gui.set.volume"), labelW, s.volume, 100,
                v -> Math.round(v * 100) + "%", v -> s.volume = (float) v, mod::saveSettings));
        y += rowStep;
        addDrawableChild(new SliderRow(innerX, y, innerW, rowH, Lang.t("gui.set.fade"), labelW, s.fadeMs / 5000.0, 50,
                v -> Lang.t("gui.seconds", String.format("%.1f", v * 5)), v -> s.fadeMs = (int) Math.round(v * 5000), mod::saveSettings));
        y += rowStep;
        SliderRow exit = new SliderRow(innerX, y, innerW, rowH, Lang.t("gui.set.exit_delay"), labelW, Math.min(1.0, s.exitDelayMs / 10000.0), 100,
                v -> Lang.t("gui.seconds", String.format("%.1f", v * 10)), v -> s.exitDelayMs = (int) Math.round(v * 10000), mod::saveSettings);
        exit.setTooltip(Tooltip.of(Text.literal(Lang.t("gui.set.exit_delay.tip"))));
        addDrawableChild(exit);
        y += rowStep;
        addDrawableChild(new ToggleRow(innerX, y, innerW, rowH, Lang.t("gui.set.resume"), s.resumePlayback, v -> {
            s.resumePlayback = v;
            mod.saveSettings();
        }).tooltip(Lang.t("gui.set.resume.tip")));
        y += rowStep;
        addDrawableChild(new CycleRow<>(innerX, y, innerW, rowH, Lang.t("gui.set.vanilla"),
                List.of(Settings.VANILLA_ON, Settings.VANILLA_ZONE, Settings.VANILLA_OFF), s.vanillaMusic,
                v -> switch (v) {
                    case Settings.VANILLA_OFF -> Lang.t("gui.set.vanilla.off");
                    case Settings.VANILLA_ZONE -> Lang.t("gui.set.vanilla.zone");
                    default -> Lang.t("gui.set.vanilla.on");
                },
                v -> Lang.t("gui.set.vanilla.tip", Lang.t(switch (v) {
                    case Settings.VANILLA_OFF -> "gui.set.vanilla.off.tip";
                    case Settings.VANILLA_ZONE -> "gui.set.vanilla.zone.tip";
                    default -> "gui.set.vanilla.on.tip";
                })),
                v -> {
                    s.vanillaMusic = v;
                    mod.saveSettings();
                }));
        y += rowStep;
        addDrawableChild(new CycleRow<>(innerX, y, innerW, rowH, Lang.t("gui.set.unfocused"),
                List.of(Settings.UNFOCUSED_PAUSE, Settings.UNFOCUSED_MUTE, Settings.UNFOCUSED_PLAY), s.unfocused,
                com.gradientnick.musiczone.client.command.ZmCommand::unfocusedName,
                v -> Lang.t("gui.set.unfocused.tip", Lang.t(switch (v) {
                    case Settings.UNFOCUSED_MUTE -> "cmd.unfocused.mute";
                    case Settings.UNFOCUSED_PLAY -> "cmd.unfocused.play";
                    default -> "cmd.unfocused.pause";
                })),
                v -> {
                    s.unfocused = v;
                    mod.saveSettings();
                }));
        y += rowStep;
        cards.add(cx); cards.add(cy); cards.add(colW); cards.add(y + 2 - cy);
        cardTitles.add(Lang.t("gui.set.card.playback"));

        // 카드 2: 표시·도구
        if (cols == 2) {
            cx += colW + GAP;
            cy = bodyTop;
        } else {
            cy = y + 2 + GAP;
        }
        innerX = cx + 4;
        innerW = colW - 8;
        y = cy + head + 2;
        addDrawableChild(new CycleRow<>(innerX, y, innerW, rowH, Lang.t("gui.set.notice"),
                List.of(Settings.NOTICE_TOAST, Settings.NOTICE_CHAT, Settings.NOTICE_OFF), s.songNotice,
                v -> switch (v) {
                    case Settings.NOTICE_CHAT -> Lang.t("notice.chat");
                    case Settings.NOTICE_OFF -> Lang.t("common.off");
                    default -> Lang.t("gui.set.notice.screen");
                },
                v -> Lang.t("gui.set.notice.tip", Lang.t(switch (v) {
                    case Settings.NOTICE_CHAT -> "gui.set.notice.chat.tip";
                    case Settings.NOTICE_OFF -> "gui.set.notice.off.tip";
                    default -> "gui.set.notice.toast.tip";
                })),
                v -> {
                    s.songNotice = v;
                    mod.saveSettings();
                }));
        y += rowStep;
        addDrawableChild(new ToggleRow(innerX, y, innerW, rowH, Lang.t("gui.set.messages"), s.showZoneMessages, v -> {
            s.showZoneMessages = v;
            mod.saveSettings();
        }).tooltip(Lang.t("gui.set.messages.tip")));
        y += rowStep;
        addDrawableChild(new ToggleRow(innerX, y, innerW, rowH, Lang.t("gui.wand"), s.wandEnabled, v -> {
            s.wandEnabled = v;
            mod.saveSettings();
        }).tooltip(Lang.t("gui.wand.tip")));
        y += rowStep;
        addDrawableChild(new ToggleRow(innerX, y, innerW, rowH, Lang.t("gui.show_zones"), s.showZones, v -> {
            s.showZones = v;
            mod.saveSettings();
        }).tooltip(Lang.t("gui.show_zones.tip")));
        y += rowStep;
        addDrawableChild(new CycleRow<>(innerX, y, innerW, rowH, Lang.t("gui.set.miniplayer"), Settings.POSITIONS, s.miniPlayerPos,
                Settings::positionName,
                v -> Lang.t("gui.set.miniplayer.tip", Settings.positionName(v)),
                v -> {
                    s.miniPlayerPos = v;
                    mod.saveSettings();
                }));
        y += rowStep;
        cards.add(cx); cards.add(cy); cards.add(colW); cards.add(y + 2 - cy);
        cardTitles.add(Lang.t("gui.set.card.display"));

        settingsCards = cards.stream().mapToInt(Integer::intValue).toArray();
        settingsCardTitles = cardTitles.toArray(new String[0]);
    }

    /**
     * 팩 적용 대상 한 필드용 줄. 선택지는 [지금 값, *, (팩에 이미 들어 있는 다른 값)].
     * 글자는 짧게, 실제 값은 툴팁으로.
     */
    private CycleRow<String> targetRow(int x, int y, int w, int h, String label, String hereName, String otherName,
                                       String here, String current, Consumer<String> setter) {
        List<String> values = new ArrayList<>();
        if (here != null) values.add(here);
        values.add(ZonePack.ANY);
        if (!values.contains(current)) values.add(current);
        return new CycleRow<>(x, y, w, h, label, values, current,
                v -> ZonePack.ANY.equals(v) ? Lang.t("gui.target.all") : v.equals(here) ? hereName : otherName,
                v -> ZonePack.ANY.equals(v) ? Lang.t("gui.target.all.tip", label) : v,
                v -> {
                    setter.accept(v);
                    ZonePack p = pack();
                    if (p != null && save()) setStatus(Lang.t("cmd.pack.target", p.name, p.describeTarget()), false);
                });
    }

    // ---- 팩 탭 ----

    private static final int PACK_ROW_H = 22;
    private FlatList<ZonePack> packList;
    private FlatTextField packNameField;
    /** 이름 칸에 쓰다 만 글자 (다시 그릴 때 유지). null 이면 팩 이름. */
    private String packNameDraft;
    private int[] packDividers = new int[0];
    private int packStatusY = -1, packTargetTitleY, packInfoY, packWorldNoteY;

    private void initPacksTab() {
        ZonePack p = pack();
        WorldContext wc = mod.tracker().context();
        boolean inWorld = wc != null;
        int bodyW = fx1 - fx0;
        leftW = Math.max(130, Math.min(200, bodyW / 3));
        leftX = fx0;
        rightX = leftX + leftW + GAP;
        rightW = fx1 - rightX;
        packStatusY = -1;
        packDividers = new int[0];

        // 왼쪽: 팩 목록 + 새 팩
        createTop = bodyBottom - (6 + ROW + GAP + ROW + 6);
        int listTop = bodyTop + 20;
        int listH = Math.max(PACK_ROW_H * 2, createTop - 4 - listTop);
        List<ZonePack> packs = mod.packs().all();
        packList = new FlatList<>(leftX + 4, listTop, leftW - 8, listH, PACK_ROW_H,
                this::renderPackRow, x -> x.name, idx -> {
            if (idx >= 0 && idx < packs.size() && packs.get(idx) != pack()) selectPack(packs.get(idx));
        });
        packList.setEmptyText(Lang.t("gui.packs.empty"));
        packList.setItems(packs, p == null ? -1 : packs.indexOf(p));
        addDrawableChild(packList);

        int by = createTop + 6;
        addDrawableChild(new FlatButton(leftX + 6, by, leftW - 12, ROW, "+ " + Lang.t("gui.new_pack_here"), FlatButton.Style.PRIMARY,
                this::createPackHere)
                .enabled(inWorld)
                .tooltip(inWorld ? Lang.t("gui.new_pack.tip")
                        : Lang.t("common.in_world_only")));
        by += ROW + GAP;
        addDrawableChild(new FlatButton(leftX + 6, by, leftW - 12, ROW, Lang.t("gui.reload_packs"), () -> {
            mod.packs().reload();
            mod.tracker().invalidate();
            selectedZone = -1;
            selectedTrack = -1;
            setStatus(Lang.t("cmd.reloaded", mod.packs().all().size()), false);
            rebuild();
        }).tooltip(Lang.t("gui.reload_packs.tip")));

        if (p == null) return; // 오른쪽 안내 문구는 renderPacksOverlay

        // 오른쪽: 고른 팩 상세
        int rx = rightX + 6;
        int rw = rightW - 12;
        int y = bodyTop + 6;

        String renameLabel = Lang.t("gui.rename");
        int renameW = btnW(renameLabel, 50);
        packNameField = new FlatTextField(textRenderer, rx, y, rw - renameW - GAP, ROW, Lang.t("gui.pack_name"));
        packNameField.setMaxLength(PackCodec.MAX_NAME_LENGTH);
        packNameField.setText(packNameDraft != null ? packNameDraft : p.name);
        packNameField.setChangedListener(s -> packNameDraft = s);
        addDrawableChild(packNameField);
        addDrawableChild(new FlatButton(rx + rw - renameW, y, renameW, ROW, renameLabel, this::renamePack)
                .tooltip(Lang.t("gui.rename_pack.tip")));
        y += ROW + 4;

        // 상태 줄 (글자는 overlay) + 여기서 재생되게 맞추기
        packStatusY = y + 3;
        PackState state = packState(p);
        if (inWorld && (state == PackState.SEED_DIFFERS || state == PackState.ELSEWHERE)) {
            String fitLabel = Lang.t("gui.use_here");
            int fitW = btnW(fitLabel, 64);
            addDrawableChild(new FlatButton(rx + rw - fitW, y, fitW, 14, fitLabel, () -> {
                p.targetTo(wc);
                if (save()) setStatus(Lang.t("gui.use_here.done", p.name, p.describeTarget()), false);
                rebuild();
            }).tooltip(Lang.t("gui.use_here.tip")));
        }
        y += 16;

        addDrawableChild(new ToggleRow(rx - 2, y, rw + 4, 18, Lang.t("gui.pack_enabled"), p.enabled, v -> {
            p.enabled = v;
            if (save()) setStatus(Lang.t(v ? "cmd.pack.enabled" : "cmd.pack.disabled", p.name), false);
        }).tooltip(Lang.t("gui.pack_enabled.tip")));
        y += 20;

        int divider1 = y + 2;
        y += 6;
        packTargetTitleY = y + 2;
        y += 14;
        addDrawableChild(targetRow(rx - 2, y, rw + 4, 18, Lang.t("gui.target.server"), Lang.t("pack.state.this_server"), Lang.t("pack.state.other_server"),
                inWorld ? wc.server() : null, p.server, v -> p.server = v));
        y += 20;
        // 구역별 월드 안내 (글자는 overlay)
        packWorldNoteY = y + 3;

        // 아래: 정보 줄 + 구역 편집 · 내보내기 · 삭제
        int bottomY = bodyBottom - 6 - ROW;
        packInfoY = bottomY - 13;
        int divider2 = packInfoY - 5;
        packDividers = new int[]{divider1, divider2};
        int bw = (rw - GAP * 2) / 3;
        addDrawableChild(new FlatButton(rx, bottomY, bw, ROW, Lang.t("gui.edit_zones") + " →", FlatButton.Style.PRIMARY,
                () -> switchTab(Tab.ZONES)).tooltip(Lang.t("gui.edit_zones.tip")));
        addDrawableChild(new FlatButton(rx + bw + GAP, bottomY, bw, ROW, Lang.t("gui.export"), this::exportClipboard)
                .tooltip(Lang.t("gui.export.tip")));
        boolean armed = "pack".equals(armedDelete);
        addDrawableChild(new FlatButton(rx + (bw + GAP) * 2, bottomY, rw - (bw + GAP) * 2, ROW,
                Lang.t(armed ? "gui.delete.confirm" : "gui.delete_pack"), armed ? FlatButton.Style.DANGER : FlatButton.Style.GHOST, () -> {
            if (!"pack".equals(armedDelete)) {
                armedDelete = "pack";
                armedTicks = CONFIRM_TICKS;
                rebuild();
                return;
            }
            armedDelete = null;
            deletePack(p);
        }).tooltip(Lang.t("gui.delete_pack.tip")));
    }

    private void renderPackRow(DrawContext ctx, ZonePack p, int index, int x, int y, int w, int h, boolean hovered, boolean selected) {
        PackState s = packState(p);
        Theme.text(ctx, textRenderer, packStateDot(s), x + 6, y + 4, packStateColor(s));
        String count = Lang.t("gui.zone_count_short", p.zones.size());
        int cw = textRenderer.getWidth(count);
        Theme.textRight(ctx, textRenderer, count, x + w - 5, y + 4, Theme.TEXT_MUTED);
        Theme.textFit(ctx, textRenderer, p.name, x + 16, y + 4, w - 26 - cw, selected ? Theme.TEXT : 0xFFD0D6DC);
        Theme.textFit(ctx, textRenderer, shortTarget(p), x + 16, y + 13, w - 22, Theme.TEXT_MUTED);
    }

    /** 목록용 짧은 적용 대상: "dose.kr · 월드 2곳" */
    private static String shortTarget(ZonePack p) {
        String server = ZonePack.ANY.equals(p.server) ? Lang.t("target.all_servers") : p.server.startsWith(WorldContext.LOCAL_PREFIX)
                ? Lang.t("gui.singleplayer", p.server.substring(WorldContext.LOCAL_PREFIX.length())) : p.server;
        int worlds = p.worldCount();
        return server + (worlds > 0 ? " · " + Lang.t("cmd.pack.worlds", worlds) : "");
    }

    private void renderPacksOverlay(DrawContext ctx) {
        Theme.text(ctx, textRenderer, Lang.t("gui.tab.packs"), leftX + 8, bodyTop + 7, Theme.TEXT_DIM);
        Theme.textRight(ctx, textRenderer, String.valueOf(mod.packs().all().size()), leftX + leftW - 8, bodyTop + 7, Theme.TEXT_MUTED);

        ZonePack p = pack();
        int rx = rightX + 8;
        int rw = rightW - 16;
        if (p == null) {
            boolean inWorld = mod.tracker().context() != null;
            Theme.text(ctx, textRenderer, Lang.t(inWorld ? "gui.packs.none_here" : "gui.packs.none_selected"),
                    rx, bodyTop + 10, Theme.TEXT);
            String help = inWorld
                    ? Lang.t("gui.packs.none_here.help")
                    : Lang.t("gui.packs.pick");
            int ly = bodyTop + 26;
            for (String para : help.split("\n")) {
                for (OrderedText line : textRenderer.wrapLines(Text.literal(para), rw)) {
                    ctx.drawText(textRenderer, line, rx, ly, Theme.TEXT_DIM, false);
                    ly += 10;
                }
                ly += 4;
            }
            return;
        }
        if (packStatusY >= 0) {
            PackState s = packState(p);
            boolean hasFitButton = mod.tracker().context() != null
                    && (s == PackState.SEED_DIFFERS || s == PackState.ELSEWHERE);
            Theme.textFit(ctx, textRenderer, packStateText(p), rx - 2, packStatusY, rw - (hasFitButton ? 70 : 0),
                    packStateColor(s));
            Theme.text(ctx, textRenderer, Lang.t("gui.target.title"), rx - 2, packTargetTitleY, Theme.TEXT_DIM);
            int ly = packWorldNoteY;
            for (OrderedText line : textRenderer.wrapLines(Text.literal(
                    Lang.t("gui.target.world_note")), rw)) {
                if (ly > packInfoY - 16) break;
                ctx.drawText(textRenderer, line, rx - 2, ly, Theme.TEXT_MUTED, false);
                ly += 10;
            }
            WorldContext wc = mod.tracker().context();
            int here = 0;
            for (Zone z : p.zones) if (wc != null && z.appliesIn(wc)) here++;
            int defaults = p.defaultTrackCount();
            String info = Lang.t("cmd.pack.zones", p.zones.size()) + (wc != null && p.matches(wc) ? " " + Lang.t("cmd.pack.zones_here", here) : "")
                    + " · " + Lang.t("cmd.pack.worlds", p.worldCount())
                    + (defaults > 0 ? " · " + Lang.t("preview.defaults", defaults) : "")
                    + (p.author != null && !p.author.isBlank() ? " · " + Lang.t("gui.author", p.author) : "");
            Theme.textFit(ctx, textRenderer, info, rx - 2, packInfoY, rw, Theme.TEXT_MUTED);
        }
    }

    private void renamePack() {
        ZonePack p = pack();
        if (p == null || packNameField == null) return;
        String old = p.name;
        String name = packNameField.getText().trim();
        if (name.equals(old)) return;
        try {
            mod.packs().rename(p, name);
        } catch (IOException e) {
            setStatus(Lang.t("gui.rename_failed", e.getMessage()), true);
            return;
        }
        mod.setActivePack(p);
        mod.tracker().invalidate();
        packNameDraft = null;
        setStatus(Lang.t("cmd.pack.renamed", old, p.name), false);
        rebuild();
    }

    private void deletePack(ZonePack p) {
        try {
            mod.packs().delete(p);
        } catch (IOException e) {
            setStatus(Lang.t("cmd.delete_failed", e.getMessage()), true);
            return;
        }
        mod.tracker().invalidate();
        // 다음 편집 대상: 이 월드의 팩, 없으면 비움
        selectPack(mod.packFor(mod.tracker().context()));
        setStatus(Lang.t("cmd.pack.deleted", p.name), false);
    }

    // ---- 동작 ----

    // 입력 메서드는 1.21.9 에서 인자가 Click·KeyInput 으로 바뀌었다. 본문은 공용 메서드(handleKey·seekPress 등)에.
    //? if >=1.21.9 {
    /*@Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return handleKey(input.key()) || super.keyPressed(input);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (packMenuOpen) return packMenuClick(click.x(), click.y());
        return seekPress(click.x(), click.y(), click.button()) || super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.gui.Click click, double deltaX, double deltaY) {
        return seekDrag(click.x()) || super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.gui.Click click) {
        return seekRelease(click.button()) || super.mouseReleased(click);
    }
    *///?} else {
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return handleKey(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (packMenuOpen) return packMenuClick(mouseX, mouseY);
        return seekPress(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return seekDrag(mouseX) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return seekRelease(button) || super.mouseReleased(mouseX, mouseY, button);
    }
    //?}

    /** 화면이 직접 처리하는 키(Esc·Enter). 처리했으면 true. */
    private boolean handleKey(int keyCode) {
        if (packMenuOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            packMenuOpen = false;
            return true;
        }
        if (renamingZone && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            renamingZone = false;
            zoneRenameDraft = null;
            rebuild();
            return true;
        }
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && zoneRenameField != null && zoneRenameField.isFocused()) {
            renameZone();
            return true;
        }
        if (enter && packNameField != null && packNameField.isFocused()) {
            renamePack();
            return true;
        }
        if (enter && sourceField != null && sourceField.isFocused()) {
            addTrack();
            return true;
        }
        if (enter && zoneNameField != null && zoneNameField.isFocused()) {
            createZone();
            return true;
        }
        return false;
    }

    private void createZone() {
        String name = zoneNameField.getText().trim();
        if (name.isEmpty()) {
            setStatus(Lang.t("zone.err.name_empty"), true);
            return;
        }
        if (mod.pos1 == null || mod.pos2 == null) {
            setStatus(Lang.t("gui.need_pos"), true);
            return;
        }
        ZonePack p = pack();
        if (p == null) {
            try {
                p = mod.createPackHere();
            } catch (IOException | PackCodec.InvalidPackException e) {
                setStatus(Lang.t("gui.pack_create_failed", e.getMessage()), true);
                return;
            }
        }
        if (p.findZone(name) != null) {
            setStatus(Lang.t("zone.err.exists_short"), true);
            return;
        }
        if (p.zones.size() >= PackCodec.MAX_ZONES) {
            setStatus(Lang.t("cmd.zone_limit"), true);
            return;
        }
        Zone z = new Zone(name, mod.pos1.getX(), mod.pos1.getY(), mod.pos1.getZ(),
                mod.pos2.getX(), mod.pos2.getY(), mod.pos2.getZ());
        z.bindTo(mod.tracker().context()); // 이 구역은 지금 월드(채널·차원)에서만
        p.zones.add(z);
        if (save()) {
            selectedZone = p.zones.size() - 1;
            selectedTrack = -1;
            zoneNameDraft = "";
            if (zoneNameField != null) zoneNameField.setText("");
            setStatus(Lang.t("gui.zone_created", z.name, z.describeBounds(), z.describeWorld()), false);
            rebuild();
        }
    }

    /** 찍어 둔 pos1·pos2 로 선택한 구역의 범위를 바꾼다. 곡·설정은 그대로, 월드는 지금 월드로. */
    private void resizeZone() {
        ZonePack p = pack();
        Zone z = zone();
        if (p == null || z == null || isDefaultSelected()) return;
        if (mod.pos1 == null || mod.pos2 == null) {
            setStatus(Lang.t("gui.need_pos_new"), true);
            return;
        }
        String before = z.describeBounds();
        z.min = new int[]{mod.pos1.getX(), mod.pos1.getY(), mod.pos1.getZ()};
        z.max = new int[]{mod.pos2.getX(), mod.pos2.getY(), mod.pos2.getZ()};
        z.normalize();
        WorldContext wc = mod.tracker().context();
        boolean moved = wc != null && !z.boundExactlyTo(wc);
        if (wc != null) z.bindTo(wc); // 새 모서리는 지금 월드에서 찍은 것
        if (save()) {
            setStatus(Lang.t("gui.zone_resized", before, z.describeBounds()) + (moved ? " (" + Lang.t("cmd.zone.moved_here") + ")" : ""), false);
        }
        rebuild();
    }

    private void renameZone() {
        ZonePack p = pack();
        Zone z = zone();
        if (p == null || z == null || isDefaultSelected() || zoneRenameField == null) return;
        String name = zoneRenameField.getText().trim();
        String problem = zoneNameProblem(p, z, name);
        if (problem != null) {
            setStatus(problem, true);
            return;
        }
        String old = z.name;
        z.name = name;
        renamingZone = false;
        zoneRenameDraft = null;
        if (!old.equals(name) && save()) setStatus(Lang.t("cmd.zone.renamed", old, name), false);
        rebuild();
    }

    /** 구역 이름으로 쓸 수 없으면 이유, 괜찮으면 null. */
    public static String zoneNameProblem(ZonePack p, Zone z, String name) {
        if (name.isEmpty()) return Lang.t("zone.err.name_empty");
        if (name.length() > PackCodec.MAX_NAME_LENGTH) return Lang.t("cmd.zone_name_long");
        if (name.equals(ZonePack.DEFAULT_ZONE_NAME)) return Lang.t("zone.err.reserved");
        Zone other = p.findZone(name);
        if (other != null && other != z) return Lang.t("zone.err.exists_short");
        return null;
    }

    private void removeZone() {
        ZonePack p = pack();
        Zone z = zone();
        if (p == null || z == null) return;
        if (isDefaultSelected()) {
            z.tracks.clear();
            if (save()) setStatus(Lang.t("cmd.default.cleared"), false);
        } else {
            p.zones.remove(z);
            selectedZone = -1;
            if (save()) setStatus(Lang.t("cmd.zone.removed", z.name), false);
        }
        selectedTrack = -1;
        rebuild();
    }

    private void addTrack() {
        ZonePack p = pack();
        Zone z = zone();
        if (p == null || z == null) {
            setStatus(Lang.t("gui.need_zone"), true);
            return;
        }
        String raw = sourceField.getText();
        if (raw.isBlank()) return;
        String source = PackCodec.normalizeSourceInput(raw);
        String problem = PackCodec.validateSource(source);
        if (problem != null) {
            setStatus(problem, true);
            return;
        }
        if (z.tracks.size() >= PackCodec.MAX_TRACKS_PER_ZONE) {
            setStatus(Lang.t("gui.track_limit", PackCodec.MAX_TRACKS_PER_ZONE), true);
            return;
        }
        if (PackCodec.isYoutubePlaylist(source)) {
            setStatus(Lang.t("cmd.playlist_checking"), false);
            Zone target = z;
            mod.music().expandPlaylist(source, uris -> {
                int room = PackCodec.MAX_TRACKS_PER_ZONE - target.tracks.size();
                int added = 0;
                for (String uri : uris) {
                    if (added >= room) break;
                    if (target.tracks.contains(uri)) continue;
                    target.tracks.add(uri);
                    added++;
                }
                if (save()) {
                    sourceDraft = "";
                    if (sourceField != null) sourceField.setText("");
                    setStatus(Lang.t("gui.playlist_added", added) + (uris.size() > added ? " (" + Lang.t("cmd.playlist_skipped", uris.size() - added) + ")" : ""), false);
                    if (client.currentScreen == this) rebuild();
                }
            }, err -> setStatus(Lang.t("cmd.playlist_failed", err), true));
            return;
        }
        z.tracks.add(source);
        if (save()) {
            selectedTrack = z.tracks.size() - 1;
            sourceDraft = "";
            sourceField.setText("");
            String plain = TrackSpec.stripFragment(source);
            if (plain.startsWith(PackCodec.LOCAL_PREFIX)
                    && !Files.exists(ConfigIO.musicDir().resolve(plain.substring(PackCodec.LOCAL_PREFIX.length())))) {
                setStatus(Lang.t("gui.added_missing", ConfigIO.musicDir()), true);
            } else {
                setStatus(Lang.t("gui.track_added", mod.music().titles().displayTitle(source)), false);
            }
            rebuild();
        }
    }

    // ---- 파일 끌어다 놓기: music 폴더로 복사하고 선택한 구역에 추가 ----

    private static final Set<String> AUDIO_EXTENSIONS = Set.of(
            "mp3", "ogg", "oga", "opus", "wav", "flac", "m4a", "mp4", "aac", "webm", "mka");
    /** 폴더를 놓았을 때 안으로 들어갈 최대 깊이. */
    private static final int DROP_FOLDER_DEPTH = 4;
    private boolean dropInProgress;
    // 복사 진행 상황 (작업 스레드가 쓰고 렌더에서 읽음)
    private volatile int dropIndex, dropCount;
    private volatile String dropCurrentName = "";
    private volatile long dropBytesDone, dropBytesTotal;

    private record DropResult(List<String> sources, int skipped, List<String> errors) {}

    private record DropScan(List<Path> files, int skipped, List<String> errors) {}

    /** 1단계: 놓은 파일·폴더에서 음악 파일을 골라 확인 화면을 띄운다. */
    @Override
    //? if >=1.21.4 {
    public void onFilesDropped(List<Path> paths) {
    //?} else {
    /*public void filesDragged(List<Path> paths) {
    *///?}
        ZonePack p = pack();
        Zone z = zone();
        if (p == null || z == null) {
            setStatus(Lang.t("gui.drop.no_pack"), true);
            return;
        }
        if (dropInProgress) {
            setStatus(Lang.t("gui.drop.busy"), true);
            return;
        }
        DropScan scan = scanDropped(List.copyOf(paths));
        if (scan.files().isEmpty()) {
            String why = !scan.errors().isEmpty() ? scan.errors().get(0)
                    : scan.skipped() > 0 ? Lang.t("gui.drop.not_music", scan.skipped()) : Lang.t("gui.drop.no_files");
            setStatus(Lang.t("gui.drop.nothing", why), true);
            return;
        }
        List<DropConfirmScreen.Entry> entries = new ArrayList<>();
        for (Path f : scan.files()) {
            long size;
            try {
                size = Files.size(f);
            } catch (IOException e) {
                size = 0;
            }
            entries.add(new DropConfirmScreen.Entry(f.getFileName().toString(), size));
        }
        String zoneLabel = isDefaultSelected() ? Lang.t("zone.default_music") : z.name;
        client.setScreen(new DropConfirmScreen(this, zoneLabel, entries, scan.skipped(),
                () -> startDropCopy(p, z, zoneLabel, scan, entries)));
    }

    /** 2단계: 확인 후 별도 스레드에서 복사 (큰 파일로 게임이 멈추지 않도록). */
    private void startDropCopy(ZonePack p, Zone z, String zoneLabel, DropScan scan, List<DropConfirmScreen.Entry> entries) {
        if (dropInProgress) return;
        dropInProgress = true;
        long total = 0;
        for (DropConfirmScreen.Entry e : entries) total += e.size();
        dropBytesTotal = total;
        dropBytesDone = 0;
        dropIndex = 0;
        dropCount = scan.files().size();
        dropCurrentName = "";
        Thread worker = new Thread(() -> {
            DropResult result;
            try {
                result = copyDroppedFiles(scan);
            } catch (RuntimeException e) {
                result = new DropResult(List.of(), scan.skipped(), List.of(String.valueOf(e.getMessage())));
            }
            DropResult r = result;
            client.execute(() -> finishDrop(p, z, zoneLabel, r));
        }, "ZoneMusic-drop");
        worker.setDaemon(true);
        worker.start();
    }

    /** 음악 파일만 고른다. 폴더는 안으로 들어간다. */
    private static DropScan scanDropped(List<Path> dropped) {
        List<Path> files = new ArrayList<>();
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (Path path : dropped) {
            if (Files.isDirectory(path)) {
                try (Stream<Path> walk = Files.walk(path, DROP_FOLDER_DEPTH)) {
                    List<Path> inside = walk.filter(Files::isRegularFile).sorted().toList();
                    for (Path f : inside) {
                        if (isAudioFile(f)) files.add(f);
                        else skipped++;
                    }
                } catch (IOException | UncheckedIOException e) {
                    errors.add(path.getFileName() + ": " + e.getMessage());
                }
            } else if (Files.isRegularFile(path) && isAudioFile(path)) {
                files.add(path);
            } else {
                skipped++;
            }
        }
        return new DropScan(files, skipped, errors);
    }

    /** 작업 스레드. music 폴더로 복사하고 local: 음원 목록을 돌려준다. 진행 상황은 drop* 필드에 기록. */
    private DropResult copyDroppedFiles(DropScan scan) {
        int skipped = scan.skipped();
        List<String> errors = new ArrayList<>(scan.errors());
        List<String> sources = new ArrayList<>();
        Path musicDir;
        try {
            Files.createDirectories(ConfigIO.musicDir());
            musicDir = ConfigIO.musicDir().toRealPath();
        } catch (IOException e) {
            return new DropResult(List.of(), skipped, List.of(Lang.t("gui.drop.mkdir_failed", e.getMessage())));
        }
        for (Path file : scan.files()) {
            dropIndex++;
            dropCurrentName = file.getFileName().toString();
            long before = dropBytesDone;
            try {
                Path real = file.toRealPath();
                Path dest;
                if (real.startsWith(musicDir)) {
                    dest = real; // 이미 music 폴더 안: 복사하지 않고 그 경로를 쓴다
                } else {
                    dest = uniqueDestination(musicDir, real);
                    if (!Files.exists(dest)) copyWithProgress(real, dest);
                }
                dropBytesDone = before + Files.size(real);
                String rel = musicDir.relativize(dest).toString().replace('\\', '/');
                String source = PackCodec.LOCAL_PREFIX + rel;
                String problem = PackCodec.validateSource(source);
                if (problem != null) errors.add(problem);
                else sources.add(source);
            } catch (IOException e) {
                errors.add(file.getFileName() + ": " + e.getMessage());
            }
        }
        return new DropResult(sources, skipped, errors);
    }

    /** 임시 파일에 복사한 뒤 이름을 바꾼다 (중간에 실패해도 반쯤 복사된 음악 파일이 남지 않게). */
    private void copyWithProgress(Path from, Path to) throws IOException {
        Path tmp = to.resolveSibling(to.getFileName() + ".part");
        byte[] buf = new byte[256 * 1024];
        try (InputStream in = Files.newInputStream(from); OutputStream out = Files.newOutputStream(tmp)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                dropBytesDone += n;
            }
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        Files.move(tmp, to, StandardCopyOption.ATOMIC_MOVE);
    }

    /** 복사 중 본문 가운데에 진행 카드를 그린다. */
    private void renderDropProgress(DrawContext ctx) {
        if (!dropInProgress) return;
        int w = Math.min(240, fx1 - fx0 - 24);
        int h = 46;
        int x = (fx0 + fx1 - w) / 2;
        int y = (bodyTop + bodyBottom - h) / 2;
        ctx.fill(fx0, bodyTop, fx1, bodyBottom, Theme.withAlpha(0, 0x80));
        Theme.panel(ctx, x, y, w, h);
        Theme.text(ctx, textRenderer, Lang.t("gui.drop.copying"), x + 8, y + 7, Theme.ACCENT);
        Theme.textRight(ctx, textRenderer, Math.max(1, dropIndex) + " / " + dropCount, x + w - 8, y + 7, Theme.TEXT_MUTED);
        Theme.textFit(ctx, textRenderer, dropCurrentName, x + 8, y + 19, w - 16, Theme.TEXT_DIM);
        long total = dropBytesTotal;
        float frac = total > 0 ? Math.min(1f, dropBytesDone / (float) total) : 0f;
        Theme.progress(ctx, x + 8, y + 34, w - 16, 4, frac);
    }

    private static boolean isAudioFile(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 && AUDIO_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /**
     * music 폴더 바로 아래의 저장 위치. 같은 이름이 있으면 내용이 같을 때 그 파일을 그대로 쓰고,
     * 다르면 "이름 (2).mp3" 처럼 번호를 붙인다.
     */
    private static Path uniqueDestination(Path musicDir, Path source) throws IOException {
        String name = source.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 1; n < 1000; n++) {
            Path candidate = musicDir.resolve(n == 1 ? name : base + " (" + n + ")" + ext);
            if (!Files.exists(candidate)) return candidate;
            if (Files.size(candidate) == Files.size(source) && Files.mismatch(candidate, source) == -1) return candidate;
        }
        throw new IOException(Lang.t("gui.drop.too_many_names", name));
    }

    /** 클라이언트 스레드. 복사 결과를 구역에 넣고 저장. */
    private void finishDrop(ZonePack p, Zone z, String zoneLabel, DropResult result) {
        dropInProgress = false;
        boolean zoneAlive = pack() == p && (p.isDefaultZone(z) || p.zones.contains(z));
        if (!zoneAlive) {
            setStatus(Lang.t("gui.drop.zone_changed"), true);
            return;
        }
        int added = 0, duplicate = 0, overLimit = 0;
        for (String source : result.sources()) {
            if (z.tracks.contains(source)) {
                duplicate++;
            } else if (z.tracks.size() >= PackCodec.MAX_TRACKS_PER_ZONE) {
                overLimit++;
            } else {
                z.tracks.add(source);
                added++;
            }
        }
        if (added > 0 && !save()) return;

        List<String> notes = new ArrayList<>();
        if (duplicate > 0) notes.add(Lang.t("gui.drop.note.duplicate", duplicate));
        if (overLimit > 0) notes.add(Lang.t("gui.drop.note.over_limit", overLimit));
        if (result.skipped() > 0) notes.add(Lang.t("gui.drop.note.not_music", result.skipped()));
        if (!result.errors().isEmpty()) notes.add(Lang.t("gui.drop.note.errors", result.errors().size(), result.errors().get(0)));
        String tail = notes.isEmpty() ? "" : " (" + String.join(", ", notes) + ")";
        if (added == 0) {
            setStatus(Lang.t("gui.drop.none_added") + tail, true);
        } else {
            selectedTrack = z.tracks.size() - 1;
            setStatus(Lang.t("gui.drop.added", zoneLabel, added) + tail, !result.errors().isEmpty());
        }
        if (client.currentScreen == this) rebuild();
    }

    private void removeTrack() {
        Zone z = zone();
        if (z == null || selectedTrack < 0 || selectedTrack >= z.tracks.size()) return;
        String removed = z.tracks.remove(selectedTrack);
        selectedTrack = Math.min(selectedTrack, z.tracks.size() - 1);
        if (save()) setStatus(Lang.t("gui.track_removed", mod.music().titles().displayTitle(removed)), false);
        rebuild();
    }

    private void moveTrack(int delta) {
        Zone z = zone();
        if (z == null || selectedTrack < 0) return;
        int to = selectedTrack + delta;
        if (to < 0 || to >= z.tracks.size()) return;
        String t = z.tracks.remove(selectedTrack);
        z.tracks.add(to, t);
        selectedTrack = to;
        save();
        rebuild();
    }

    private void changePriority(int delta) {
        Zone z = zone();
        if (z == null || isDefaultSelected()) return;
        z.priority += delta;
        save();
        rebuild();
    }

    private void exportClipboard() {
        ZonePack p = pack();
        if (p == null) {
            setStatus(Lang.t("gui.export.none"), true);
            return;
        }
        client.keyboard.setClipboard(PackCodec.toClipboardString(p));
        setStatus(Lang.t("gui.export.copied", p.name), false);
    }

    private void importClipboard() {
        String text = client.keyboard.getClipboard();
        if (text == null || text.isBlank()) {
            setStatus(Lang.t("cmd.clipboard_empty"), true);
            return;
        }
        text = text.trim();
        ZonePack imported;
        try {
            if (text.startsWith(PackCodec.CLIPBOARD_PREFIX)) imported = PackCodec.fromClipboardString(text);
            else if (text.startsWith("{")) imported = PackCodec.fromJson(text);
            else {
                setStatus(Lang.t("gui.import.not_pack"), true);
                return;
            }
        } catch (PackCodec.InvalidPackException e) {
            setStatus(Lang.t("gui.import.invalid", e.problems.get(0)), true);
            return;
        }
        client.setScreen(new ImportConfirmScreen(this, new ImportPreview(imported), saved -> {
            selectedZone = -1;
            selectedTrack = -1;
            setStatus(Lang.t("gui.import.saved", saved.name), false);
        }));
    }

    // ---- 렌더 ----

    @Override
    public void tick() {
        if (statusTicks > 0 && --statusTicks == 0) status = "";
        if (mod.music().isPaused() != builtPaused && !dropInProgress && !renamingZone) {
            rebuild();
            return;
        }
        // 화면이 열린 채 월드가 바뀌어 편집 대상 팩이 자동 전환되면 그 팩 기준으로 다시 그린다
        if (pack() != builtForPack && !dropInProgress) {
            packMenuOpen = false;
            selectedZone = -1;
            selectedTrack = -1;
            packNameDraft = null;
            rebuild();
            return;
        }
        if (armedDelete != null && --armedTicks <= 0) {
            armedDelete = null;
            rebuild();
        }
    }

    /** 바탕 패널은 위젯보다 먼저 그려야 하므로 배경 단계에서. */
    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);
        ctx.fill(0, 0, width, height, Theme.withAlpha(0, 0x50));

        // 머리줄
        Theme.rect(ctx, fx0, fy0, fx1 - fx0, HEADER_H, Theme.HEADER);
        Theme.outline(ctx, fx0, fy0, fx1 - fx0, HEADER_H, Theme.PANEL_BORDER);

        // 아래 재생 막대
        int footY = fy1 - FOOTER_H;
        Theme.rect(ctx, fx0, footY, fx1 - fx0, FOOTER_H, Theme.HEADER);
        Theme.outline(ctx, fx0, footY, fx1 - fx0, FOOTER_H, Theme.PANEL_BORDER);

        if (tab == Tab.ZONES) {
            Theme.panel(ctx, leftX, bodyTop, leftW, bodyBottom - bodyTop);
            Theme.panel(ctx, rightX, bodyTop, rightW, bodyBottom - bodyTop);
            ctx.fill(leftX + 6, createTop, leftX + leftW - 6, createTop + 1, Theme.DIVIDER);
            ctx.fill(rightX + 6, bodyTop + 33, rightX + rightW - 6, bodyTop + 34, Theme.DIVIDER);
        } else if (tab == Tab.PACKS) {
            Theme.panel(ctx, leftX, bodyTop, leftW, bodyBottom - bodyTop);
            Theme.panel(ctx, rightX, bodyTop, rightW, bodyBottom - bodyTop);
            ctx.fill(leftX + 6, createTop, leftX + leftW - 6, createTop + 1, Theme.DIVIDER);
            for (int dy : packDividers) ctx.fill(rightX + 6, dy, rightX + rightW - 6, dy + 1, Theme.DIVIDER);
        } else {
            for (int i = 0; i + 3 < settingsCards.length; i += 4) {
                Theme.panel(ctx, settingsCards[i], settingsCards[i + 1], settingsCards[i + 2], settingsCards[i + 3]);
            }
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);

        // 머리줄 제목
        int titleY = fy0 + (HEADER_H - 8) / 2;
        Theme.text(ctx, textRenderer, "♪", fx0 + 8, titleY, Theme.ACCENT);
        ctx.drawText(textRenderer, Text.literal("ZoneMusic").formatted(Formatting.BOLD), fx0 + 18, titleY, Theme.TEXT, false);

        if (tab == Tab.ZONES) renderZonesOverlay(ctx);
        else if (tab == Tab.PACKS) renderPacksOverlay(ctx);
        else renderSettingsOverlay(ctx);

        renderFooter(ctx, mouseX, mouseY);
        renderDropProgress(ctx);
        renderPackMenu(ctx, mouseX, mouseY);
    }

    // ---- 진행 막대 클릭·드래그로 위치 이동 ----
    private int seekBarX, seekBarY, seekBarW;
    /** 지금 곡이 위치 이동 가능하고 막대가 그려졌을 때만 true. */
    private boolean seekBarActive;
    private long seekBarDurationMs;
    private boolean seekDragging;
    private float seekDragFrac;

    private boolean overSeekBar(double mx, double my) {
        return seekBarActive && mx >= seekBarX - 2 && mx <= seekBarX + seekBarW + 2
                && my >= seekBarY - 4 && my <= seekBarY + 7;
    }

    private float seekFracAt(double mx) {
        return (float) Math.max(0, Math.min(1, (mx - seekBarX) / (double) seekBarW));
    }

    private boolean seekPress(double mouseX, double mouseY, int button) {
        if (button != 0 || !overSeekBar(mouseX, mouseY)) return false;
        seekDragging = true;
        seekDragFrac = seekFracAt(mouseX);
        return true;
    }

    private boolean seekDrag(double mouseX) {
        if (!seekDragging) return false;
        seekDragFrac = seekFracAt(mouseX);
        return true;
    }

    private boolean seekRelease(int button) {
        if (!seekDragging || button != 0) return false;
        seekDragging = false;
        if (seekBarActive) {
            String error = mod.music().seek(Math.round(seekDragFrac * (double) seekBarDurationMs));
            if (error != null) setStatus(error, true);
        }
        return true;
    }

    private void renderZonesOverlay(DrawContext ctx) {
        ZonePack p = pack();
        // 왼쪽 제목
        Theme.text(ctx, textRenderer, Lang.t("gui.tab.zones"), leftX + 8, bodyTop + 7, Theme.TEXT_DIM);
        if (zoneWarnText != null) {
            int tx = leftX + 8 + textRenderer.getWidth(Lang.t("gui.tab.zones")) + 6;
            Theme.textFit(ctx, textRenderer, zoneWarnText, tx, bodyTop + 7, leftX + leftW - 48 - tx, Theme.WARN);
        } else if (p != null) {
            Theme.textRight(ctx, textRenderer, String.valueOf(p.zones.size()), leftX + leftW - 8, bodyTop + 7, Theme.TEXT_MUTED);
        }

        // 왼쪽 아래 새 구역 안내
        Theme.text(ctx, textRenderer, Lang.t("gui.new_zone"), leftX + 8, createTop + 6, Theme.TEXT_DIM);
        String sel;
        int selColor;
        if (mod.pos1 == null && mod.pos2 == null) {
            sel = Lang.t("gui.no_corners");
            selColor = Theme.TEXT_MUTED;
        } else {
            sel = (mod.pos1 == null ? "?" : mod.pos1.toShortString()) + " ~ " + (mod.pos2 == null ? "?" : mod.pos2.toShortString());
            selColor = mod.pos1 != null && mod.pos2 != null ? Theme.ACCENT : Theme.WARN;
        }
        int labelW = textRenderer.getWidth(Lang.t("gui.new_zone")) + 8;
        Theme.textFit(ctx, textRenderer, sel, leftX + 8 + labelW, createTop + 6, leftW - 16 - labelW, selColor);

        // 오른쪽 구역 머리줄
        Zone z = zone();
        int hx = rightX + 8;
        int maxNameW = nameRight - hx;
        int subW = rightW - 16;
        if (p == null) {
            Theme.text(ctx, textRenderer, Lang.t("gui.no_pack"), hx, bodyTop + 8, Theme.TEXT_DIM);
        } else if (z != null) {
            String name = isDefaultSelected() ? Lang.t("zone.default_music") : z.name;
            if (zoneRenameField == null) {
                ctx.drawText(textRenderer, Text.literal(Theme.ellipsize(textRenderer, name, maxNameW)).formatted(Formatting.BOLD),
                        hx, bodyTop + 7, Theme.TEXT, false);
            }
            String sub;
            WorldContext wc = mod.tracker().context();
            if (isDefaultSelected()) {
                sub = Lang.t("gui.default.sub");
            } else if (wc != null && !z.appliesIn(wc)) {
                sub = Lang.t("gui.zone.elsewhere", z.describeWorld());
            } else {
                ZoneTracker.Match here = mod.tracker().current();
                boolean inside = here != null && here.zone() == z;
                sub = z.describeBounds() + (inside ? "  · " + Lang.t("gui.zone.here") : "");
            }
            Theme.textFit(ctx, textRenderer, sub, hx, bodyTop + 22, subW, Theme.TEXT_MUTED);
            if (prioTextX > 0) {
                Theme.textCenter(ctx, textRenderer, String.valueOf(z.priority), prioTextX, prioTextY, Theme.TEXT);
                Theme.textRight(ctx, textRenderer, Lang.t("gui.priority"), prioLabelRight, prioTextY, Theme.TEXT_MUTED);
            }
        }
    }

    private void renderSettingsOverlay(DrawContext ctx) {
        for (int i = 0, t = 0; i + 3 < settingsCards.length && t < settingsCardTitles.length; i += 4, t++) {
            Theme.textFit(ctx, textRenderer, settingsCardTitles[t], settingsCards[i] + 8, settingsCards[i + 1] + 6,
                    settingsCards[i + 2] - 16, Theme.TEXT_DIM);
        }
    }

    private void renderFooter(DrawContext ctx, int mouseX, int mouseY) {
        int footY = fy1 - FOOTER_H;
        int x = fx0 + 8;
        int maxW = footerButtonsX - GAP * 2 - x;
        MusicController.NowPlaying np = mod.music().nowPlayingInfo();

        // 첫 줄: 알림이 있으면 알림, 없으면 지금 곡
        int line1Y = footY + 7;
        if (!status.isEmpty()) {
            Theme.textFit(ctx, textRenderer, status, x, line1Y, maxW, statusError ? Theme.DANGER : Theme.WARN);
        } else if (np == null) {
            Theme.textFit(ctx, textRenderer, Lang.t("player.nothing"), x, line1Y, maxW, Theme.TEXT_MUTED);
        } else {
            String zoneLabel = np.zone() == null ? "" : np.zone().pack().isDefaultZone(np.zone().zone())
                    ? Lang.t("zone.default_music") : np.zone().zone().name;
            int zoneW = zoneLabel.isEmpty() ? 0 : Math.min(maxW / 3, textRenderer.getWidth(zoneLabel));
            String prefix = np.paused() ? "|| " : np.loading() ? "… " : "▶ ";
            Theme.text(ctx, textRenderer, prefix, x, line1Y, np.paused() ? Theme.WARN : Theme.ACCENT);
            int px = x + textRenderer.getWidth(prefix);
            Theme.textFit(ctx, textRenderer, (np.loading() ? Lang.t("player.loading") + ": " : "") + np.title(), px, line1Y,
                    maxW - (px - x) - zoneW - 8, Theme.TEXT);
            if (!zoneLabel.isEmpty()) {
                Theme.text(ctx, textRenderer, Theme.ellipsize(textRenderer, zoneLabel, zoneW), x + maxW - zoneW, line1Y, Theme.TEXT_MUTED);
            }
        }

        // 둘째 줄: 진행 막대 + 시간
        int barY = footY + 22;
        String time;
        float frac;
        if (np == null || np.loading()) {
            time = "";
            frac = 0;
        } else if (np.durationMs() > 0) {
            time = TrackSpec.format(np.positionMs()) + " / " + TrackSpec.format(np.durationMs());
            frac = np.positionMs() / (float) np.durationMs();
        } else {
            time = TrackSpec.format(np.positionMs());
            frac = 0;
        }
        int timeW = textRenderer.getWidth(time);
        int barW = Math.max(20, maxW - timeW - (time.isEmpty() ? 0 : 8));

        seekBarX = x;
        seekBarY = barY + 2;
        seekBarW = barW;
        seekBarActive = np != null && !np.loading() && np.seekable();
        seekBarDurationMs = seekBarActive ? np.durationMs() : 0;
        if (!seekBarActive) seekDragging = false;

        boolean hover = seekBarActive && (seekDragging || overSeekBar(mouseX, mouseY));
        if (seekDragging) frac = seekDragFrac;
        // 마우스를 올리면 막대를 굵게 하고 손잡이를 그린다
        int barH = hover ? 5 : 3;
        int barTop = seekBarY - (hover ? 1 : 0);
        Theme.progress(ctx, x, barTop, barW, barH, frac);
        if (hover) {
            int knobX = x + Math.round(barW * Math.min(1f, Math.max(0f, frac)));
            ctx.fill(knobX - 1, barTop - 2, knobX + 2, barTop + barH + 2, Theme.TEXT);
        }
        if (!time.isEmpty()) Theme.text(ctx, textRenderer, time, x + barW + 8, barY, Theme.TEXT_DIM);

        if (hover) {
            float at = seekDragging ? seekDragFrac : seekFracAt(mouseX);
            long ms = Math.max(np.minPositionMs(), Math.round(at * (double) np.durationMs()));
            ctx.drawTooltip(textRenderer, Text.literal(TrackSpec.format(ms)), mouseX, mouseY);
        }
    }

    private static String modeName(String mode) {
        return switch (mode) {
            case Zone.MODE_SHUFFLE -> Lang.t("mode.shuffle");
            case Zone.MODE_ONCE -> Lang.t("mode.once");
            default -> Lang.t("mode.loop");
        };
    }
}
