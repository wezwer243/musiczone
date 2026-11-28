package com.gradientnick.musiczone.client.zone;

import com.gradientnick.musiczone.client.pack.PackManager;
import com.gradientnick.musiczone.client.pack.Zone;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 5틱마다 플레이어 위치로 현재 구역을 판정한다.
 * 우선순위 높은 쪽 → 같으면 부피 작은 쪽. 구역을 벗어나면 10틱(=2회 판정) 유지 후 퇴장 처리.
 */
public final class ZoneTracker {
    public static final int CHECK_INTERVAL_TICKS = 5;
    public static final int EXIT_GRACE_TICKS = 10;

    public record Match(ZonePack pack, Zone zone) {
        public String label() {
            return pack.name + "/" + zone.displayName();
        }
    }

    public interface Listener {
        /** from·to 중 하나는 null일 수 있다(입장·퇴장). 둘 다 non-null이면 전환. */
        void onZoneChanged(Match from, Match to, WorldContext ctx);

        /** 서버·월드가 바뀌었을 때(월드 나가기 포함, ctx는 null 가능). */
        default void onContextChanged(WorldContext ctx) {}
    }

    private final PackManager packs;
    private final List<Listener> listeners = new ArrayList<>();
    private WorldContext context;
    private Match current;
    private int tickCounter;
    private int ticksOutside;

    public ZoneTracker(PackManager packs) {
        this.packs = packs;
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public Match current() {
        return current;
    }

    public WorldContext context() {
        return context;
    }

    /** 팩 리로드 뒤 즉시 재판정하도록. */
    public void invalidate() {
        tickCounter = CHECK_INTERVAL_TICKS;
        // 현재 매치의 객체가 리로드로 바뀌었을 수 있으므로 이름 기준으로 다시 찾는다
        if (current != null) {
            ZonePack pack = packs.get(current.pack.name);
            Zone zone = null;
            if (pack != null) {
                if (current.pack.isDefaultZone(current.zone)) {
                    zone = pack.defaultFor(context);
                } else {
                    zone = pack.findZone(current.zone.name);
                    if (zone != null && !zone.appliesIn(context)) zone = null;
                }
            }
            current = (pack != null && zone != null && pack.enabled) ? new Match(pack, zone) : null;
        }
    }

    public void tick(MinecraftClient client) {
        WorldContext ctx = WorldContext.current(client);
        if (!Objects.equals(ctx, context)) {
            context = ctx;
            if (current != null) {
                Match old = current;
                current = null;
                ticksOutside = 0;
                fireZoneChanged(old, null, ctx);
            }
            for (Listener l : listeners) l.onContextChanged(ctx);
            tickCounter = CHECK_INTERVAL_TICKS;
        }
        if (ctx == null || client.player == null) return;

        if (++tickCounter < CHECK_INTERVAL_TICKS) return;
        tickCounter = 0;

        BlockPos pos = client.player.getBlockPos();
        Match best = findBest(ctx, pos.getX(), pos.getY(), pos.getZ());

        if (best != null) {
            ticksOutside = 0;
            if (current == null || !sameZone(current, best)) {
                Match old = current;
                current = best;
                fireZoneChanged(old, best, ctx);
            }
        } else if (current != null) {
            ticksOutside += CHECK_INTERVAL_TICKS;
            if (ticksOutside >= EXIT_GRACE_TICKS) {
                Match old = current;
                current = null;
                ticksOutside = 0;
                fireZoneChanged(old, null, ctx);
            }
        }
    }

    /** 실제 구역만 찾는다 (기본 음악 제외). */
    public Match findBestZoneOnly(WorldContext ctx, int x, int y, int z) {
        return find(ctx, x, y, z, false);
    }

    /** 구역이 없으면 기본 음악이 있는 첫 팩의 가상 구역을 돌려준다. */
    public Match findBest(WorldContext ctx, int x, int y, int z) {
        return find(ctx, x, y, z, true);
    }

    private Match find(WorldContext ctx, int x, int y, int z, boolean allowDefault) {
        Match best = null;
        long bestVolume = Long.MAX_VALUE;
        List<ZonePack> active = packs.activeFor(ctx);
        for (ZonePack pack : active) {
            for (Zone zone : pack.zones) {
                if (!zone.appliesIn(ctx) || !zone.contains(x, y, z)) continue;
                long vol = zone.blockCount();
                if (best == null
                        || zone.priority > best.zone.priority
                        || (zone.priority == best.zone.priority && vol < bestVolume)) {
                    best = new Match(pack, zone);
                    bestVolume = vol;
                }
            }
        }
        if (best == null && allowDefault) {
            for (ZonePack pack : active) {
                Zone d = pack.defaultFor(ctx);
                if (d != null) return new Match(pack, d);
            }
        }
        return best;
    }

    private static boolean sameZone(Match a, Match b) {
        return a.pack == b.pack && a.zone == b.zone;
    }

    private void fireZoneChanged(Match from, Match to, WorldContext ctx) {
        for (Listener l : listeners) l.onZoneChanged(from, to, ctx);
    }
}
