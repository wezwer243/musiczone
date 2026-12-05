package com.gradientnick.musiczone.client;

import com.gradientnick.musiczone.client.audio.MusicController;
import com.gradientnick.musiczone.client.command.ZmCommand;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.config.Settings;
import com.gradientnick.musiczone.client.pack.PackManager;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import com.gradientnick.musiczone.client.zone.SelectionWand;
import com.gradientnick.musiczone.client.zone.ZoneRenderer;
import com.gradientnick.musiczone.client.zone.ZoneTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import com.gradientnick.musiczone.client.gui.ZoneMusicScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 모드 진입점. 전역 상태는 여기서만 들고 있고 다른 클래스는 인자로 받는다. */
public final class ZoneMusicClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("ZoneMusic");
    public static final String CHAT_PREFIX = "[ZoneMusic] ";

    private static ZoneMusicClient instance;

    private Settings settings;
    private PackManager packManager;
    private ZoneTracker tracker;
    private MusicController music;

    private final com.gradientnick.musiczone.client.gui.NowPlayingToast nowPlayingToast =
            new com.gradientnick.musiczone.client.gui.NowPlayingToast();

    /**
     * 곡 시작 알림. 설정에 따라 화면 카드 / 채팅 / 없음.
     * @param zoneLabel 구역 이름 또는 "기본 음악"
     * @param extra     "(1:23부터 이어서)" 같은 덧붙임, 없으면 빈 문자열
     */
    public void announceSong(String title, String zoneLabel, String extra) {
        switch (settings.songNotice) {
            case Settings.NOTICE_CHAT -> chat("▶ " + title + (extra.isEmpty() ? "" : " " + extra));
            case Settings.NOTICE_OFF -> { }
            default -> nowPlayingToast.show(title, zoneLabel + (extra.isEmpty() ? "" : " " + extra));
        }
    }

    /** /zm pos1, pos2 로 찍은 좌표. */
    public BlockPos pos1;
    public BlockPos pos2;

    public static ZoneMusicClient get() {
        return instance;
    }

    public Settings settings() {
        return settings;
    }

    public PackManager packs() {
        return packManager;
    }

    public ZoneTracker tracker() {
        return tracker;
    }

    public MusicController music() {
        return music;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        settings = ConfigIO.loadSettings();
        packManager = new PackManager();
        packManager.reload();
        tracker = new ZoneTracker(packManager);
        tracker.addListener(new ChatAnnouncer());
        music = new MusicController(settings);
        music.setCurrentMatchSupplier(tracker::current);
        tracker.addListener(music);
        new SelectionWand(this).register();
        new ZoneRenderer(this).register();

        // 조작 설정의 묶음. 1.21.9 부터 문자열 대신 Category(번역 키 key.category.musiczone.main)
        //? if >=1.21.9 {
        /*KeyBinding.Category category = KeyBinding.Category.create(net.minecraft.util.Identifier.of("musiczone", "main"));
        *///?} else {
        String category = "key.categories.musiczone";
        //?}
        KeyBinding openGui = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.musiczone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        // 미니 플레이어: 눌러서 열고, 열린 상태에서 다시 누르면 닫힘 (닫기는 MiniPlayerScreen.keyPressed)
        KeyBinding miniPlayer = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.musiczone.mini", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_I, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tracker.tick(client);
            followWorld(tracker.context());
            music.tick();
            music.preloadTick(client, packManager, tracker.context());
            while (openGui.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new ZoneMusicScreen(null));
            }
            while (miniPlayer.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new com.gradientnick.musiczone.client.gui.MiniPlayerScreen(miniPlayer));
                }
            }
        });
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((drawContext, tickCounter) ->
                nowPlayingToast.render(drawContext));
        // 초기화 시점엔 번역이 아직 안 읽혀 팩 로드 오류 문구가 키 그대로 남으므로, 언어가 준비된 뒤 한 번 더 읽는다
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> packManager.reload());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> music.shutdown());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                ZmCommand.register(dispatcher, this));

        LOGGER.info("ZoneMusic 초기화 완료 (팩 {}개, 설정 폴더 {})", packManager.all().size(), ConfigIO.rootDir());
    }

    public void saveSettings() {
        ConfigIO.saveSettings(settings);
    }

    /**
     * 편집 대상 팩(GUI·명령어). 설정에 저장된 이름이 있으면 그것.
     * 없으면 월드 안에서는 지금 월드에 적용되는 팩(없으면 null), 월드 밖에서는 첫 팩.
     * 월드가 바뀌면 {@link #followWorld} 가 이 선택을 그 월드의 팩으로 바꿔 둔다.
     */
    public ZonePack activePack() {
        if (!settings.activePack.isBlank()) {
            ZonePack p = packManager.get(settings.activePack);
            if (p != null) return p;
        }
        WorldContext ctx = tracker != null ? tracker.context() : null;
        if (ctx != null) return packFor(ctx);
        return packManager.all().isEmpty() ? null : packManager.all().get(0);
    }

    public void setActivePack(ZonePack pack) {
        settings.activePack = pack == null ? "" : pack.name;
        saveSettings();
    }

    /** 이 서버(월드)에 적용되는 팩. 켜진 팩 우선, 없으면 꺼진 팩, 그것도 없으면 null. */
    public ZonePack packFor(WorldContext ctx) {
        if (ctx == null) return null;
        ZonePack disabled = null;
        for (ZonePack p : packManager.all()) {
            if (!p.matches(ctx)) continue;
            if (p.enabled) return p;
            if (disabled == null) disabled = p;
        }
        return disabled;
    }

    /** 지금 월드용 새 팩을 만들어 편집 대상으로 고른다. 이름은 서버 주소(싱글은 세이브 이름), 겹치면 뒤에 번호. */
    public ZonePack createPackHere() throws java.io.IOException, com.gradientnick.musiczone.client.pack.PackCodec.InvalidPackException {
        WorldContext wc = tracker.context();
        String base = wc == null ? "default" : (wc.isSingleplayer()
                ? wc.server().substring(WorldContext.LOCAL_PREFIX.length()) : wc.server());
        ZonePack pack = packManager.create(packManager.uniqueName(base), wc);
        setActivePack(pack);
        tracker.invalidate();
        return pack;
    }

    private WorldContext followedContext;

    /**
     * 월드(서버·차원·시드)가 바뀌면 편집 대상 팩을 그 월드에 적용되는 팩으로 바꾼다.
     * 지금 고른 팩이 이미 맞으면 그대로 두고, 맞는 팩이 없으면 비운다(GUI 에 "이 서버용 팩 없음").
     * 같은 월드 안에서 사용자가 다른 팩을 고르면 다음 월드 전환까지는 건드리지 않는다.
     */
    private void followWorld(WorldContext ctx) {
        if (ctx == null) {
            followedContext = null;
            return;
        }
        if (ctx.equals(followedContext)) return;
        followedContext = ctx;
        ZonePack chosen = settings.activePack.isBlank() ? null : packManager.get(settings.activePack);
        if (chosen != null && chosen.matches(ctx)) return;
        ZonePack next = packFor(ctx);
        if (next == null && !ctx.isSingleplayer()) {
            // 멀티 서버에 처음 들어오면 구역을 만들지 않아도 그 서버용 빈 팩을 만들어 둔다 (싱글 월드는 쌓이지 않게 제외)
            try {
                ZonePack created = createPackHere();
                LOGGER.info("서버 {} 용 팩 '{}' 자동 생성", ctx.server(), created.name);
                return; // createPackHere 가 편집 대상으로 골라 둠
            } catch (java.io.IOException | com.gradientnick.musiczone.client.pack.PackCodec.InvalidPackException e) {
                LOGGER.warn("서버용 팩 자동 생성 실패 {}", ctx.server(), e);
            }
        }
        if (next != chosen || (next == null && !settings.activePack.isBlank())) setActivePack(next);
    }

    /**
     * 바닐라 배경음악을 지금 막아야 하는지. MusicTrackerMixin이 매 틱 호출한다.
     * off = 항상, zone = 구역 안에 있을 때(2단계부터는 구역 음악 재생 중 포함), on = 절대 안 막음.
     */
    public boolean shouldBlockVanillaMusic() {
        if (settings == null) return false;
        return switch (settings.vanillaMusic) {
            case Settings.VANILLA_OFF -> true;
            case Settings.VANILLA_ZONE -> (tracker != null && tracker.current() != null)
                    || (music != null && music.isPlaying());
            default -> false;
        };
    }

    public static void chat(String message) {
        chat(Text.literal(CHAT_PREFIX).formatted(Formatting.AQUA).append(Text.literal(message).formatted(Formatting.WHITE)));
    }

    public static void chat(Text text) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(text, false);
        }
    }

    /** 1단계: 입장·퇴장을 채팅으로 알린다. 2단계에서 MusicController가 같은 이벤트를 받아 재생한다. */
    private final class ChatAnnouncer implements ZoneTracker.Listener {
        @Override
        public void onZoneChanged(ZoneTracker.Match from, ZoneTracker.Match to, WorldContext ctx) {
            if (!settings.showZoneMessages) return;
            boolean fromDefault = from != null && from.pack().isDefaultZone(from.zone());
            boolean toDefault = to != null && to.pack().isDefaultZone(to.zone());
            if (toDefault && (from == null || fromDefault)) {
                return; // 기본 음악 시작은 곡 제목(▶)만 표시
            }
            if (to != null && !toDefault && (from == null || fromDefault)) {
                chat(Lang.t("chat.zone_enter", to.label(), to.zone().tracks.size()));
            } else if (to != null && !toDefault) {
                chat(Lang.t("chat.zone_switch", from.label(), to.label()));
            } else if (from != null && !fromDefault) {
                chat(Lang.t("chat.zone_exit", from.label()));
            }
        }

        @Override
        public void onContextChanged(WorldContext ctx) {
            if (settings.debug && ctx != null) {
                chat(Lang.t("chat.world_changed", ctx));
            }
        }
    }
}
