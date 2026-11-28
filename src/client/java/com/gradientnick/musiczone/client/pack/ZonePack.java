package com.gradientnick.musiczone.client.pack;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.world.WorldContext;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 팩 하나 = JSON 파일 하나 = 보통 서버 하나.
 * 팩은 서버 주소로 적용 대상을 고르고, 그 안의 구역·기본 음악은 각자 월드(차원·해시 시드)를 기억한다.
 * 그래서 프록시 서버의 로비·채널 구역을 한 팩에 담을 수 있다. "*" 는 전체 일치.
 *
 * formatVersion 1 (1.2.0 까지): 팩 하나가 서버·차원·시드 한 곳에 묶이고, 기본 음악이 팩에 하나.
 * 읽을 때 {@link #normalize} 가 팩의 차원·시드를 구역·기본 음악으로 옮기고 팩은 서버 단위로 넓힌다.
 */
public final class ZonePack {
    public static final int CURRENT_FORMAT = 2;
    public static final String ANY = "*";

    public int formatVersion = CURRENT_FORMAT;
    public String name = "";
    public String author = "";
    public String server = ANY;
    /** 팩 전체에 거는 추가 조건 (보통 "*"). 구역별 월드는 {@link Zone#world}·{@link Zone#seed}. */
    public String world = ANY;
    public String seed = ANY;
    public boolean enabled = true;
    public List<Zone> zones = new ArrayList<>();
    /**
     * 월드별 기본 음악 (어떤 구역에도 없을 때). 구역과 같은 형식이지만 좌표는 쓰지 않는다.
     * 한 월드에 하나. 곡이 없는 항목은 읽을 때 지워진다.
     */
    public List<Zone> defaults = new ArrayList<>();

    // ---- formatVersion 1 의 기본 음악 (읽기 전용, 옮긴 뒤 null 로 비워 저장되지 않게) ----
    public List<String> defaultTracks;
    public String defaultMode;
    public Float defaultVolume;

    public static final String DEFAULT_ZONE_NAME = "(기본)";

    /** 디스크 위치. 직렬화하지 않음. */
    public transient Path file;

    public void normalize() {
        if (name == null) name = "";
        if (author == null) author = "";
        if (server == null || server.isBlank()) server = ANY;
        if (world == null || world.isBlank()) world = ANY;
        if (seed == null || seed.isBlank()) seed = ANY;
        else if (!ANY.equals(seed)) {
            String n = WorldContext.normalizeSeed(seed);
            seed = n == null ? ANY : n;
        }
        if (zones == null) zones = new ArrayList<>();
        zones.removeIf(z -> z == null);
        if (defaults == null) defaults = new ArrayList<>();
        defaults.removeIf(z -> z == null);

        if (formatVersion < 2) migrateFromV1();

        zones.forEach(Zone::normalize);
        for (Zone d : defaults) {
            d.normalize();
            d.name = DEFAULT_ZONE_NAME;
            d.priority = Integer.MIN_VALUE;
            d.tracks.removeIf(t -> t == null || t.isBlank());
        }
        defaults.removeIf(d -> d.tracks.isEmpty());
        defaultTracks = null;
        defaultMode = null;
        defaultVolume = null;
    }

    /** 팩에 걸려 있던 차원·시드를 구역과 기본 음악으로 내리고, 팩은 서버 단위로 넓힌다. */
    private void migrateFromV1() {
        for (Zone z : zones) {
            if (z.world == null) z.world = world;
            if (z.seed == null) z.seed = seed;
        }
        if (defaultTracks != null && !defaultTracks.isEmpty()) {
            Zone d = new Zone();
            d.world = world;
            d.seed = seed;
            d.tracks = new ArrayList<>(defaultTracks);
            d.mode = defaultMode;
            d.volume = defaultVolume == null ? 1.0f : defaultVolume;
            defaults.add(d);
        }
        world = ANY;
        seed = ANY;
        formatVersion = CURRENT_FORMAT;
    }

    // ---- 기본 음악 ----

    /** 이 월드에서 재생할 기본 음악 (곡이 있는 것만). 정확히 이 월드에 묶인 것 우선, 없으면 와일드카드. */
    public Zone defaultFor(WorldContext ctx) {
        if (ctx == null) return null;
        Zone wildcard = null;
        for (Zone d : defaults) {
            if (d.tracks.isEmpty() || !d.appliesIn(ctx)) continue;
            if (d.boundExactlyTo(ctx)) return d;
            if (wildcard == null) wildcard = d;
        }
        return wildcard;
    }

    /**
     * 편집용 기본 음악 항목. 이 월드에 정확히 묶인 항목이 없으면 새로 만든다(곡이 없으면 저장 시 남지만 다음 로드에서 지워짐).
     * 월드 밖(ctx null)이면 첫 항목, 없으면 모든 월드용 항목.
     */
    public Zone defaultForEdit(WorldContext ctx) {
        for (Zone d : defaults) {
            if (ctx == null || d.boundExactlyTo(ctx)) return d;
        }
        if (ctx != null) {
            // 와일드카드 항목이 이 월드에 적용 중이면 그것을 편집 (모든 월드 공통 기본 음악)
            for (Zone d : defaults) {
                if (d.appliesIn(ctx)) return d;
            }
        }
        Zone d = new Zone();
        d.normalize();
        d.name = DEFAULT_ZONE_NAME;
        d.priority = Integer.MIN_VALUE;
        d.bindTo(ctx);
        defaults.add(d);
        return d;
    }

    public boolean isDefaultZone(Zone zone) {
        if (zone == null) return false;
        for (Zone d : defaults) {
            if (d == zone) return true;
        }
        return false;
    }

    /** 곡이 있는 기본 음악 항목 수 (모든 월드). */
    public int defaultTrackCount() {
        int n = 0;
        for (Zone d : defaults) n += d.tracks.size();
        return n;
    }

    // ---- 적용 대상 ----

    public boolean matches(WorldContext ctx) {
        if (ctx == null) return false;
        return matchField(server, ctx.server()) && matchField(world, ctx.world()) && matchField(seed, ctx.seed());
    }

    /** 서버·차원은 맞는데 팩 전체 시드 조건만 달라서 적용되지 않는 상태. 목록에서 안내용. */
    public boolean matchesExceptSeed(WorldContext ctx) {
        if (ctx == null) return false;
        return matchField(server, ctx.server()) && matchField(world, ctx.world()) && !matchField(seed, ctx.seed());
    }

    /** 팩을 지금 서버용으로. 구역은 각자 월드를 기억하므로 건드리지 않는다. */
    public void targetTo(WorldContext ctx) {
        if (ctx == null) return;
        server = ctx.server();
        world = ANY;
        seed = ANY;
    }

    /**
     * 모든 구역·기본 음악이 한 월드에만 있으면 그 월드를 지금 월드로 바꾼다 (가져온 팩을 내 월드에서 쓰기).
     * 여러 월드에 나뉘어 있으면 어디로 옮길지 알 수 없으므로 그대로 둔다.
     * @return 옮겼으면 true
     */
    public boolean rebindSingleWorld(WorldContext ctx) {
        if (ctx == null) return false;
        String w = null, s = null;
        List<Zone> all = new ArrayList<>(zones);
        all.addAll(defaults);
        if (all.isEmpty()) return false;
        for (Zone z : all) {
            if (w == null) {
                w = z.world;
                s = z.seed;
            } else if (!w.equalsIgnoreCase(z.world) || !s.equalsIgnoreCase(z.seed)) {
                return false;
            }
        }
        for (Zone z : all) z.bindTo(ctx);
        return true;
    }

    /** 표시용 적용 대상. 팩 전체 조건이 서버뿐이면 서버만. */
    public String describeTarget() {
        String s = ANY.equals(server) ? Lang.t("target.all_servers") : server;
        if (ANY.equals(world) && ANY.equals(seed)) return s;
        return s + " / " + Zone.describeWorld(world, seed);
    }

    /** 이 팩의 구역·기본 음악이 걸쳐 있는 서로 다른 월드 수. */
    public int worldCount() {
        List<String> keys = new ArrayList<>();
        List<Zone> all = new ArrayList<>(zones);
        all.addAll(defaults);
        for (Zone z : all) {
            String k = z.world.toLowerCase() + "|" + z.seed.toLowerCase();
            if (!keys.contains(k)) keys.add(k);
        }
        return keys.size();
    }

    private static boolean matchField(String pattern, String value) {
        return ANY.equals(pattern) || pattern.equalsIgnoreCase(value);
    }

    public Zone findZone(String zoneName) {
        for (Zone z : zones) {
            if (z.name.equalsIgnoreCase(zoneName)) return z;
        }
        return null;
    }
}
