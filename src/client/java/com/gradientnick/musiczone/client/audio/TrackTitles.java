package com.gradientnick.musiczone.client.audio;

import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.config.Settings;
import com.gradientnick.musiczone.client.pack.PackCodec;
import com.gradientnick.musiczone.client.pack.TrackSpec;
import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 음원 → 제목·작성자·길이. GUI 곡 목록과 명령어 목록에 보여 주기 위한 것.
 * lavaplayer 로 메타데이터만 읽고(재생은 하지 않음) 링크·유튜브 결과는 zonemusic/titles.json 에 저장해
 * 다음 실행 때 다시 묻지 않는다. 로컬 파일은 빠르고 내용이 바뀔 수 있으므로 메모리에만 둔다.
 * 모든 메서드는 클라이언트 스레드에서만 호출한다.
 */
public final class TrackTitles {
    private static final Logger LOGGER = LoggerFactory.getLogger("ZoneMusic");
    private static final int MAX_CONCURRENT = 2;
    private static final int MAX_ENTRIES = 2000;
    private static final int SAVE_DELAY_TICKS = 100;

    /** 제목이 없으면 title 은 빈 문자열(조회는 끝났지만 태그 없음). 길이를 모르면 -1. */
    public static final class Info {
        public String title = "";
        public String author = "";
        public long durationMs = -1;

        Info() {}

        Info(String title, String author, long durationMs) {
            this.title = title == null ? "" : title;
            this.author = author == null ? "" : author;
            this.durationMs = durationMs;
        }

        public boolean hasTitle() {
            return title != null && !title.isBlank();
        }
    }

    private final Settings settings;
    private final Supplier<LavaBridge> bridge;
    private final Map<String, Info> cache = new LinkedHashMap<>();
    private final Deque<String> queue = new ArrayDeque<>();
    private final Set<String> queued = new HashSet<>();
    private final Set<String> failed = new HashSet<>();
    private final Set<String> inFlight = new HashSet<>();
    private boolean loaded;
    private int saveCountdown = -1;

    public TrackTitles(Settings settings, Supplier<LavaBridge> bridge) {
        this.settings = settings;
        this.bridge = bridge;
    }

    private static String key(String source) {
        return TrackSpec.stripFragment(source == null ? "" : source.trim());
    }

    private static boolean isLocal(String key) {
        return key.startsWith(PackCodec.LOCAL_PREFIX);
    }

    // ---- 조회 ----

    /** 알고 있는 정보. 아직 모르면 null (필요하면 {@link #request} 로 요청). */
    public Info get(String source) {
        ensureLoaded();
        return cache.get(key(source));
    }

    /** 조회 대기 또는 진행 중. */
    public boolean isPending(String source) {
        return queued.contains(key(source));
    }

    /** 목록에 보일 이름: 태그 제목 → 파일명·링크 끝부분. 구간 표기가 있으면 뒤에 붙인다. */
    public String displayTitle(String source) {
        Info info = get(source);
        TrackSpec spec = TrackSpec.parse(source);
        String segment = spec.hasSegment() ? " [" + spec.describe() + "]" : "";
        if (info != null && info.hasTitle()) return info.title + segment;
        return fallbackName(spec.source()) + segment;
    }

    /** 태그가 없을 때 쓸 이름. local: → 파일명, 링크 → 경로 마지막 부분(없으면 호스트). */
    public static String fallbackName(String rawSource) {
        String source = key(rawSource);
        if (isLocal(source)) {
            String path = source.substring(PackCodec.LOCAL_PREFIX.length());
            int slash = path.lastIndexOf('/');
            return slash >= 0 ? path.substring(slash + 1) : path;
        }
        try {
            URI uri = new URI(source);
            String path = uri.getPath() == null ? "" : uri.getPath();
            if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            int slash = path.lastIndexOf('/');
            String last = slash >= 0 ? path.substring(slash + 1) : path;
            if (PackCodec.isYoutube(source) || last.isBlank() || last.equals("watch")) {
                return uri.getHost() != null ? uri.getHost() + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : path) : source;
            }
            return URLDecoder.decode(last, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return source;
        }
    }

    // ---- 요청 ----

    /** 모르는 음원이면 조회 대기열에 넣는다. 이미 알거나 실패한 음원, 유튜브가 꺼져 있을 때의 유튜브는 무시. */
    public void request(String source) {
        ensureLoaded();
        String k = key(source);
        if (k.isBlank() || cache.containsKey(k) || queued.contains(k) || failed.contains(k)) return;
        if (PackCodec.isYoutube(k) && !settings.youtubeEnabled) return;
        if (PackCodec.isYoutubePlaylist(k)) return;
        queued.add(k);
        queue.addLast(k);
    }

    /** 재생·재생목록 확장으로 이미 얻은 정보를 기록한다 (조회 요청 없이). */
    public void record(String source, AudioTrackInfo info) {
        if (info == null) return;
        ensureLoaded();
        String k = key(source);
        if (k.isBlank()) return;
        put(k, toInfo(info));
    }

    private static Info toInfo(AudioTrackInfo info) {
        String title = clean(info.title, "Unknown title");
        String author = clean(info.author, "Unknown artist");
        long length = info.isStream || info.length <= 0 || info.length == Long.MAX_VALUE ? -1 : info.length;
        return new Info(title, author, length);
    }

    private static String clean(String value, String placeholder) {
        if (value == null || value.isBlank() || value.equalsIgnoreCase(placeholder)) return "";
        return value.trim();
    }

    private void put(String k, Info info) {
        cache.remove(k);
        cache.put(k, info);
        while (cache.size() > MAX_ENTRIES) {
            Iterator<String> it = cache.keySet().iterator();
            it.next();
            it.remove();
        }
        if (!isLocal(k)) saveCountdown = SAVE_DELAY_TICKS;
    }

    // ---- 틱 ----

    public void tick() {
        while (inFlight.size() < MAX_CONCURRENT && !queue.isEmpty()) {
            resolve(queue.pollFirst());
        }
        if (saveCountdown > 0 && --saveCountdown == 0) save();
    }

    private void resolve(String k) {
        String identifier;
        try {
            identifier = LavaBridge.toIdentifier(k, settings.youtubeEnabled);
        } catch (IllegalArgumentException e) {
            finish(k, null);
            return;
        }
        inFlight.add(k);
        MinecraftClient client = MinecraftClient.getInstance();
        try {
            bridge.get().load(identifier, new AudioLoadResultHandler() {
                @Override
                public void trackLoaded(AudioTrack track) {
                    Info info = toInfo(track.getInfo());
                    client.execute(() -> finish(k, info));
                }

                @Override
                public void playlistLoaded(AudioPlaylist playlist) {
                    AudioTrack t = playlist.getSelectedTrack();
                    if (t == null && !playlist.getTracks().isEmpty()) t = playlist.getTracks().get(0);
                    Info info = t != null ? toInfo(t.getInfo()) : new Info(playlist.getName(), "", -1);
                    client.execute(() -> finish(k, info));
                }

                @Override
                public void noMatches() {
                    client.execute(() -> finish(k, null));
                }

                @Override
                public void loadFailed(FriendlyException e) {
                    client.execute(() -> finish(k, null));
                }
            });
        } catch (RuntimeException e) {
            LOGGER.warn("제목 조회 실패 {}", k, e);
            client.execute(() -> finish(k, null));
        }
    }

    private void finish(String k, Info info) {
        inFlight.remove(k);
        queued.remove(k);
        if (info == null) failed.add(k);
        else put(k, info);
    }

    // ---- 파일 ----

    private static Path file() {
        return ConfigIO.rootDir().resolve("titles.json");
    }

    private void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (!Files.exists(f)) return;
        try {
            Map<String, Info> read = ConfigIO.GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8),
                    new TypeToken<LinkedHashMap<String, Info>>() {}.getType());
            if (read == null) return;
            for (Map.Entry<String, Info> e : read.entrySet()) {
                if (e.getKey() == null || e.getValue() == null || isLocal(e.getKey())) continue;
                Info v = e.getValue();
                cache.put(e.getKey(), new Info(v.title, v.author, v.durationMs));
            }
        } catch (IOException | JsonParseException e) {
            LOGGER.warn("titles.json 읽기 실패, 무시", e);
        }
    }

    /** 바뀐 내용이 있으면 바로 저장 (게임 종료 시). */
    public void flush() {
        if (saveCountdown > 0) save();
    }

    private void save() {
        saveCountdown = -1;
        Map<String, Info> out = new LinkedHashMap<>();
        for (Map.Entry<String, Info> e : cache.entrySet()) {
            if (!isLocal(e.getKey())) out.put(e.getKey(), e.getValue());
        }
        try {
            ConfigIO.ensureDirs();
            Files.writeString(file(), ConfigIO.GSON.toJson(out), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("titles.json 저장 실패", e);
        }
    }
}
