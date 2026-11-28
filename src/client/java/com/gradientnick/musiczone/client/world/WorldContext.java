package com.gradientnick.musiczone.client.world;

import com.gradientnick.musiczone.client.mixin.BiomeAccessAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.server.integrated.IntegratedServer;

import java.util.Locale;

/**
 * 현재 플레이어가 있는 곳의 식별자.
 * server: 멀티플레이는 접속 주소(소문자, 기본 포트 제거), 싱글플레이는 "local:&lt;세이브 이름&gt;".
 * world: 차원 ID (예: minecraft:overworld).
 * seed: 서버가 보낸 해시 시드(16자리 hex). 프록시 뒤의 하위 서버·Multiverse 월드를 구분하는 데 쓴다.
 * 네더·엔드는 오버월드와 같은 시드이므로 차원 ID 와 함께 써야 한다.
 */
public record WorldContext(String server, String world, String seed) {
    public static final String LOCAL_PREFIX = "local:";
    public static final String UNKNOWN_SEED = "0000000000000000";

    /** 월드에 들어와 있지 않으면 null. */
    public static WorldContext current(MinecraftClient client) {
        if (client == null || client.world == null) return null;
        String world = client.world.getRegistryKey().getValue().toString();
        String server;
        if (client.isInSingleplayer()) {
            IntegratedServer integrated = client.getServer();
            String levelName = integrated != null ? integrated.getSaveProperties().getLevelName() : "unknown";
            server = LOCAL_PREFIX + levelName;
        } else {
            ServerInfo info = client.getCurrentServerEntry();
            server = info != null ? normalizeAddress(info.address) : "unknown";
        }
        return new WorldContext(server, world, seedOf(client.world));
    }

    /** ClientWorld 가 BiomeAccess 에 넣어 둔 해시 시드를 16자리 hex 로. 못 읽으면 UNKNOWN_SEED. */
    public static String seedOf(ClientWorld world) {
        if (world == null) return UNKNOWN_SEED;
        try {
            long seed = ((BiomeAccessAccessor) world.getBiomeAccess()).zonemusic$seed();
            return formatSeed(seed);
        } catch (Throwable t) {
            return UNKNOWN_SEED;
        }
    }

    public static String formatSeed(long seed) {
        return String.format(Locale.ROOT, "%016x", seed);
    }

    /** 사용자가 입력한 시드 문자열 정리. 16자리 hex 가 아니면 null. */
    public static String normalizeSeed(String value) {
        if (value == null) return null;
        String s = value.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("0x")) s = s.substring(2);
        if (!s.matches("[0-9a-f]{1,16}")) return null;
        return "0".repeat(16 - s.length()) + s;
    }

    public static String normalizeAddress(String address) {
        if (address == null) return "unknown";
        String a = address.trim().toLowerCase(Locale.ROOT);
        if (a.endsWith(":25565")) a = a.substring(0, a.length() - ":25565".length());
        return a;
    }

    public boolean isSingleplayer() {
        return server.startsWith(LOCAL_PREFIX);
    }

    @Override
    public String toString() {
        return server + " / " + world + " / " + seed;
    }
}
