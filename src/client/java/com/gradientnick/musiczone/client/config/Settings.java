package com.gradientnick.musiczone.client.config;

import com.gradientnick.musiczone.client.Lang;

/** zonemusic/settings.json 에 저장되는 사용자 설정. Gson으로 직렬화된다. */
public final class Settings {
    /** 유튜브 링크 재생 허용 (기본 켬). */
    public boolean youtubeEnabled = true;
    /** 모드 자체 볼륨 배율 0.0~1.0. MC 음악 슬라이더와 곱해진다. */
    public float volume = 1.0f;
    /** 구역 전환 시 페이드 시간(ms). */
    public int fadeMs = 1500;
    /** 구역 입장·퇴장을 채팅으로 표시. 곡 제목 알림은 {@link #songNotice}. */
    public boolean showZoneMessages = true;
    /** 구역 경계 16블록 이내 접근 시 다음 트랙 사전 로딩. */
    public int preloadDistance = 16;
    /** 디버그 로그. */
    public boolean debug = false;
    /**
     * 바닐라 배경음악 처리. {@link #VANILLA_ON} 항상 허용, {@link #VANILLA_ZONE} 구역 안에서는 차단,
     * {@link #VANILLA_OFF} 항상 차단.
     */
    public String vanillaMusic = VANILLA_ZONE;
    /** 명령어에서 편집 대상으로 삼는 팩 이름. 없으면 자동 선택. */
    public String activePack = "";
    /** 막대기 지팡이로 pos1/pos2 찍기 (왼쪽 클릭 pos1, 오른쪽 클릭 pos2). */
    public boolean wandEnabled = false;
    /** 구역 경계선 항상 표시 (지팡이가 켜져 있을 때는 이 값과 무관하게 표시). */
    public boolean showZones = false;
    /** 구역을 나갔다 다시 들어오면 나갈 때 위치부터 이어서 재생. */
    public boolean resumePlayback = true;
    /** 구역을 나간 뒤 이 시간(ms) 동안은 곡을 그대로 두고, 그 안에 돌아오면 아무 일도 없던 것처럼 계속. */
    public int exitDelayMs = 2000;
    /**
     * 게임 창이 비활성(다른 창으로 전환)일 때. {@link #UNFOCUSED_PAUSE} 그 자리에서 멈춤(기본),
     * {@link #UNFOCUSED_MUTE} 소리만 끄고 곡은 계속, {@link #UNFOCUSED_PLAY} 그대로 재생.
     */
    public String unfocused = UNFOCUSED_PAUSE;
    /** 곡이 바뀔 때 제목 알림: {@link #NOTICE_TOAST} 화면 오른쪽 위 카드(기본), {@link #NOTICE_CHAT} 채팅, {@link #NOTICE_OFF} 끔. */
    public String songNotice = NOTICE_TOAST;

    /** 미니 플레이어 위치 (화면 모서리). */
    public String miniPlayerPos = POS_TOP_RIGHT;

    public static final String POS_TOP_RIGHT = "top_right";
    public static final String POS_TOP_LEFT = "top_left";
    public static final String POS_BOTTOM_RIGHT = "bottom_right";
    public static final String POS_BOTTOM_LEFT = "bottom_left";
    public static final java.util.List<String> POSITIONS =
            java.util.List.of(POS_TOP_RIGHT, POS_TOP_LEFT, POS_BOTTOM_RIGHT, POS_BOTTOM_LEFT);

    public static String positionName(String pos) {
        return switch (pos) {
            case POS_TOP_LEFT -> Lang.t("pos.top_left");
            case POS_BOTTOM_RIGHT -> Lang.t("pos.bottom_right");
            case POS_BOTTOM_LEFT -> Lang.t("pos.bottom_left");
            default -> Lang.t("pos.top_right");
        };
    }

    public static final String NOTICE_TOAST = "toast";
    public static final String NOTICE_CHAT = "chat";
    public static final String NOTICE_OFF = "off";

    public static final String VANILLA_ON = "on";
    public static final String VANILLA_ZONE = "zone";
    public static final String VANILLA_OFF = "off";

    public static final String UNFOCUSED_PLAY = "play";
    public static final String UNFOCUSED_MUTE = "mute";
    public static final String UNFOCUSED_PAUSE = "pause";

    public Settings copy() {
        Settings s = new Settings();
        s.youtubeEnabled = youtubeEnabled;
        s.volume = volume;
        s.fadeMs = fadeMs;
        s.showZoneMessages = showZoneMessages;
        s.preloadDistance = preloadDistance;
        s.debug = debug;
        s.vanillaMusic = vanillaMusic;
        s.activePack = activePack;
        s.wandEnabled = wandEnabled;
        s.showZones = showZones;
        s.resumePlayback = resumePlayback;
        s.exitDelayMs = exitDelayMs;
        s.unfocused = unfocused;
        s.songNotice = songNotice;
        s.miniPlayerPos = miniPlayerPos;
        return s;
    }

    /** 범위를 벗어난 값을 정상 범위로 되돌린다. */
    public void sanitize() {
        if (activePack == null) activePack = "";
        if (vanillaMusic == null
                || !(vanillaMusic.equals(VANILLA_ON) || vanillaMusic.equals(VANILLA_ZONE) || vanillaMusic.equals(VANILLA_OFF))) {
            vanillaMusic = VANILLA_ZONE;
        }
        if (unfocused == null || !(unfocused.equals(UNFOCUSED_PLAY) || unfocused.equals(UNFOCUSED_MUTE)
                || unfocused.equals(UNFOCUSED_PAUSE))) {
            unfocused = UNFOCUSED_PAUSE;
        }
        if (songNotice == null || !(songNotice.equals(NOTICE_TOAST) || songNotice.equals(NOTICE_CHAT)
                || songNotice.equals(NOTICE_OFF))) {
            songNotice = NOTICE_TOAST;
        }
        if (miniPlayerPos == null || !POSITIONS.contains(miniPlayerPos)) miniPlayerPos = POS_TOP_RIGHT;
        if (Float.isNaN(volume)) volume = 1.0f;
        volume = Math.max(0f, Math.min(1f, volume));
        fadeMs = Math.max(0, Math.min(10_000, fadeMs));
        exitDelayMs = Math.max(0, Math.min(30_000, exitDelayMs));
        preloadDistance = Math.max(0, Math.min(64, preloadDistance));
    }
}
