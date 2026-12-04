package com.gradientnick.musiczone.client.pack;

import com.gradientnick.musiczone.client.Lang;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** 팩 JSON 직렬화·검증, 클립보드 문자열(ZM1:...) 변환. */
public final class PackCodec {
    public static final String CLIPBOARD_PREFIX = "ZM1:";
    public static final int MAX_JSON_BYTES = 512 * 1024;
    public static final int MAX_ZONES = 500;
    public static final int MAX_TRACKS_PER_ZONE = 50;
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_SOURCE_LENGTH = 1024;
    public static final String LOCAL_PREFIX = "local:";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private PackCodec() {}

    public static final class InvalidPackException extends Exception {
        public final List<String> problems;

        public InvalidPackException(List<String> problems) {
            super(String.join("; ", problems));
            this.problems = problems;
        }
    }

    public static String toJson(ZonePack pack) {
        return GSON.toJson(pack);
    }

    /** JSON → 팩. 형식·내용 검증을 통과하지 못하면 예외. */
    public static ZonePack fromJson(String json) throws InvalidPackException {
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) {
            throw new InvalidPackException(List.of(Lang.t("pack.err.too_big", MAX_JSON_BYTES / 1024)));
        }
        ZonePack pack;
        try {
            pack = GSON.fromJson(json, ZonePack.class);
        } catch (JsonParseException e) {
            throw new InvalidPackException(List.of(Lang.t("pack.err.json", e.getMessage())));
        }
        if (pack == null) throw new InvalidPackException(List.of(Lang.t("pack.err.empty")));
        // 1(옛 형식)·2 만 받는다. normalize 가 1 이하를 2 로 올리므로 그 전에 검사
        if (pack.formatVersion < 1 || pack.formatVersion > ZonePack.CURRENT_FORMAT) {
            throw new InvalidPackException(List.of(Lang.t("pack.err.format", pack.formatVersion)));
        }
        pack.normalize();
        List<String> problems = validate(pack);
        if (!problems.isEmpty()) throw new InvalidPackException(problems);
        return pack;
    }

    public static List<String> validate(ZonePack pack) {
        List<String> problems = new ArrayList<>();
        if (pack.formatVersion != ZonePack.CURRENT_FORMAT) {
            problems.add(Lang.t("pack.err.format", pack.formatVersion));
            return problems;
        }
        if (pack.name.isBlank()) problems.add(Lang.t("pack.err.name_empty"));
        if (pack.name.length() > MAX_NAME_LENGTH) problems.add(Lang.t("pack.err.name_long"));
        if (pack.zones.size() > MAX_ZONES) problems.add(Lang.t("pack.err.too_many_zones", MAX_ZONES));
        if (pack.defaults.size() > MAX_ZONES) problems.add(Lang.t("pack.err.too_many_defaults"));
        for (Zone d : pack.defaults) {
            if (d.tracks.size() > MAX_TRACKS_PER_ZONE) problems.add(Lang.t("pack.err.default_tracks"));
            for (String track : d.tracks) {
                String problem = validateSource(track);
                if (problem != null) problems.add(Lang.t("pack.err.default_prefix", problem));
            }
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Zone zone : pack.zones) {
            String prefix = Lang.t("pack.err.zone_prefix", zone.name) + " ";
            // 명령어는 이름(대소문자 무시)으로 구역을 찾으므로 겹치면 뒤쪽 구역을 다룰 수 없다
            if (!zone.name.isBlank() && !seen.add(zone.name.toLowerCase(java.util.Locale.ROOT))) {
                problems.add(prefix + Lang.t("pack.err.zone_duplicate"));
            }
            if (zone.name.isBlank()) problems.add(Lang.t("pack.err.zone_unnamed"));
            if (zone.name.length() > MAX_NAME_LENGTH) problems.add(prefix + Lang.t("pack.err.name_long_short"));
            if (zone.tracks.size() > MAX_TRACKS_PER_ZONE) problems.add(prefix + Lang.t("pack.err.too_many_tracks"));
            for (String track : zone.tracks) {
                String problem = validateSource(track);
                if (problem != null) problems.add(prefix + problem);
            }
        }
        return problems;
    }

    /** 음원 문자열(구간 표기 포함 가능)이 허용 규칙에 맞으면 null, 아니면 이유. */
    public static String validateSource(String raw) {
        if (raw == null || raw.isBlank()) return Lang.t("source.empty");
        if (raw.length() > MAX_SOURCE_LENGTH) return Lang.t("source.too_long");
        TrackSpec spec = TrackSpec.parse(raw);
        String segmentProblem = spec.validate();
        if (segmentProblem != null) return segmentProblem;
        String source = spec.source();
        if (source.isBlank()) return Lang.t("source.empty");
        if (source.startsWith(LOCAL_PREFIX)) {
            String file = normalizeLocalPath(source.substring(LOCAL_PREFIX.length()));
            if (file.isBlank()) return Lang.t("source.no_file");
            if (file.startsWith("/") || file.contains(":")) {
                return Lang.t("source.relative", file);
            }
            for (String segment : file.split("/")) {
                if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                    return Lang.t("source.dotdot", file);
                }
            }
            return null;
        }
        URI uri;
        try {
            uri = new URI(source);
        } catch (URISyntaxException e) {
            return Lang.t("source.bad_link", source);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https")) return Lang.t("source.https_only", source);
        if (uri.getHost() == null || uri.getHost().isBlank()) return Lang.t("source.no_host", source);
        return null;
    }

    /** 사용자 입력 → 저장 형식. 접두어 없는 파일명은 local: 로, local: 경로는 슬래시 통일, 링크는 그대로. */
    public static String normalizeSourceInput(String raw) {
        String source = raw == null ? "" : raw.trim();
        if (source.startsWith(LOCAL_PREFIX)) {
            return LOCAL_PREFIX + normalizeLocalPath(source.substring(LOCAL_PREFIX.length()));
        }
        if (!source.contains("://")) {
            return LOCAL_PREFIX + normalizeLocalPath(source);
        }
        return source;
    }

    /** 역슬래시를 슬래시로 통일하고 앞뒤 공백을 제거. OS에 관계없이 같은 문자열이 되도록. */
    public static String normalizeLocalPath(String path) {
        return path == null ? "" : path.trim().replace('\\', '/');
    }

    /** 유튜브 재생목록 링크(list= 파라미터 또는 /playlist 경로). */
    public static boolean isYoutubePlaylist(String source) {
        if (!isYoutube(source)) return false;
        try {
            URI uri = new URI(TrackSpec.stripFragment(source));
            String query = uri.getQuery() == null ? "" : uri.getQuery();
            String path = uri.getPath() == null ? "" : uri.getPath();
            return query.matches("(^|.*&)list=[^&]+.*") || path.startsWith("/playlist");
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public static boolean isYoutube(String source) {
        try {
            URI uri = new URI(TrackSpec.stripFragment(source));
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            return host.equals("youtube.com") || host.endsWith(".youtube.com")
                    || host.equals("youtu.be") || host.equals("music.youtube.com");
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public static String toClipboardString(ZonePack pack) {
        byte[] json = toJson(pack).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflate = new DeflaterOutputStream(out, new Deflater(Deflater.BEST_COMPRESSION))) {
            deflate.write(json);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return CLIPBOARD_PREFIX + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    public static ZonePack fromClipboardString(String text) throws InvalidPackException {
        String trimmed = text == null ? "" : text.trim();
        if (!trimmed.startsWith(CLIPBOARD_PREFIX)) {
            throw new InvalidPackException(List.of(Lang.t("pack.err.no_prefix", CLIPBOARD_PREFIX)));
        }
        byte[] compressed;
        try {
            compressed = Base64.getDecoder().decode(trimmed.substring(CLIPBOARD_PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new InvalidPackException(List.of(Lang.t("pack.err.base64")));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InflaterInputStream inflate = new InflaterInputStream(new java.io.ByteArrayInputStream(compressed), new Inflater())) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = inflate.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_JSON_BYTES) {
                    throw new InvalidPackException(List.of(Lang.t("pack.err.data_big")));
                }
            }
        } catch (IOException e) {
            throw new InvalidPackException(List.of(Lang.t("pack.err.inflate", e.getMessage())));
        }
        return fromJson(out.toString(StandardCharsets.UTF_8));
    }
}
