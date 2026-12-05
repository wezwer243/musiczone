package com.gradientnick.musiczone.client.zone;

import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.pack.Zone;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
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
    /** 선 굵기. 1.21.11 부터 정점마다 넣는다(그 전에는 렌더 레이어가 정함). */
    private static final float LINE_WIDTH = 2.5f;

    private final ZoneMusicClient mod;

    public ZoneRenderer(ZoneMusicClient mod) {
        this.mod = mod;
    }

    public void register() {
        //? if >=1.21.10 {
        /*// 1.21.9 의 Fabric API 에는 월드 렌더 이벤트가 없다(1.21.10 에 새 패키지로 돌아옴) → 경계선만 끈다
        try {
            NewEvents.register(this);
        } catch (LinkageError e) {
            ZoneMusicClient.LOGGER.warn("이 버전의 Fabric API 에는 월드 렌더 이벤트가 없어 구역 경계선을 그리지 않습니다");
        }
        *///?} else {
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
            if (ctx.matrixStack() == null || ctx.consumers() == null) return;
            render(ctx.matrixStack(), ctx.consumers(), ctx.camera().getPos());
        });
        //?}
    }

    //? if >=1.21.10 {
    /*// 새 이벤트 클래스를 쓰는 코드는 여기에만 둔다(없는 버전에서 ZoneRenderer 자체가 깨지지 않게)
    private static final class NewEvents {
        static void register(ZoneRenderer renderer) {
            net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_TRANSLUCENT.register(ctx -> {
                if (ctx.matrices() == null || ctx.consumers() == null) return;
                renderer.render(ctx.matrices(), ctx.consumers(),
                        net.minecraft.client.MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos());
            });
        }
    }
    *///?}

    private void render(MatrixStack matrices, VertexConsumerProvider consumers, Vec3d cam) {
        if (!mod.settings().showZones && !mod.settings().wandEnabled) return;

        BlockPos camBlock = BlockPos.ofFloored(cam);
        WorldContext wc = mod.tracker().context();
        ZoneTracker.Match current = mod.tracker().current();
        ZonePack pack = mod.activePack();

        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        //? if >=1.21.11 {
        /*VertexConsumer lines = consumers.getBuffer(net.minecraft.client.render.RenderLayers.lines());
        *///?} else {
        VertexConsumer lines = consumers.getBuffer(net.minecraft.client.render.RenderLayer.getLines());
        //?}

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
        float e = 0.004f;
        drawBox(matrices.peek(), lines,
                min[0] - e, min[1] - e, min[2] - e,
                max[0] + 1 + e, max[1] + 1 + e, max[2] + 1 + e,
                r, g, b, a);
    }

    /**
     * 상자의 12변을 선으로 그린다. 바닐라의 상자 그리기는 버전마다 자리·모양이 달라서
     * (WorldRenderer.drawBox → VertexRendering.drawBox → 1.21.11 에서 삭제) 직접 그린다.
     */
    private static void drawBox(MatrixStack.Entry entry, VertexConsumer lines,
                                float x1, float y1, float z1, float x2, float y2, float z2,
                                float r, float g, float b, float a) {
        // x 방향 4변
        line(entry, lines, x1, y1, z1, x2, y1, z1, r, g, b, a);
        line(entry, lines, x1, y2, z1, x2, y2, z1, r, g, b, a);
        line(entry, lines, x1, y1, z2, x2, y1, z2, r, g, b, a);
        line(entry, lines, x1, y2, z2, x2, y2, z2, r, g, b, a);
        // y 방향 4변
        line(entry, lines, x1, y1, z1, x1, y2, z1, r, g, b, a);
        line(entry, lines, x2, y1, z1, x2, y2, z1, r, g, b, a);
        line(entry, lines, x1, y1, z2, x1, y2, z2, r, g, b, a);
        line(entry, lines, x2, y1, z2, x2, y2, z2, r, g, b, a);
        // z 방향 4변
        line(entry, lines, x1, y1, z1, x1, y1, z2, r, g, b, a);
        line(entry, lines, x2, y1, z1, x2, y1, z2, r, g, b, a);
        line(entry, lines, x1, y2, z1, x1, y2, z2, r, g, b, a);
        line(entry, lines, x2, y2, z1, x2, y2, z2, r, g, b, a);
    }

    /** 축에 나란한 선 하나. 선 렌더 레이어는 정점마다 선 방향(normal)이 필요하다. */
    private static void line(MatrixStack.Entry entry, VertexConsumer lines,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float r, float g, float b, float a) {
        float nx = Math.signum(x2 - x1), ny = Math.signum(y2 - y1), nz = Math.signum(z2 - z1);
        //? if >=1.21.11 {
        /*lines.vertex(entry, x1, y1, z1).color(r, g, b, a).normal(entry, nx, ny, nz).lineWidth(LINE_WIDTH);
        lines.vertex(entry, x2, y2, z2).color(r, g, b, a).normal(entry, nx, ny, nz).lineWidth(LINE_WIDTH);
        *///?} else {
        lines.vertex(entry, x1, y1, z1).color(r, g, b, a).normal(entry, nx, ny, nz);
        lines.vertex(entry, x2, y2, z2).color(r, g, b, a).normal(entry, nx, ny, nz);
        //?}
    }
}
