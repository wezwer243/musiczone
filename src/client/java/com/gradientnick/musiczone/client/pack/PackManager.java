package com.gradientnick.musiczone.client.pack;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.world.WorldContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** zonemusic/packs/*.json 로드·저장·조회. 메인(렌더) 스레드에서만 사용. */
public final class PackManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("ZoneMusic");

    private final List<ZonePack> packs = new ArrayList<>();
    private final List<String> lastLoadErrors = new ArrayList<>();

    /** 디스크에서 모든 팩을 다시 읽는다. 실패한 파일은 건너뛰고 오류 목록에 남긴다. */
    public void reload() {
        packs.clear();
        lastLoadErrors.clear();
        ConfigIO.ensureDirs();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(ConfigIO.packsDir(), "*.json")) {
            for (Path file : stream) {
                try {
                    String json = Files.readString(file, StandardCharsets.UTF_8);
                    ZonePack pack = PackCodec.fromJson(json);
                    pack.file = file;
                    packs.add(pack);
                } catch (IOException | PackCodec.InvalidPackException e) {
                    String msg = file.getFileName() + ": " + e.getMessage();
                    lastLoadErrors.add(msg);
                    LOGGER.warn("팩 로드 실패 {}", msg);
                }
            }
        } catch (IOException e) {
            LOGGER.error("팩 폴더를 읽을 수 없습니다", e);
            lastLoadErrors.add(Lang.t("pack.err.folder", e.getMessage()));
        }
        packs.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        LOGGER.info("팩 {}개 로드", packs.size());
    }

    public List<ZonePack> all() {
        return Collections.unmodifiableList(packs);
    }

    public List<String> lastLoadErrors() {
        return Collections.unmodifiableList(lastLoadErrors);
    }

    public ZonePack get(String name) {
        for (ZonePack p : packs) {
            if (p.name.equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    /** 현재 서버·월드에 적용되고 켜져 있는 팩. */
    public List<ZonePack> activeFor(WorldContext ctx) {
        List<ZonePack> out = new ArrayList<>();
        for (ZonePack p : packs) {
            if (p.enabled && p.matches(ctx)) out.add(p);
        }
        return out;
    }

    public ZonePack create(String name, WorldContext ctx) throws IOException, PackCodec.InvalidPackException {
        if (get(name) != null) throw new IOException(Lang.t("pack.err.exists", name));
        ZonePack pack = new ZonePack();
        pack.name = name;
        pack.targetTo(ctx);
        List<String> problems = PackCodec.validate(pack);
        if (!problems.isEmpty()) throw new PackCodec.InvalidPackException(problems);
        pack.file = uniqueFile(name);
        save(pack);
        packs.add(pack);
        packs.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return pack;
    }

    /** 외부에서 만든 팩(가져오기)을 등록·저장. 이름이 겹치면 실패. */
    public void add(ZonePack pack) throws IOException {
        if (get(pack.name) != null) throw new IOException(Lang.t("pack.err.exists", pack.name));
        pack.file = uniqueFile(pack.name);
        save(pack);
        packs.add(pack);
        packs.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
    }

    public void save(ZonePack pack) throws IOException {
        if (pack.file == null) pack.file = uniqueFile(pack.name);
        ConfigIO.ensureDirs();
        Files.writeString(pack.file, PackCodec.toJson(pack), StandardCharsets.UTF_8);
    }

    /** 겹치지 않는 팩 이름: base, base (2), base (3)… */
    public String uniqueName(String base) {
        String b = base == null || base.isBlank() ? "pack" : base.trim();
        if (b.length() > PackCodec.MAX_NAME_LENGTH - 5) b = b.substring(0, PackCodec.MAX_NAME_LENGTH - 5);
        if (get(b) == null) return b;
        for (int i = 2; ; i++) {
            String candidate = b + " (" + i + ")";
            if (get(candidate) == null) return candidate;
        }
    }

    /** 이름을 바꾸고 파일도 새 이름으로 옮긴다. */
    public void rename(ZonePack pack, String newName) throws IOException {
        String name = newName == null ? "" : newName.trim();
        if (name.isEmpty()) throw new IOException(Lang.t("arg.name_empty"));
        if (name.length() > PackCodec.MAX_NAME_LENGTH) throw new IOException(Lang.t("pack.err.name_long_short"));
        if (name.equals(pack.name)) return;
        ZonePack other = get(name);
        if (other != null && other != pack) throw new IOException(Lang.t("pack.err.exists", name));
        Path oldFile = pack.file;
        String oldName = pack.name;
        pack.name = name;
        pack.file = uniqueFile(name);
        try {
            save(pack);
        } catch (IOException e) {
            pack.name = oldName;
            pack.file = oldFile;
            throw e;
        }
        if (oldFile != null && !oldFile.equals(pack.file)) Files.deleteIfExists(oldFile);
        packs.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
    }

    public void delete(ZonePack pack) throws IOException {
        if (pack.file != null) Files.deleteIfExists(pack.file);
        packs.remove(pack);
    }

    private Path uniqueFile(String name) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9가-힣_-]+", "_");
        if (base.isBlank() || base.equals("_")) base = "pack";
        Path dir = ConfigIO.packsDir();
        Path candidate = dir.resolve(base + ".json");
        int i = 2;
        while (Files.exists(candidate)) {
            candidate = dir.resolve(base + "_" + i++ + ".json");
        }
        return candidate;
    }
}
