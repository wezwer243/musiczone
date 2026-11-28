package com.gradientnick.musiczone.client.pack;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.world.WorldContext;

import java.util.ArrayList;
import java.util.List;

/** 팩 안의 구역 하나. min·max 블록 좌표 양쪽 포함. */
public final class Zone {
    public static final String MODE_LOOP = "loop";
    public static final String MODE_SHUFFLE = "shuffle";
    public static final String MODE_ONCE = "once";

    public String name = "";
    public int[] min = new int[3];
    public int[] max = new int[3];
    public int priority = 0;
    public String mode = MODE_LOOP;
    /** 구역 볼륨 0.0~1.0. 전체 볼륨(settings.volume)에 곱해진다. */
    public float volume = 1.0f;
    public List<String> tracks = new ArrayList<>();
    /**
     * 이 구역이 있는 월드: 차원 ID 와 해시 시드. "*" 는 전체.
     * 같은 서버의 다른 채널(프록시 하위 서버)은 시드로 구분된다.
     * JSON 에 없으면 null 로 읽히고, 옛 팩(formatVersion 1)은 {@link ZonePack#normalize} 가 팩의 값을 옮겨 넣는다.
     */
    public String world;
    public String seed;

    public Zone() {}

    public Zone(String name, int x1, int y1, int z1, int x2, int y2, int z2) {
        this.name = name;
        this.min = new int[]{x1, y1, z1};
        this.max = new int[]{x2, y2, z2};
        normalize();
    }

    /** min ≤ max 가 되도록 정렬하고 누락된 필드를 채운다. */
    public void normalize() {
        if (min == null || min.length != 3) min = new int[3];
        if (max == null || max.length != 3) max = new int[3];
        for (int i = 0; i < 3; i++) {
            if (min[i] > max[i]) {
                int t = min[i];
                min[i] = max[i];
                max[i] = t;
            }
        }
        if (tracks == null) tracks = new ArrayList<>();
        if (name == null) name = "";
        if (Float.isNaN(volume)) volume = 1.0f;
        volume = Math.max(0f, Math.min(1f, volume));
        if (mode == null || !(mode.equals(MODE_LOOP) || mode.equals(MODE_SHUFFLE) || mode.equals(MODE_ONCE))) {
            mode = MODE_LOOP;
        }
        if (world == null || world.isBlank()) world = ZonePack.ANY;
        if (seed == null || seed.isBlank()) {
            seed = ZonePack.ANY;
        } else if (!ZonePack.ANY.equals(seed)) {
            String n = WorldContext.normalizeSeed(seed);
            seed = n == null ? ZonePack.ANY : n;
        }
    }

    /** 이 구역이 지금 월드(차원·시드)에 있는가. 서버는 팩이 판정한다. */
    public boolean appliesIn(WorldContext ctx) {
        if (ctx == null) return false;
        return (ZonePack.ANY.equals(world) || world.equalsIgnoreCase(ctx.world()))
                && (ZonePack.ANY.equals(seed) || seed.equalsIgnoreCase(ctx.seed()));
    }

    /** 정확히 이 월드에 묶여 있는가 (와일드카드 아님). 기본 음악 항목 찾기용. */
    public boolean boundExactlyTo(WorldContext ctx) {
        return ctx != null && world.equalsIgnoreCase(ctx.world()) && seed.equalsIgnoreCase(ctx.seed());
    }

    /** 지금 월드에 묶는다. */
    public void bindTo(WorldContext ctx) {
        if (ctx == null) {
            world = ZonePack.ANY;
            seed = ZonePack.ANY;
        } else {
            world = ctx.world();
            seed = ctx.seed();
        }
    }

    /** "오버월드 · 시드 ebfb11…" 같은 짧은 월드 표기. */
    public String describeWorld() {
        return describeWorld(world, seed);
    }

    public static String describeWorld(String world, String seed) {
        String w = ZonePack.ANY.equals(world) ? Lang.t("world.all_dimensions") : switch (world) {
            case "minecraft:overworld" -> Lang.t("world.overworld");
            case "minecraft:the_nether" -> Lang.t("world.nether");
            case "minecraft:the_end" -> Lang.t("world.end");
            default -> world;
        };
        String s = ZonePack.ANY.equals(seed) ? Lang.t("world.all_worlds") : Lang.t("world.seed", seed.substring(0, Math.min(6, seed.length())) + "…");
        return w + " · " + s;
    }

    /** 화면 표시용 이름. 기본 음악 항목의 내부 이름 "(기본)" 은 언어에 맞게 바꾼다. */
    public String displayName() {
        return ZonePack.DEFAULT_ZONE_NAME.equals(name) ? Lang.t("zone.default_name") : name;
    }

    public boolean contains(int x, int y, int z) {
        return x >= min[0] && x <= max[0]
                && y >= min[1] && y <= max[1]
                && z >= min[2] && z <= max[2];
    }

    /** 구역이 차지하는 블록 수 (겹칠 때 작은 쪽 우선 판정용). */
    public long blockCount() {
        return (long) (max[0] - min[0] + 1) * (max[1] - min[1] + 1) * (max[2] - min[2] + 1);
    }

    /** 상자 밖 한 점에서 상자까지의 체비셰프 거리(블록). 안이면 0. */
    public int distanceTo(int x, int y, int z) {
        int dx = Math.max(Math.max(min[0] - x, x - max[0]), 0);
        int dy = Math.max(Math.max(min[1] - y, y - max[1]), 0);
        int dz = Math.max(Math.max(min[2] - z, z - max[2]), 0);
        return Math.max(dx, Math.max(dy, dz));
    }

    public String describeBounds() {
        return "(" + min[0] + "," + min[1] + "," + min[2] + ") ~ (" + max[0] + "," + max[1] + "," + max[2] + ")";
    }
}
