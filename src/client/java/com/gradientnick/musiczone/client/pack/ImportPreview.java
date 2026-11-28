package com.gradientnick.musiczone.client.pack;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.world.WorldContext;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** 가져오기 1단계: 검증을 통과한 팩의 요약. confirm 전까지 들고 있다가 등록한다. */
public final class ImportPreview {
    public final ZonePack pack;
    public final long createdAt = System.currentTimeMillis();

    public ImportPreview(ZonePack pack) {
        this.pack = pack;
    }

    /** 채팅에 보여줄 줄 목록. */
    public List<String> summarize(WorldContext ctx, PackManager packs) {
        List<String> lines = new ArrayList<>();
        int tracks = 0, local = 0, https = 0, youtube = 0, missingLocal = 0;
        for (Zone z : pack.zones) {
            for (String raw : z.tracks) {
                tracks++;
                String t = TrackSpec.stripFragment(raw);
                if (t.startsWith(PackCodec.LOCAL_PREFIX)) {
                    local++;
                    String rel = PackCodec.normalizeLocalPath(t.substring(PackCodec.LOCAL_PREFIX.length()));
                    if (!Files.isRegularFile(ConfigIO.musicDir().resolve(rel))) missingLocal++;
                } else if (PackCodec.isYoutube(t)) {
                    youtube++;
                } else {
                    https++;
                }
            }
        }
        lines.add(Lang.t("preview.pack", pack.name) + (pack.author.isBlank() ? "" : " by " + pack.author));
        lines.add(Lang.t("preview.target", pack.describeTarget())
                + (ctx == null ? "" : "  " + Lang.t(pack.matches(ctx) ? "preview.target_match" : "preview.target_differ")));
        int defaults = pack.defaultTrackCount();
        lines.add(Lang.t("preview.counts", pack.zones.size(), pack.worldCount(), tracks, local, https, youtube)
                + (defaults > 0 ? ", " + Lang.t("preview.defaults", defaults) : ""));
        for (Zone z : pack.zones) {
            boolean here = ctx != null && z.appliesIn(ctx);
            lines.add("  - " + z.name + " " + z.describeBounds() + " " + Lang.t("preview.zone_tracks", z.tracks.size()) + "  · "
                    + z.describeWorld() + (here ? " " + Lang.t("preview.this_world") : ""));
        }
        if (missingLocal > 0) {
            lines.add("§e" + Lang.t("preview.missing_local", missingLocal));
        }
        if (packs.get(pack.name) != null) {
            lines.add("§e" + Lang.t("preview.renamed", uniqueName(packs)));
        }
        return lines;
    }

    public String uniqueName(PackManager packs) {
        String base = pack.name;
        if (packs.get(base) == null) return base;
        for (int i = 2; ; i++) {
            String candidate = base + " (" + i + ")";
            if (packs.get(candidate) == null) return candidate;
        }
    }
}
