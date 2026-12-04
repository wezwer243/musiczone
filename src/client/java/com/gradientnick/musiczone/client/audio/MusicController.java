package com.gradientnick.musiczone.client.audio;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.config.Settings;
import com.gradientnick.musiczone.client.pack.PackCodec;
import com.gradientnick.musiczone.client.pack.TrackSpec;
import com.gradientnick.musiczone.client.pack.Zone;
import com.gradientnick.musiczone.client.world.WorldContext;
import com.gradientnick.musiczone.client.zone.ZoneTracker;
import com.sedmelluq.discord.lavaplayer.container.MediaContainerDescriptor;
import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.event.AudioEventAdapter;
import com.sedmelluq.discord.lavaplayer.source.http.HttpAudioTrack;
import com.sedmelluq.discord.lavaplayer.source.local.LocalAudioTrack;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.playback.AudioFrame;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackEndReason;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.sound.SoundCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gradientnick.musiczone.client.pack.PackManager;
import com.gradientnick.musiczone.client.pack.ZonePack;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 구역 이벤트 → 실제 재생. 모든 public 메서드와 tick은 클라이언트(렌더) 스레드에서만 호출한다.
 * lavaplayer 콜백은 client.execute 로 되돌려 보낸다.
 *
 * 흐름: 구역 입장 → 트랙 로드(비동기) → AudioPlayer + 피더 스레드가 PcmRingBuffer에 PCM을 채움
 *      → ZoneSoundInstance 가 MC 사운드 엔진으로 읽어 감 → 곡 끝나면 다음 트랙.
 */
public final class MusicController implements ZoneTracker.Listener {
    private static final Logger LOGGER = LoggerFactory.getLogger("ZoneMusic");
    private static final int RING_SECONDS = 5;
    private static final int WATCHDOG_GRACE_TICKS = 40;
    private static final int MAX_SOUND_RESTARTS = 3;
    private static final int MAX_RETRY_DELAY_TICKS = 20 * 60;

    /** 재생 중이거나 페이드아웃 중인 곡 하나. */
    private final class Session {
        ZoneTracker.Match zone;
        List<String> playlist;
        int index;
        String source;
        TrackSpec spec;
        /** 실제 재생을 시작한 트랙 위치(ms). 구간 시작 또는 이어 재생 위치. */
        volatile long startPositionMs;
        /**
         * 피더 스레드가 처리할 탐색 요청. seekGen 을 올리면 피더가 다음 프레임에서 setPosition 하고,
         * 목표 근처 프레임이 나오면 링을 비우고 seekAppliedGen 을 맞춘다.
         * OGG 의 시작 위치도 이 방식(재생 전 setPosition 은 lavaplayer 에서 NPE).
         */
        volatile long seekTargetMs = -1;
        volatile int seekGen;
        volatile int seekAppliedGen;
        /** 탐색 직후 짧게 페이드인. */
        boolean quickFade;
        int seekWaitTicks;

        boolean seekPending() {
            return seekGen != seekAppliedGen;
        }
        /** 링에 데이터가 어느 정도 쌓일 때까지 사운드 인스턴스 생성을 미루는 중. */
        boolean waitingForData;
        int ticksWaiting;
        AudioTrack track;
        AudioPlayer player;
        PcmRingBuffer ring;
        ZoneSoundInstance sound;
        Thread feeder;
        volatile boolean playbackFailed;
        volatile String failureDetail;
        float fade;
        float fadeTarget;
        boolean stopping;
        boolean loading = true;
        boolean cancelled;
        int ticksSinceSoundStart;
        int soundRestarts;

        /** 태그 제목이 있으면 그것, 없으면(lavaplayer 기본값 "Unknown title") 파일명·링크. */
        String title() {
            if (track != null && track.getInfo() != null) {
                String t = track.getInfo().title;
                if (t != null && !t.isBlank() && !t.equalsIgnoreCase("Unknown title")) {
                    String artist = track.getInfo().author;
                    boolean hasArtist = artist != null && !artist.isBlank() && !artist.equalsIgnoreCase("Unknown artist");
                    return hasArtist ? artist + " - " + t : t;
                }
            }
            String base = spec != null ? spec.source() : source;
            String segment = spec != null && spec.hasSegment() ? " [" + spec.describe() + "]" : "";
            if (base.startsWith(PackCodec.LOCAL_PREFIX)) {
                String path = base.substring(PackCodec.LOCAL_PREFIX.length());
                int slash = path.lastIndexOf('/');
                return (slash >= 0 ? path.substring(slash + 1) : path) + segment;
            }
            return base + segment;
        }

        /**
         * 최종 볼륨 = 페이드 게인 × 전체 볼륨 × 구역 볼륨. 구역 볼륨은 매 틱 다시 읽으므로 명령어로 바꾸면 즉시 반영.
         * 페이드는 등파워(sin) 곡선: 두 곡이 겹치는 크로스페이드 중간에 소리가 꺼지는 느낌이 없도록.
         */
        void applyVolume() {
            if (sound == null) return;
            float zoneVolume = zone != null && zone.zone() != null ? zone.zone().volume : 1f;
            float gain = (float) Math.sin(fade * Math.PI / 2);
            sound.setVolume(gain * focusGain * settings.volume * zoneVolume);
        }

        /** 지금까지 사운드 엔진에 넘어간 위치(ms). 스피커 출력보다 최대 약 1초 앞선다. */
        long playedMs() {
            if (ring == null) return startPositionMs;
            return startPositionMs + ring.totalReadBytes() * 1000L / PcmSource.BYTES_PER_SECOND;
        }

        String resumeKey() {
            return MusicController.resumeKey(zone, source);
        }

        void release() {
            cancelled = true;
            if (sound != null) {
                sound.markDone();
                soundManager().stop(sound);
                sound = null;
            }
            if (ring != null) ring.close();
            if (feeder != null) feeder.interrupt();
            if (player != null) {
                player.destroy();
                player = null;
            }
        }
    }

    private final Settings settings;
    private final Random random = new Random();
    private LavaBridge bridge;
    private Session current;
    private final List<Session> fadingOut = new ArrayList<>();

    // ---- 사전 로딩 (구역 경계 접근 시 첫 트랙을 미리 해석해 둠) ----
    private static final int PRELOAD_CHECK_TICKS = 20;
    private static final int PRELOAD_MAX_ENTRIES = 8;
    private static final long PRELOAD_TTL_MS = 10 * 60 * 1000L;

    private record Preloaded(AudioTrack track, long loadedAt) {}

    private final Map<String, Preloaded> preloadCache = new LinkedHashMap<>();
    private final Set<String> preloading = new HashSet<>();
    private final Set<String> preloadFailed = new HashSet<>();
    private int preloadCounter;

    // ---- 이어 재생: 구역을 나갈 때 위치를 기억해 두었다가 다시 들어오면 그 위치부터 ----
    private static final long RESUME_TTL_MS = 60 * 60 * 1000L;
    private static final long RESUME_MIN_MS = 5_000;
    private static final long RESUME_TAIL_MS = 10_000;
    private static final int RESUME_MAX_ENTRIES = 64;
    /** 사운드 인스턴스 생성 전에 링에 채워 둘 최소량 (0.5초) 과 최대 대기 틱. */
    private static final int PREBUFFER_BYTES = PcmSource.BYTES_PER_SECOND / 2;
    private static final int PREBUFFER_MAX_TICKS = 40;

    private record ResumePoint(long positionMs, long savedAt) {}

    private final Map<String, ResumePoint> resumePositions = new LinkedHashMap<>();

    /** 이번 구역 체류 중 실패를 이미 알린 음원 (오류 채팅은 한 번만). */
    private final Set<String> reportedFailures = new HashSet<>();
    private int consecutiveFailures;
    private int retryDelayTicks;
    private ZoneTracker.Match pendingZone;

    private final TrackTitles titles;

    public MusicController(Settings settings) {
        this.settings = settings;
        this.titles = new TrackTitles(settings, this::bridge);
    }

    /** 음원 제목 캐시 (GUI·명령어 목록용). */
    public TrackTitles titles() {
        return titles;
    }

    private static SoundManager soundManager() {
        return MinecraftClient.getInstance().getSoundManager();
    }

    /** 마스터 볼륨이 0이면 바닐라가 소리 재생 자체를 건너뛴다. */
    private static boolean masterMuted() {
        return MinecraftClient.getInstance().options.getSoundVolume(SoundCategory.MASTER) <= 0f;
    }

    // ---- 창 비활성 시 음소거·일시정지 (settings.unfocused) ----
    /** 창 포커스에 따른 볼륨 배율 0~1. 모든 세션에 곱해진다. 0.3초에 걸쳐 바뀐다. */
    private float focusGain = 1f;
    private static final float FOCUS_STEP = 50f / 300f;

    /**
     * 사용자가 재생 막대의 일시정지(또는 /zm pause)로 멈춘 상태. 메모리에만 두고 게임을 다시 켜면 풀린다.
     * 멈춘 동안 구역이 바뀌면 새 곡은 불러만 두고 재생 버튼을 누를 때까지 조용하다.
     */
    private boolean userPaused;
    /** 지금 재생 소스를 OpenAL 수준에서 일시정지해 둔 상태 (사용자 멈춤 또는 창 비활성 일시정지). */
    private boolean sourceHeld;

    public boolean isPaused() {
        return userPaused;
    }

    /**
     * 멈춤·재생. 소리를 줄이거나 버리지 않고 사운드 엔진의 재생 소스 자체를 멈췄다가 그대로 다시 튼다.
     * 엔진에 미리 넘겨 둔 소리도 남아 있으므로 멈춘 바로 그 지점부터 끊김·페이드 없이 이어진다.
     */
    public void setPaused(boolean paused) {
        if (userPaused == paused) return;
        userPaused = paused;
        if (paused) {
            // 크로스페이드로 사라지던 이전 곡은 그냥 정리
            for (Session f : fadingOut) f.release();
            fadingOut.clear();
            holdSource(true);
        } else if (!focusPauseWanted()) {
            holdSource(false);
        }
    }

    /** 일시정지 ↔ 재생. 바뀐 뒤 상태(멈춤이면 true)를 돌려준다. */
    public boolean togglePause() {
        setPaused(!userPaused);
        return userPaused;
    }

    /** 지금 곡의 재생 소스를 멈추거나(true) 다시 튼다(false). 소스가 아직 없으면 아무것도 안 함. */
    private void holdSource(boolean hold) {
        Session s = current;
        sourceHeld = hold;
        if (s == null || s.sound == null) return;
        var sources = ((com.gradientnick.musiczone.client.mixin.SoundSystemAccessor)
                ((com.gradientnick.musiczone.client.mixin.SoundManagerAccessor) soundManager()).musiczone$getSoundSystem())
                .musiczone$getSources();
        var manager = sources.get(s.sound);
        if (manager == null) return;
        if (hold) manager.run(net.minecraft.client.sound.Source::pause);
        else manager.run(net.minecraft.client.sound.Source::resume);
    }

    /** 창 비활성 + 일시정지 모드. */
    private boolean focusPauseWanted() {
        return Settings.UNFOCUSED_PAUSE.equals(settings.unfocused) && !MinecraftClient.getInstance().isWindowFocused();
    }

    /** 매 틱: 창 포커스 상태를 읽어 focusGain 을 목표값으로 옮긴다. 상태가 바뀔 때만 실제로 무언가 달라진다. */
    private void tickFocus() {
        boolean silence = focusPauseWanted() || (Settings.UNFOCUSED_MUTE.equals(settings.unfocused)
                && !MinecraftClient.getInstance().isWindowFocused());
        float target = silence ? 0f : 1f;
        if (focusGain < target) focusGain = Math.min(target, focusGain + FOCUS_STEP);
        else if (focusGain > target) focusGain = Math.max(target, focusGain - FOCUS_STEP);
    }

    /** 지금 소스를 멈춰 둬야 하는가: 사용자 멈춤, 또는 창 비활성 일시정지로 소리가 다 내려간 뒤. */
    private boolean holdWanted() {
        return userPaused || (focusPauseWanted() && focusGain <= 0f);
    }

    private LavaBridge bridge() {
        if (bridge == null) bridge = new LavaBridge();
        return bridge;
    }

    public void shutdown() {
        titles.flush();
        if (current != null) current.release();
        current = null;
        for (Session s : fadingOut) s.release();
        fadingOut.clear();
        if (bridge != null) bridge.shutdown();
    }

    // ---- 조회 ----

    public String nowPlaying() {
        if (current == null) return null;
        if (current.loading) return Lang.t("player.loading_prefix", current.source);
        return current.title();
    }

    /**
     * 지금 곡 상태 (GUI 재생 막대용). 재생 중인 곡이 없으면 null.
     * @param positionMs 사운드 엔진에 넘어간 위치 (스피커보다 최대 1초 앞섬)
     * @param durationMs 곡 또는 구간 끝까지 길이, 모르면(라이브 스트림 등) -1
     */
    public record NowPlaying(String title, String source, boolean loading, long positionMs, long durationMs,
                             ZoneTracker.Match zone, boolean seekable, long minPositionMs, boolean paused) {}

    public NowPlaying nowPlayingInfo() {
        Session s = current;
        if (s == null) return null;
        if (s.loading || s.track == null) return new NowPlaying(titles.displayTitle(s.source), s.source, true, 0, -1, s.zone, false, 0, userPaused);
        long duration = s.track.getDuration();
        if (duration <= 0 || duration == Long.MAX_VALUE) duration = -1;
        if (s.spec.endMs() >= 0) duration = duration < 0 ? s.spec.endMs() : Math.min(duration, s.spec.endMs());
        // 위치 이동 중에는 목표 위치를 보여 준다
        long pos = s.seekPending() && s.seekTargetMs >= 0 ? s.seekTargetMs : s.playedMs();
        if (duration > 0) pos = Math.min(pos, duration);
        boolean seekable = !s.stopping && duration > 0 && s.track.isSeekable();
        return new NowPlaying(s.title(), s.source, false, pos, duration, s.zone, seekable, Math.max(0, s.spec.startMs()), userPaused);
    }

    public ZoneTracker.Match currentZone() {
        return current != null ? current.zone : null;
    }

    public boolean isPlaying() {
        return current != null && !current.loading && !current.stopping;
    }

    // ---- 구역 이벤트 ----

    // ---- 퇴장 지연: 구역을 나가도 exitDelayMs 동안은 그대로 두고, 그 안에 돌아오면 계속 ----
    private boolean exitPending;
    private ZoneTracker.Match exitTarget;
    private int exitTicks;

    @Override
    public void onZoneChanged(ZoneTracker.Match from, ZoneTracker.Match to, WorldContext ctx) {
        pendingZone = null;
        boolean leavingRealZone = to == null || to.pack().isDefaultZone(to.zone());

        if (leavingRealZone) {
            // 실제 구역에서 나감(밖 또는 기본 음악 영역으로): 바로 끊지 않고 잠시 기다린다
            if (current != null && !current.stopping && current.zone != null
                    && !current.zone.pack().isDefaultZone(current.zone.zone()) && settings.exitDelayMs > 0) {
                exitPending = true;
                exitTarget = to;
                exitTicks = Math.max(1, settings.exitDelayMs / 50);
                return;
            }
            exitPending = false;
            stopCurrent();
            if (to != null) startZone(to);
            return;
        }

        // 실제 구역 입장
        if (exitPending && current != null && sameZone(current.zone, to)) {
            // 나갔다가 곧바로 돌아옴: 아무 일도 없던 것처럼
            exitPending = false;
            current.zone = to;
            return;
        }
        exitPending = false;

        // 새 구역 목록에 지금 곡이 있으면 끊지 않고 이어서
        if (current != null && !current.stopping && current.source != null && to.zone().tracks.contains(current.source)) {
            current.zone = to;
            current.playlist = new ArrayList<>(to.zone().tracks);
            current.index = current.playlist.indexOf(current.source);
            return;
        }

        // 페이드아웃 중인 곡이 이 구역 것이면 되살린다 (잠깐 나갔다 들어온 경우)
        Session revived = null;
        for (Session s : fadingOut) {
            if (s.zone != null && sameZone(s.zone, to) && s.sound != null && !s.sound.isDone()
                    && !s.playbackFailed && to.zone().tracks.contains(s.source)) {
                revived = s;
                break;
            }
        }
        if (revived != null) {
            fadingOut.remove(revived);
            stopCurrent();
            revived.stopping = false;
            revived.fadeTarget = 1f;
            revived.zone = to;
            revived.playlist = new ArrayList<>(to.zone().tracks);
            revived.index = revived.playlist.indexOf(revived.source);
            current = revived;
            resumePositions.remove(revived.resumeKey());
            return;
        }

        stopCurrent();
        startZone(to);
    }

    private static boolean sameZone(ZoneTracker.Match a, ZoneTracker.Match b) {
        return a != null && b != null
                && a.pack().name.equalsIgnoreCase(b.pack().name)
                && a.zone().name.equalsIgnoreCase(b.zone().name)
                && a.zone().seed.equalsIgnoreCase(b.zone().seed)
                && a.zone().world.equalsIgnoreCase(b.zone().world);
    }

    /** 퇴장 지연 시간이 다 되면 실제로 정리하고 목적지(기본 음악)로 넘어간다. */
    private void tickExitDelay() {
        if (!exitPending) return;
        if (--exitTicks > 0) return;
        exitPending = false;
        ZoneTracker.Match target = exitTarget;
        exitTarget = null;
        stopCurrent();
        if (target != null) startZone(target);
    }

    @Override
    public void onContextChanged(WorldContext ctx) {
        if (ctx == null) {
            exitPending = false;
            stopCurrent();
        }
    }

    private void startZone(ZoneTracker.Match zone) {
        reportedFailures.clear();
        preloadFailed.clear();
        consecutiveFailures = 0;
        retryDelayTicks = 0;
        List<String> tracks = zone.zone().tracks;
        if (tracks.isEmpty()) return;
        int start = resumeIndex(zone);
        if (start < 0) start = Zone.MODE_SHUFFLE.equals(zone.zone().mode) ? random.nextInt(tracks.size()) : 0;
        load(zone, start);
    }

    private static String resumeKey(ZoneTracker.Match zone, String source) {
        // 기본 음악은 월드마다 이름이 같으므로 월드도 붙인다
        return zone.pack().name + "/" + zone.zone().name + "@" + zone.zone().world + ":" + zone.zone().seed + "|" + source;
    }

    /** 이 구역에서 마지막으로 위치를 기억해 둔 곡의 번호. 없으면 -1 (그 곡부터 이어서 시작한다). */
    private int resumeIndex(ZoneTracker.Match zone) {
        if (!settings.resumePlayback) return -1;
        List<String> tracks = zone.zone().tracks;
        long now = System.currentTimeMillis();
        int best = -1;
        long bestAt = Long.MIN_VALUE;
        for (int i = 0; i < tracks.size(); i++) {
            ResumePoint p = resumePositions.get(resumeKey(zone, tracks.get(i)));
            if (p == null || now - p.savedAt > RESUME_TTL_MS || p.savedAt <= bestAt) continue;
            best = i;
            bestAt = p.savedAt;
        }
        return best;
    }

    /** 현재 곡을 페이드아웃시켜 정리 목록으로 옮긴다. 나중에 같은 구역에 돌아오면 이어 재생하도록 위치를 기억한다. */
    public void stopCurrent() {
        stopCurrent(true);
    }

    private void stopCurrent(boolean rememberPosition) {
        if (current == null) return;
        Session s = current;
        current = null;
        if (rememberPosition) rememberPosition(s);
        s.stopping = true;
        s.fadeTarget = 0f;
        if (s.loading || s.sound == null || settings.fadeMs == 0) {
            s.release();
        } else {
            fadingOut.add(s);
        }
    }

    private void rememberPosition(Session s) {
        if (!settings.resumePlayback || s.loading || s.track == null || s.zone == null) return;
        long pos = s.playedMs();
        long duration = s.track.getDuration();
        boolean nearEnd = duration > 0 && duration != Long.MAX_VALUE && pos >= duration - RESUME_TAIL_MS;
        boolean nearSegmentEnd = s.spec != null && s.spec.endMs() >= 0 && pos >= s.spec.endMs() - RESUME_TAIL_MS;
        if (pos < RESUME_MIN_MS || nearEnd || nearSegmentEnd) {
            resumePositions.remove(s.resumeKey());
            return;
        }
        resumePositions.put(s.resumeKey(), new ResumePoint(pos, System.currentTimeMillis()));
        while (resumePositions.size() > RESUME_MAX_ENTRIES) {
            Iterator<String> it = resumePositions.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    private long resumePositionFor(Session s) {
        if (!settings.resumePlayback) return -1;
        ResumePoint p = resumePositions.remove(s.resumeKey());
        if (p == null || System.currentTimeMillis() - p.savedAt > RESUME_TTL_MS) return -1;
        return p.positionMs;
    }

    /** 지금 플레이어가 있는 구역 (ZoneTracker). 재생 중인 곡이 없을 때 "다음" 으로 시작하는 데 쓴다. */
    private java.util.function.Supplier<ZoneTracker.Match> currentMatch = () -> null;

    public void setCurrentMatchSupplier(java.util.function.Supplier<ZoneTracker.Match> supplier) {
        currentMatch = supplier;
    }

    /**
     * 다음 트랙으로 넘어간다. 일시정지 중이었으면 재생도 다시 시작한다.
     * 재생 중인 곡이 없으면(곡 없는 구역에 들어온 뒤 곡을 추가한 경우, 재시도 대기 중 등) 지금 구역을 처음부터 시작한다.
     * @return 아무것도 재생할 수 없으면 false
     */
    public boolean skip() {
        if (current == null) {
            ZoneTracker.Match here = pendingZone != null ? pendingZone : currentMatch.get();
            if (here == null || here.zone().tracks.isEmpty()) return false;
            userPaused = false;
            exitPending = false;
            pendingZone = null;
            startZone(here);
            return true;
        }
        userPaused = false;
        exitPending = false;
        Session s = current;
        stopCurrent(false);
        resumePositions.remove(s.resumeKey());
        int next = nextIndex(s, true);
        if (next < 0) return false;
        load(s.zone, next);
        return true;
    }

    // ---- 유튜브 재생목록 확장 ----

    /**
     * 재생목록 링크를 개별 영상 링크 목록으로 바꾼다. 비동기이며 콜백은 클라이언트 스레드에서 호출된다.
     * 단일 영상 링크면 그 하나만 담긴 목록을 돌려준다.
     */
    public void expandPlaylist(String url, java.util.function.Consumer<List<String>> onTracks,
                               java.util.function.Consumer<String> onError) {
        String identifier;
        try {
            identifier = LavaBridge.toIdentifier(url, settings.youtubeEnabled);
        } catch (IllegalArgumentException e) {
            onError.accept(e.getMessage());
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        bridge().load(identifier, new AudioLoadResultHandler() {
            @Override
            public void trackLoaded(AudioTrack track) {
                client.execute(() -> {
                    String uri = uriOf(track, url);
                    titles.record(uri, track.getInfo());
                    onTracks.accept(List.of(uri));
                });
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                List<String> uris = new ArrayList<>();
                for (AudioTrack t : playlist.getTracks()) {
                    String uri = uriOf(t, null);
                    if (uri != null && !uris.contains(uri)) uris.add(uri);
                }
                List<AudioTrack> found = new ArrayList<>(playlist.getTracks());
                client.execute(() -> {
                    for (AudioTrack t : found) {
                        String uri = uriOf(t, null);
                        if (uri != null) titles.record(uri, t.getInfo());
                    }
                    if (uris.isEmpty()) onError.accept(Lang.t("load.playlist_empty"));
                    else onTracks.accept(uris);
                });
            }

            @Override
            public void noMatches() {
                client.execute(() -> onError.accept(Lang.t("load.playlist_not_found")));
            }

            @Override
            public void loadFailed(FriendlyException e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                client.execute(() -> onError.accept(msg));
            }
        });
    }

    private static String uriOf(AudioTrack track, String fallback) {
        String uri = track.getInfo() != null ? track.getInfo().uri : null;
        return uri != null && !uri.isBlank() ? uri : fallback;
    }

    // ---- 로드 ----

    private void load(ZoneTracker.Match zone, int index) {
        List<String> playlist = new ArrayList<>(zone.zone().tracks);
        if (playlist.isEmpty() || index < 0 || index >= playlist.size()) return;

        Session session = new Session();
        session.zone = zone;
        session.playlist = playlist;
        session.index = index;
        session.source = playlist.get(index);
        session.spec = TrackSpec.parse(session.source);
        current = session;

        String identifier;
        try {
            identifier = LavaBridge.toIdentifier(session.source, settings.youtubeEnabled);
        } catch (IllegalArgumentException e) {
            onLoadFailed(session, e.getMessage());
            return;
        }

        Preloaded cached = preloadCache.remove(session.source);
        if (cached != null && System.currentTimeMillis() - cached.loadedAt < PRELOAD_TTL_MS) {
            if (settings.debug) ZoneMusicClient.chat(Lang.t("debug.preload_used", session.source));
            startPlayback(session, cached.track.makeClone());
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        bridge().load(identifier, new AudioLoadResultHandler() {
            @Override
            public void trackLoaded(AudioTrack track) {
                client.execute(() -> startPlayback(session, track));
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                AudioTrack track = playlist.getSelectedTrack();
                if (track == null && !playlist.getTracks().isEmpty()) track = playlist.getTracks().get(0);
                AudioTrack chosen = track;
                client.execute(() -> {
                    if (chosen == null) onLoadFailed(session, Lang.t("load.playlist_empty"));
                    else startPlayback(session, chosen);
                });
            }

            @Override
            public void noMatches() {
                client.execute(() -> onLoadFailed(session, Lang.t("load.not_found")));
            }

            @Override
            public void loadFailed(FriendlyException e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                LOGGER.warn("트랙 로드 실패 {}: {}", session.source, msg, settings.debug ? e : null);
                client.execute(() -> onLoadFailed(session, msg));
            }
        });
    }

    private void onLoadFailed(Session session, String reason) {
        if (session.cancelled || session != current) return;
        current = null;
        session.release();
        if (reportedFailures.add(session.source)) {
            ZoneMusicClient.chat("§c" + Lang.t("load.failed", session.source, reason));
        }
        consecutiveFailures++;
        if (consecutiveFailures >= session.playlist.size()) {
            // 목록 전체가 한 바퀴 실패: 간격을 늘려 재시도
            retryDelayTicks = Math.min(MAX_RETRY_DELAY_TICKS, 20 * (1 << Math.min(6, consecutiveFailures / session.playlist.size())));
            pendingZone = session.zone;
            pendingIndex = nextIndex(session, true);
            if (settings.debug) ZoneMusicClient.chat(Lang.t("debug.all_failed", retryDelayTicks / 20));
            return;
        }
        int next = nextIndex(session, true);
        if (next >= 0) load(session.zone, next);
    }

    private int pendingIndex;

    private void startPlayback(Session session, AudioTrack track) {
        if (session.cancelled || session != current) return;
        session.loading = false;
        session.track = track;
        titles.record(session.source, track.getInfo());
        session.ring = new PcmRingBuffer(PcmSource.BYTES_PER_SECOND * RING_SECONDS);
        session.player = bridge().createPlayer();
        session.player.addListener(new AudioEventAdapter() {
            @Override
            public void onTrackException(AudioPlayer player, AudioTrack t, FriendlyException exception) {
                LOGGER.warn("재생 중 오류 {}", session.source, exception);
                Throwable root = exception;
                while (root.getCause() != null && root.getCause() != root) root = root.getCause();
                session.failureDetail = exception.getMessage()
                        + (root != exception ? " (" + root.getClass().getSimpleName() + ": " + root.getMessage() + ")" : "");
                session.playbackFailed = true;
            }

            @Override
            public void onTrackStuck(AudioPlayer player, AudioTrack t, long thresholdMs) {
                LOGGER.warn("재생 멈춤 {} ({}ms)", session.source, thresholdMs);
                session.playbackFailed = true;
            }

            @Override
            public void onTrackEnd(AudioPlayer player, AudioTrack t, AudioTrackEndReason endReason) {
                if (endReason == AudioTrackEndReason.LOAD_FAILED) session.playbackFailed = true;
            }
        });
        // 시작 위치: 이어 재생 위치가 있으면 그것, 없으면 구간 시작
        long resume = resumePositionFor(session);
        long start = resume >= 0 ? resume : session.spec.startMs();
        if (start > 0) {
            if (track.isSeekable()) {
                if (isOgg(track)) {
                    session.seekTargetMs = start;
                    session.seekGen++;
                } else {
                    track.setPosition(start);
                }
                session.startPositionMs = start;
            } else {
                session.startPositionMs = 0;
                if (settings.debug) ZoneMusicClient.chat(Lang.t("debug.not_seekable", session.source));
            }
        }

        session.player.playTrack(track);
        startFeeder(session);

        session.fade = 0f;
        session.fadeTarget = 1f;
        // 링이 비어 있는 상태로 사운드를 열면 앞부분이 무음으로 채워지므로 조금 쌓일 때까지 기다린다 (tick 에서 처리)
        session.waitingForData = true;
        session.ticksWaiting = 0;
        consecutiveFailures = 0;

        String zoneLabel = session.zone == null ? "" : session.zone.pack().isDefaultZone(session.zone.zone())
                ? Lang.t("zone.default_music") : session.zone.zone().name;
        if (!userPaused) { // 일시정지 중에는 불러만 두므로 알리지 않는다
            ZoneMusicClient.get().announceSong(session.title(), zoneLabel,
                    resume >= RESUME_MIN_MS ? Lang.t("player.resumed_from", TrackSpec.format(resume)) : "");
        }
    }

    /** 링에 데이터가 충분히 쌓였거나 너무 오래 기다렸으면 사운드 인스턴스를 만들어 재생 시작. */
    private void startSoundIfReady(Session s) {
        if (!s.waitingForData) return;
        if (s.seekPending()) return; // 링에 아직 탐색 전 데이터가 있을 수 있다
        s.ticksWaiting++;
        boolean ready = s.ring.available() >= PREBUFFER_BYTES || s.ring.isEnded() || s.ticksWaiting >= PREBUFFER_MAX_TICKS;
        if (!ready) return;
        s.waitingForData = false;
        s.sound = new ZoneSoundInstance(s.ring, 0f);
        s.ticksSinceSoundStart = 0;
        s.applyVolume();
        soundManager().play(s.sound);
    }

    /** 탐색 뒤 타임코드가 [목표-1초, 목표+3초] 밖인 프레임은 탐색 전 잔여분으로 보고 버린다. */
    private static final long SEEK_TOLERANCE_BEFORE_MS = 1_000;
    private static final long SEEK_TOLERANCE_AFTER_MS = 3_000;
    /**
     * 탐색 요청 후 이 시간이 지나도 목표 근처 프레임이 안 나오면 그냥 받아들인다.
     * 프레임 개수로 세면 버퍼에 남은 옛 프레임이 순식간에 소진되어 (유튜브처럼 탐색이 느릴 때) 옛 위치를 받아들이게 된다.
     */
    private static final long SEEK_ACCEPT_ANY_AFTER_MS = 8_000;
    /** 탐색 결과를 이 틱 넘게 기다리면 실패로 보고 다음 곡으로. */
    private static final int SEEK_TIMEOUT_TICKS = 20 * 15;

    private void startFeeder(Session session) {
        session.feeder = new Thread(() -> feed(session), "ZoneMusic-feeder");
        session.feeder.setDaemon(true);
        session.feeder.start();
    }

    /**
     * 지금 곡을 positionMs 로 옮긴다. 구간(#시작-끝) 안으로 제한한다.
     * @return 실패 이유, 성공이면 null
     */
    public String seek(long positionMs) {
        Session s = current;
        if (s == null || s.stopping) return Lang.t("seek.nothing");
        if (s.loading || s.track == null) return Lang.t("seek.loading");
        if (!s.track.isSeekable()) return Lang.t("seek.not_seekable");
        exitPending = false;

        long min = Math.max(0, s.spec.startMs());
        long duration = s.track.getDuration();
        long max = duration > 0 && duration != Long.MAX_VALUE ? duration - 1_000 : Long.MAX_VALUE;
        if (s.spec.endMs() >= 0) max = Math.min(max, s.spec.endMs() - 1_000);
        long target = Math.max(min, Math.min(max, positionMs));

        // 엔진에 쌓인 탐색 전 소리를 바로 끊고, 새 위치 데이터가 쌓이면 짧게 페이드인
        if (s.sound != null) {
            s.sound.markDone();
            soundManager().stop(s.sound);
            s.sound = null;
        }
        s.waitingForData = true;
        s.ticksWaiting = 0;
        s.seekWaitTicks = 0;
        s.fade = 0f;
        s.quickFade = true;
        s.playbackFailed = false;
        s.seekTargetMs = target;
        s.seekGen++;

        restartFeederIfDead(s);
        return null;
    }

    /** 곡을 끝까지 다 읽어 피더가 끝난 상태면 트랙을 새로 열어 피더를 다시 돌린다 (탐색은 피더가 처리). */
    private void restartFeederIfDead(Session s) {
        if (s.feeder != null && s.feeder.isAlive()) return;
        if (s.player == null || s.ring == null || s.ring.isClosed()) return;
        AudioTrack clone = s.track.makeClone();
        s.track = clone;
        s.ring.clear();
        s.player.playTrack(clone);
        startFeeder(s);
    }

    private static boolean isOgg(AudioTrack track) {
        MediaContainerDescriptor container = null;
        if (track instanceof LocalAudioTrack local) container = local.getContainerTrackFactory();
        else if (track instanceof HttpAudioTrack http) container = http.getContainerTrackFactory();
        return container != null && "ogg".equals(container.probe.getName());
    }

    /** lavaplayer → 링 버퍼. 별도 스레드. */
    private void feed(Session session) {
        AudioPlayer player = session.player;
        PcmRingBuffer ring = session.ring;
        int issuedGen = 0;
        boolean filtering = false;
        long target = 0;
        long seekIssuedAt = 0;
        try {
            outer:
            while (!ring.isClosed() && !Thread.currentThread().isInterrupted()) {
                AudioFrame frame;
                try {
                    frame = player.provide(100, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    continue;
                }
                if (frame == null) {
                    if (player.getPlayingTrack() == null) break;
                    continue;
                }
                if (frame.isTerminator()) break;
                int gen = session.seekGen;
                if (gen != issuedGen) {
                    // 디코더가 프레임을 내놓은 뒤에 탐색하고(OGG), 탐색 전에 만들어진 프레임은 버린다
                    target = session.seekTargetMs;
                    session.track.setPosition(target);
                    issuedGen = gen;
                    filtering = true;
                    seekIssuedAt = System.currentTimeMillis();
                    continue;
                }
                if (filtering) {
                    long tc = frame.getTimecode();
                    boolean near = tc >= target - SEEK_TOLERANCE_BEFORE_MS && tc <= target + SEEK_TOLERANCE_AFTER_MS;
                    if (!near && System.currentTimeMillis() - seekIssuedAt < SEEK_ACCEPT_ANY_AFTER_MS) continue;
                    if (!near) LOGGER.warn("탐색 목표 {}ms 근처 프레임이 안 나와 {}ms 부터 재생 {}", target, tc, session.source);
                    filtering = false;
                    // 링의 탐색 전 데이터를 버리고, 이 프레임부터의 위치로 재생 위치 기준을 맞춘다
                    ring.clear();
                    session.startPositionMs = tc - ring.totalReadBytes() * 1000L / PcmSource.BYTES_PER_SECOND;
                    session.seekAppliedGen = issuedGen;
                    LOGGER.info("위치 이동 {}ms → 프레임 {}ms ({}ms 걸림)", target, tc, System.currentTimeMillis() - seekIssuedAt);
                }
                // 게임 일시정지 등으로 링이 가득 차 있으면 기다린다. 새 탐색 요청이 오면 이 프레임은 버린다
                while (!ring.write(frame.getData(), 0, frame.getDataLength(), 200)) {
                    if (ring.isClosed()) break outer;
                    if (session.seekGen != issuedGen) break;
                }
            }
        } catch (InterruptedException ignored) {
            // 정리 중
        } catch (Exception e) {
            LOGGER.warn("피더 스레드 오류 {}", session.source, e);
            session.playbackFailed = true;
        } finally {
            if (filtering && !ring.isClosed()) {
                // 탐색 위치가 곡 끝을 넘어 프레임이 더 안 나옴: 탐색 전 데이터를 버리고 곡을 끝낸다
                ring.clear();
                session.seekAppliedGen = issuedGen;
            }
            ring.markEnded();
        }
    }

    // ---- 틱 ----

    public void tick() {
        titles.tick();
        tickFocus();
        float step = settings.fadeMs <= 0 ? 1f : 50f / settings.fadeMs;
        tickExitDelay();

        // 페이드아웃 중인 곡 정리
        for (int i = fadingOut.size() - 1; i >= 0; i--) {
            Session s = fadingOut.get(i);
            s.fade = Math.max(0f, s.fade - step);
            s.applyVolume();
            if (s.fade <= 0f || s.sound == null || s.sound.isDone()) {
                s.release();
                fadingOut.remove(i);
            }
        }

        // 전체 실패 후 재시도 대기
        if (pendingZone != null && current == null) {
            if (--retryDelayTicks <= 0) {
                ZoneTracker.Match zone = pendingZone;
                pendingZone = null;
                load(zone, Math.max(0, pendingIndex));
            }
            return;
        }

        if (current == null || current.loading) return;
        Session s = current;

        // 마스터 볼륨 0: 바닐라는 새 소리를 재생하지 않고(SoundSystem.play 가 조용히 건너뜀) 0으로 내리는 순간 기존 소리도 모두 멈춘다.
        // 사라진 것으로 보고 재시작·다음 곡으로 넘어가지 않도록, 인스턴스만 내려 두고 링이 찬 채로 그 위치에서 기다린다.
        if (masterMuted()) {
            if (s.sound != null) {
                s.sound.markDone();
                soundManager().stop(s.sound);
                s.sound = null;
                s.waitingForData = true;
                s.ticksWaiting = 0;
                s.fade = 0f; // 다시 켤 때 페이드인
            }
            return;
        }

        // 멈춤(사용자·창 비활성): 재생 소스를 OpenAL 에서 일시정지해 그대로 둔다. 링도 읽히지 않아 위치가 멈춘다.
        // 바닐라가 일시정지 메뉴에서 돌아올 때 모든 소스를 다시 트는(resumeAll) 경우가 있어 매 틱 다시 멈춘다.
        if (holdWanted()) {
            if (s.sound != null) holdSource(true);
            else sourceHeld = true;
            return;
        }
        if (sourceHeld) holdSource(false);
        // 창 비활성 일시정지로 소리를 내리는 중(0.3초): 새 사운드 인스턴스를 만들지 않는다
        if (focusPauseWanted() && s.sound == null) return;
        if (s.seekPending()) {
            // 피더가 탐색 요청을 받기 전에 끝나 버린 경우 다시 돌린다
            boolean failed = s.playbackFailed;
            if (!failed) restartFeederIfDead(s);
            if (failed || ++s.seekWaitTicks > SEEK_TIMEOUT_TICKS) {
                current = null;
                s.release();
                onLoadFailed(restoreForFailure(s), failed && s.failureDetail != null
                        ? Lang.t("load.play_error_detail", s.failureDetail) : Lang.t("seek.failed"));
                return;
            }
        }
        startSoundIfReady(s);
        if (s.sound == null) return;
        s.ticksSinceSoundStart++;

        if (s.fade < s.fadeTarget) {
            // 위치 이동 직후는 0.25초 만에 페이드인
            s.fade = Math.min(s.fadeTarget, s.fade + (s.quickFade ? 0.2f : step));
            if (s.fade >= s.fadeTarget) s.quickFade = false;
        }
        s.applyVolume();

        // 구간 끝 도달: 페이드아웃하며 다음 곡으로 (loop 면 같은 곡을 구간 시작부터 다시)
        if (s.spec.endMs() >= 0 && s.playedMs() >= s.spec.endMs()) {
            resumePositions.remove(s.resumeKey());
            stopCurrent(false);
            int next = nextIndex(s, false);
            if (next >= 0) load(s.zone, next);
            return;
        }

        if (s.sound.isDone()) {
            // 곡 끝 (또는 재생 오류로 스트림 종료)
            boolean failed = s.playbackFailed;
            current = null;
            resumePositions.remove(s.resumeKey());
            s.release();
            if (failed) {
                onLoadFailed(restoreForFailure(s), (s.failureDetail != null ? Lang.t("load.play_error_detail", s.failureDetail) : Lang.t("load.play_error")));
                return;
            }
            int next = nextIndex(s, false);
            if (next >= 0) load(s.zone, next);
            return;
        }

        // 사운드 엔진이 인스턴스를 떨어뜨렸는지(버퍼 언더런 등) 감시
        if (s.ticksSinceSoundStart > WATCHDOG_GRACE_TICKS && !soundManager().isPlaying(s.sound)) {
            if (s.soundRestarts < MAX_SOUND_RESTARTS && !s.ring.isEnded()) {
                s.soundRestarts++;
                s.ticksSinceSoundStart = 0;
                LOGGER.warn("사운드 인스턴스가 사라져 다시 시작 ({}/{}) {}", s.soundRestarts, MAX_SOUND_RESTARTS, s.source);
                s.sound = new ZoneSoundInstance(s.ring, 0f);
                s.applyVolume();
                soundManager().play(s.sound);
            } else {
                current = null;
                s.release();
                int next = nextIndex(s, false);
                if (next >= 0) load(s.zone, next);
            }
        }
    }

    // ---- 사전 로딩 ----

    /**
     * 매 초 한 번, 플레이어가 구역 밖에서 경계 preloadDistance 블록 안에 있으면 그 구역의 첫 트랙을 미리 해석한다.
     * 로컬 파일은 빠르므로 건너뛰고 링크·유튜브만 대상.
     */
    public void preloadTick(MinecraftClient client, PackManager packs, WorldContext ctx) {
        if (settings.preloadDistance <= 0 || ctx == null || client.player == null) return;
        if (++preloadCounter < PRELOAD_CHECK_TICKS) return;
        preloadCounter = 0;

        long now = System.currentTimeMillis();
        preloadCache.entrySet().removeIf(e -> now - e.getValue().loadedAt > PRELOAD_TTL_MS);

        BlockPos pos = client.player.getBlockPos();
        for (ZonePack pack : packs.activeFor(ctx)) {
            for (Zone zone : pack.zones) {
                if (zone.tracks.isEmpty() || !zone.appliesIn(ctx)) continue;
                int dist = zone.distanceTo(pos.getX(), pos.getY(), pos.getZ());
                if (dist == 0 || dist > settings.preloadDistance) continue;
                String source = zone.tracks.get(0);
                if (source.startsWith(PackCodec.LOCAL_PREFIX)) continue;
                if (preloadCache.containsKey(source) || preloading.contains(source) || preloadFailed.contains(source)) continue;
                if (current != null && source.equals(current.source)) continue;
                preload(client, source);
            }
        }
    }

    private void preload(MinecraftClient client, String source) {
        String identifier;
        try {
            identifier = LavaBridge.toIdentifier(source, settings.youtubeEnabled);
        } catch (IllegalArgumentException e) {
            preloadFailed.add(source);
            return;
        }
        preloading.add(source);
        if (settings.debug) ZoneMusicClient.chat(Lang.t("debug.preload_start", source));
        bridge().load(identifier, new AudioLoadResultHandler() {
            @Override
            public void trackLoaded(AudioTrack track) {
                client.execute(() -> putPreloaded(source, track));
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                AudioTrack track = playlist.getSelectedTrack();
                if (track == null && !playlist.getTracks().isEmpty()) track = playlist.getTracks().get(0);
                AudioTrack chosen = track;
                client.execute(() -> {
                    if (chosen != null) putPreloaded(source, chosen);
                    else preloadDone(source, false);
                });
            }

            @Override
            public void noMatches() {
                client.execute(() -> preloadDone(source, false));
            }

            @Override
            public void loadFailed(FriendlyException e) {
                client.execute(() -> preloadDone(source, false));
            }
        });
    }

    private void putPreloaded(String source, AudioTrack track) {
        preloadDone(source, true);
        preloadCache.put(source, new Preloaded(track, System.currentTimeMillis()));
        while (preloadCache.size() > PRELOAD_MAX_ENTRIES) {
            Iterator<String> it = preloadCache.keySet().iterator();
            it.next();
            it.remove();
        }
        if (settings.debug) ZoneMusicClient.chat(Lang.t("debug.preload_done", source));
    }

    private void preloadDone(String source, boolean ok) {
        preloading.remove(source);
        if (!ok) preloadFailed.add(source);
    }

    /** 실패 처리는 current == session 을 전제하므로 잠시 되돌려 놓는다. */
    private Session restoreForFailure(Session s) {
        s.cancelled = false;
        current = s;
        return s;
    }

    /**
     * 다음 트랙 인덱스. once 모드에서 목록 끝이면 -1.
     * @param forceAdvance skip/실패처럼 once 모드에서도 반드시 넘어가야 할 때
     */
    private int nextIndex(Session s, boolean forceAdvance) {
        int size = s.playlist.size();
        if (size == 0) return -1;
        String mode = s.zone.zone().mode;
        if (Zone.MODE_SHUFFLE.equals(mode)) {
            if (size == 1) return 0;
            int next;
            do {
                next = random.nextInt(size);
            } while (next == s.index);
            return next;
        }
        int next = s.index + 1;
        if (next >= size) {
            if (Zone.MODE_ONCE.equals(mode) && !forceAdvance) return -1;
            next = 0;
        }
        return next;
    }
}
