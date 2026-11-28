package com.gradientnick.musiczone.client.zone;

import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.pack.Zone;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * 구역 경계선 표시. 지팡이가 켜져 있거나 /zm show 가 켜져 있을 때
 * 현재 팩의 구역(반경 RANGE 블록 안)을 선으로 그린다.
 *  - 하늘색: 현재 팩의 구역
 *  - 초록색: 지금 들어가 있는 구역
 *  - 노란색: pos1·pos2 선택 상자 (한 점만 있으면 그 블록 하나)
 */
public final class ZoneRenderer {
    private static final int RANGE = 160;

    private final ZoneMusicClient mod;

    public ZoneRenderer(ZoneMusicClient mod) {
        this.mod = mod;
    }

    public void register() {
        WorldRenderEvents.AFTER_TRANSLUCENT.register(this::render);
    }

    private void render(WorldRenderContext ctx) {
        if (!mod.settings().showZones && !mod.settings().wandEnabled) return;
        MatrixStack matrices = ctx.matrixStack();
        if (matrices == null || ctx.consumers() == null) return;

        Vec3d cam = ctx.camera().getPos();
        BlockPos camBlock = BlockPos.ofFloored(cam);
        WorldContext wc = mod.tracker().context();
        ZoneTracker.Match current = mod.tracker().current();
        ZonePack pack = mod.activePack();

        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer lines = ctx.consumers().getBuffer(RenderLayer.getLines());

        if (pack != null && (wc == null || pack.matches(wc))) {
            for (Zone z : pack.zones) {
                if (wc != null && !z.appliesIn(wc)) continue; // 다른 채널·차원의 구역
                if (z.distanceTo(camBlock.getX(), camBlock.getY(), camBlock.getZ()) > RANGE) continue;
                boolean inside = current != null && current.zone() == z;
                float r = inside ? 0.35f : 0.35f;
                float g = inside ? 0.95f : 0.80f;
                float b = inside ? 0.45f : 0.95f;
                drawZone(matrices, lines, z.min, z.max, r, g, b, 1f);
            }
        }

        if (mod.pos1 != null || mod.pos2 != null) {
            BlockPos a = mod.pos1 != null ? mod.pos1 : mod.pos2;
            BlockPos b = mod.pos2 != null ? mod.pos2 : mod.pos1;
            int[] min = {Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())};
            int[] max = {Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())};
            drawZone(matrices, lines, min, max, 1f, 0.9f, 0.3f, 1f);
        }

        matrices.pop();
    }

    /** 블록 좌표 min·max(양쪽 포함)를 감싸는 상자. 살짝 키워 블록 면과 겹치지 않게. */
    private static void drawZone(MatrixStack matrices, VertexConsumer lines, int[] min, int[] max,
                                 float r, float g, float b, float a) {
        double e = 0.004;
        VertexRendering.drawBox(matrices, lines,
                min[0] - e, min[1] - e, min[2] - e,
                max[0] + 1 + e, max[1] + 1 + e, max[2] + 1 + e,
                r, g, b, a);
    }
}
