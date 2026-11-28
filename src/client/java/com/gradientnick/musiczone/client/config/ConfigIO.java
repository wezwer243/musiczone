package com.gradientnick.musiczone.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 데이터 폴더 .minecraft/zonemusic/ 구조와 settings.json 읽기·쓰기.
 * settings.json, packs/, titles.json, export/, import/, music/ 이 모두 이 폴더 하나에 있다.
 * 1.6.1 전에는 음악만 여기 있고 나머지는 config/zonemusic/ 에 있었으므로 처음 실행 때 옮긴다({@link #migrateLegacy}).
 */
public final class ConfigIO {
    private static final Logger LOGGER = LoggerFactory.getLogger("ZoneMusic");
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static boolean migrated;

    private ConfigIO() {}

    public static Path rootDir() {
        return FabricLoader.getInstance().getGameDir().resolve("zonemusic");
    }

    /** 1.6.1 전의 설정 폴더 (config/zonemusic). */
    private static Path legacyDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("zonemusic");
    }

    public static Path packsDir() {
        return rootDir().resolve("packs");
    }

    /** 음악 파일 폴더 (.minecraft/zonemusic/music). 하위 폴더 허용. */
    public static Path musicDir() {
        return rootDir().resolve("music");
    }

    public static Path settingsFile() {
        return rootDir().resolve("settings.json");
    }

    /**
     * 옛 config/zonemusic/ 의 내용을 .minecraft/zonemusic/ 으로 옮긴다. 새 쪽에 같은 이름이 이미 있으면 그 파일은 옛 자리에 남긴다.
     * 다 옮겨 비면 옛 폴더를 지운다.
     */
    private static void migrateLegacy() {
        if (migrated) return;
        migrated = true;
        Path old = legacyDir();
        if (!Files.isDirectory(old)) return;
        try {
            Files.createDirectories(rootDir());
            int[] counts = new int[2]; // 옮김, 남김
            mergeMove(old, rootDir(), counts);
            deleteEmptyDirs(old);
            LOGGER.info("설정 폴더 이동 {} → {} (옮김 {}, 이미 있어 남김 {})", old, rootDir(), counts[0], counts[1]);
        } catch (IOException e) {
            LOGGER.error("옛 설정 폴더를 옮기지 못했습니다: {}", old, e);
        }
    }

    private static void mergeMove(Path src, Path dst, int[] counts) throws IOException {
        if (Files.isDirectory(src)) {
            if (!Files.exists(dst)) {
                Files.move(src, dst);
                counts[0]++;
                return;
            }
            if (!Files.isDirectory(dst)) {
                counts[1]++;
                return;
            }
            try (var children = Files.list(src)) {
                for (Path child : children.toList()) mergeMove(child, dst.resolve(child.getFileName().toString()), counts);
            }
        } else if (Files.exists(dst)) {
            counts[1]++;
        } else {
            Files.move(src, dst);
            counts[0]++;
        }
    }

    /** 빈 폴더만 지운다 (남은 파일이 있으면 그대로). */
    private static boolean deleteEmptyDirs(Path dir) throws IOException {
        boolean empty = true;
        try (var children = Files.list(dir)) {
            for (Path child : children.toList()) {
                if (!(Files.isDirectory(child) && deleteEmptyDirs(child))) empty = false;
            }
        }
        if (empty) Files.delete(dir);
        return empty;
    }

    public static void ensureDirs() {
        migrateLegacy();
        try {
            Files.createDirectories(packsDir());
            Files.createDirectories(musicDir());
        } catch (IOException e) {
            LOGGER.error("설정 폴더를 만들 수 없습니다: {}", rootDir(), e);
        }
    }

    public static Settings loadSettings() {
        ensureDirs();
        Path file = settingsFile();
        Settings settings = null;
        if (Files.exists(file)) {
            try {
                String json = Files.readString(file, StandardCharsets.UTF_8);
                settings = GSON.fromJson(json, Settings.class);
            } catch (IOException | JsonParseException e) {
                LOGGER.error("settings.json 읽기 실패, 기본값 사용", e);
            }
        }
        if (settings == null) {
            settings = new Settings();
            saveSettings(settings);
        }
        settings.sanitize();
        return settings;
    }

    public static void saveSettings(Settings settings) {
        ensureDirs();
        try {
            Files.writeString(settingsFile(), GSON.toJson(settings), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("settings.json 저장 실패", e);
        }
    }
}
