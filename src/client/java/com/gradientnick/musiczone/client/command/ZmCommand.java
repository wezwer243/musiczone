package com.gradientnick.musiczone.client.command;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.audio.SinePcmSource;
import com.gradientnick.musiczone.client.audio.ZoneSoundInstance;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.config.Settings;
import com.gradientnick.musiczone.client.gui.ZoneMusicScreen;
import com.gradientnick.musiczone.client.pack.ImportPreview;
import com.gradientnick.musiczone.client.pack.PackCodec;
import com.gradientnick.musiczone.client.audio.MusicController;
import com.gradientnick.musiczone.client.pack.TrackSpec;
import com.gradientnick.musiczone.client.pack.Zone;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.gradientnick.musiczone.client.world.WorldContext;
import com.gradientnick.musiczone.client.zone.ZoneTracker;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/**
 * /zm — Fabric 클라이언트 명령어. 서버로 전송되지 않는다.
 * 구역·트랙 명령은 "현재 팩"({@link ZoneMusicClient#activePack()})을 대상으로 하므로 팩 이름을 매번 치지 않는다.
 *
 * <pre>
 * /zm                              상태
 * /zm pos1 | pos2 [x y z]          구역 모서리 찍기 (좌표 생략 시 서 있는 위치, ~ 상대 좌표 가능)
 * /zm create &lt;구역&gt; [우선순위]       현재 팩에 구역 생성 (팩이 없으면 자동 생성)
 * /zm add &lt;음원&gt;                    서 있는 구역에 트랙 추가
 * /zm add &lt;구역&gt; &lt;음원&gt;              지정 구역에 트랙 추가
 * /zm remove &lt;구역&gt; [번호]           구역 삭제 / 번호를 주면 그 트랙만 삭제
 * /zm list                         현재 팩의 구역·트랙
 * /zm mode &lt;구역&gt; loop|shuffle|once
 * /zm priority &lt;구역&gt; &lt;n&gt;
 * /zm here | now | skip | stop | reload
 * /zm pack list|use|create|delete|enable|disable|server|world|seed
 * /zm set ...                      설정
 * /zm debug world|sine|stop
 * </pre>
 */
public final class ZmCommand {
    private static ZoneSoundInstance debugSine;

    private ZmCommand() {}

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, ZoneMusicClient mod) {
        dispatcher.register(literal("zm")
                .executes(ctx -> status(ctx, mod))
                .then(literal("status").executes(ctx -> status(ctx, mod)))
                .then(literal("help").executes(ctx -> help(ctx)))
                .then(literal("gui").executes(ctx -> {
                    MinecraftClient client = MinecraftClient.getInstance();
                    // 채팅 화면이 닫히는 시점 뒤에 열어야 하므로 다음 틱으로 미룬다
                    client.send(() -> client.setScreen(new ZoneMusicScreen(null)));
                    return 1;
                }))
                .then(literal("reload").executes(ctx -> reload(ctx, mod)))
                .then(literal("here").executes(ctx -> here(ctx, mod)))
                .then(literal("now").executes(ctx -> now(ctx, mod)))
                .then(literal("skip").executes(ctx -> skip(ctx, mod)))
                .then(literal("seek").then(argument("time", StringArgumentType.greedyString())
                        .executes(ctx -> seek(ctx, mod, StringArgumentType.getString(ctx, "time")))))
                .then(literal("stop").executes(ctx -> pause(ctx, mod, true)))
                .then(literal("pause").executes(ctx -> pause(ctx, mod, !mod.music().isPaused())))
                .then(literal("play").executes(ctx -> pause(ctx, mod, false)))
                .then(posNode("pos1", mod, 1))
                .then(posNode("pos2", mod, 2))
                .then(literal("wand")
                        .executes(ctx -> wand(ctx, mod, !mod.settings().wandEnabled))
                        .then(literal("on").executes(ctx -> wand(ctx, mod, true)))
                        .then(literal("off").executes(ctx -> wand(ctx, mod, false))))
                .then(literal("show")
                        .executes(ctx -> show(ctx, mod, !mod.settings().showZones))
                        .then(literal("on").executes(ctx -> show(ctx, mod, true)))
                        .then(literal("off").executes(ctx -> show(ctx, mod, false))))

                .then(literal("default")
                        .executes(ctx -> defaultList(ctx, mod))
                        .then(literal("list").executes(ctx -> defaultList(ctx, mod)))
                        .then(literal("add").then(argument("source", StringArgumentType.greedyString())
                                .executes(ctx -> defaultAdd(ctx, mod))))
                        .then(literal("remove").then(argument("index", IntegerArgumentType.integer(1))
                                .executes(ctx -> defaultRemove(ctx, mod))))
                        .then(literal("clear").executes(ctx -> defaultClear(ctx, mod)))
                        .then(literal("volume").then(argument("percent", IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> defaultVolume(ctx, mod))))
                        .then(literal("mode").then(argument("mode", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(
                                        List.of(Zone.MODE_LOOP, Zone.MODE_SHUFFLE, Zone.MODE_ONCE), b))
                                .executes(ctx -> defaultMode(ctx, mod)))))
                .then(literal("list").executes(ctx -> list(ctx, mod)))

                .then(literal("create").then(argument("zone", NameArgumentType.name())
                        .executes(ctx -> zoneCreate(ctx, mod, 0))
                        .then(argument("priority", IntegerArgumentType.integer())
                                .executes(ctx -> zoneCreate(ctx, mod, IntegerArgumentType.getInteger(ctx, "priority"))))))

                // 구역 이름 분기를 먼저 등록: 첫 단어가 구역 이름이면 그쪽, 아니면 전체를 음원으로
                .then(literal("add")
                        .then(argument("zone", NameArgumentType.zone())
                                .then(argument("source", StringArgumentType.greedyString())
                                        .executes(ctx -> trackAdd(ctx, mod, NameArgumentType.get(ctx, "zone")))))
                        .then(argument("source", StringArgumentType.greedyString())
                                .executes(ctx -> trackAdd(ctx, mod, null))))

                .then(literal("remove").then(argument("zone", NameArgumentType.zone())
                        .executes(ctx -> zoneRemove(ctx, mod))
                        .then(argument("index", IntegerArgumentType.integer(1))
                                .executes(ctx -> trackRemove(ctx, mod)))))

                .then(literal("mode").then(argument("zone", NameArgumentType.zone())
                        .then(argument("mode", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(
                                        List.of(Zone.MODE_LOOP, Zone.MODE_SHUFFLE, Zone.MODE_ONCE), b))
                                .executes(ctx -> zoneMode(ctx, mod)))))

                .then(literal("resize").then(argument("zone", NameArgumentType.zone())
                        .executes(ctx -> zoneResize(ctx, mod))))

                .then(literal("rename").then(argument("zone", NameArgumentType.zone())
                        .then(argument("name", NameArgumentType.name())
                                .executes(ctx -> zoneRename(ctx, mod)))))

                .then(literal("priority").then(argument("zone", NameArgumentType.zone())
                        .then(argument("priority", IntegerArgumentType.integer())
                                .executes(ctx -> zonePriority(ctx, mod)))))

                .then(literal("volume").then(argument("zone", NameArgumentType.zone())
                        .then(argument("percent", IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> zoneVolume(ctx, mod)))))

                .then(literal("export")
                        .executes(ctx -> exportClipboard(ctx, mod))
                        .then(literal("file").executes(ctx -> exportFile(ctx, mod))))
                .then(literal("import")
                        .executes(ctx -> importClipboard(ctx, mod))
                        .then(literal("confirm")
                                .executes(ctx -> importConfirm(ctx, mod, false))
                                .then(literal("here").executes(ctx -> importConfirm(ctx, mod, true))))
                        .then(literal("cancel").executes(ctx -> importCancel(ctx)))
                        .then(literal("file").then(argument("file", StringArgumentType.greedyString())
                                .executes(ctx -> importFile(ctx, mod)))))

                .then(literal("pack")
                        .executes(ctx -> packList(ctx, mod))
                        .then(literal("list").executes(ctx -> packList(ctx, mod)))
                        .then(literal("use").then(argument("pack", NameArgumentType.pack())
                                .executes(ctx -> packUse(ctx, mod))))
                        .then(literal("create").then(argument("pack", NameArgumentType.name())
                                .executes(ctx -> packCreate(ctx, mod))))
                        .then(literal("delete").then(argument("pack", NameArgumentType.pack())
                                .executes(ctx -> packDelete(ctx, mod))))
                        .then(literal("rename").then(argument("name", NameArgumentType.name())
                                .executes(ctx -> packRename(ctx, mod))))
                        .then(literal("enable").then(argument("pack", NameArgumentType.pack())
                                .executes(ctx -> packEnable(ctx, mod, true))))
                        .then(literal("disable").then(argument("pack", NameArgumentType.pack())
                                .executes(ctx -> packEnable(ctx, mod, false))))
                        .then(literal("server").then(argument("value", StringArgumentType.greedyString())
                                .executes(ctx -> packTarget(ctx, mod, true))))
                        .then(literal("world").then(argument("value", StringArgumentType.greedyString())
                                .executes(ctx -> packTarget(ctx, mod, false))))
                        .then(literal("seed").then(argument("value", StringArgumentType.greedyString())
                                .executes(ctx -> packSeed(ctx, mod)))))

                .then(literal("set")
                        .executes(ctx -> settingsShow(ctx, mod))
                        .then(literal("vanillamusic").then(argument("value", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(
                                        List.of(Settings.VANILLA_ON, Settings.VANILLA_ZONE, Settings.VANILLA_OFF), b))
                                .executes(ctx -> setVanillaMusic(ctx, mod))))
                        .then(literal("messages").then(argument("value", BoolArgumentType.bool())
                                .executes(ctx -> setBool(ctx, mod, "messages"))))
                        .then(literal("youtube").then(argument("value", BoolArgumentType.bool())
                                .executes(ctx -> setBool(ctx, mod, "youtube"))))
                        .then(literal("debug").then(argument("value", BoolArgumentType.bool())
                                .executes(ctx -> setBool(ctx, mod, "debug"))))
                        .then(literal("resume").then(argument("value", BoolArgumentType.bool())
                                .executes(ctx -> setBool(ctx, mod, "resume"))))
                        .then(literal("volume").then(argument("value", IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> setVolume(ctx, mod))))
                        .then(literal("fade").then(argument("value", IntegerArgumentType.integer(0, 10000))
                                .executes(ctx -> setFade(ctx, mod))))
                        .then(literal("exitdelay").then(argument("value", IntegerArgumentType.integer(0, 30000))
                                .executes(ctx -> {
                                    mod.settings().exitDelayMs = IntegerArgumentType.getInteger(ctx, "value");
                                    mod.saveSettings();
                                    ok(ctx, Lang.t("cmd.exitdelay", mod.settings().exitDelayMs));
                                    return 1;
                                })))
                        .then(literal("notice").then(argument("value", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(
                                        List.of(Settings.NOTICE_TOAST, Settings.NOTICE_CHAT, Settings.NOTICE_OFF), b))
                                .executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "value");
                                    if (!List.of(Settings.NOTICE_TOAST, Settings.NOTICE_CHAT, Settings.NOTICE_OFF).contains(v)) {
                                        return fail(ctx, Lang.t("cmd.value_one_of", "toast, chat, off"));
                                    }
                                    mod.settings().songNotice = v;
                                    mod.saveSettings();
                                    ok(ctx, Lang.t("cmd.notice", Lang.t(switch (v) {
                                        case Settings.NOTICE_CHAT -> "notice.chat";
                                        case Settings.NOTICE_OFF -> "common.off";
                                        default -> "notice.toast";
                                    })));
                                    return 1;
                                })))
                        .then(literal("miniplayer").then(argument("value", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(Settings.POSITIONS, b))
                                .executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "value");
                                    if (!Settings.POSITIONS.contains(v)) {
                                        return fail(ctx, Lang.t("cmd.value_one_of", "top_right, top_left, bottom_right, bottom_left"));
                                    }
                                    mod.settings().miniPlayerPos = v;
                                    mod.saveSettings();
                                    ok(ctx, Lang.t("cmd.miniplayer", Settings.positionName(v)));
                                    return 1;
                                })))
                        .then(literal("unfocused").then(argument("value", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(
                                        List.of(Settings.UNFOCUSED_PAUSE, Settings.UNFOCUSED_MUTE, Settings.UNFOCUSED_PLAY), b))
                                .executes(ctx -> setUnfocused(ctx, mod)))))

                .then(literal("debug")
                        .then(literal("world").executes(ctx -> debugWorld(ctx, mod)))
                        .then(literal("sine")
                                .executes(ctx -> debugSine(ctx, 3.0))
                                .then(argument("seconds", DoubleArgumentType.doubleArg(0.1, 600))
                                        .executes(ctx -> debugSine(ctx, DoubleArgumentType.getDouble(ctx, "seconds")))))
                        .then(literal("stop").executes(ctx -> debugStop(ctx)))));
    }

    // ---- 공통 ----

    private static void ok(CommandContext<FabricClientCommandSource> ctx, String msg) {
        ctx.getSource().sendFeedback(Text.literal(ZoneMusicClient.CHAT_PREFIX).formatted(Formatting.AQUA)
                .append(Text.literal(msg).formatted(Formatting.WHITE)));
    }

    private static void dim(CommandContext<FabricClientCommandSource> ctx, String msg) {
        ctx.getSource().sendFeedback(Text.literal("  " + msg).formatted(Formatting.GRAY));
    }

    private static int fail(CommandContext<FabricClientCommandSource> ctx, String msg) {
        ctx.getSource().sendError(Text.literal(ZoneMusicClient.CHAT_PREFIX + msg));
        return 0;
    }

    /** 현재 팩. 없으면 (createIfMissing 일 때) 현재 서버·월드용 팩을 자동 생성. */
    private static ZonePack activePack(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean createIfMissing) {
        ZonePack pack = mod.activePack();
        if (pack != null) return pack;
        if (!createIfMissing) {
            fail(ctx, Lang.t("cmd.no_pack"));
            return null;
        }
        try {
            pack = mod.createPackHere();
        } catch (IOException | PackCodec.InvalidPackException e) {
            fail(ctx, Lang.t("cmd.pack_auto_failed", e.getMessage()));
            return null;
        }
        ok(ctx, Lang.t("cmd.pack_auto_created", pack.name, pack.describeTarget()));
        return pack;
    }

    private static Zone requireZone(CommandContext<FabricClientCommandSource> ctx, ZonePack pack) {
        String name = NameArgumentType.get(ctx, "zone");
        Zone zone = pack.findZone(name);
        if (zone == null) fail(ctx, Lang.t("cmd.zone_not_in_pack", pack.name, name));
        return zone;
    }

    private static int savePack(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, ZonePack pack, String msg) {
        try {
            mod.packs().save(pack);
        } catch (IOException e) {
            return fail(ctx, Lang.t("common.save_failed", e.getMessage()));
        }
        mod.tracker().invalidate();
        ok(ctx, msg);
        return 1;
    }

    // ---- 상태·도움말 ----

    private static int status(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        WorldContext wc = mod.tracker().context();
        ZoneTracker.Match match = mod.tracker().current();
        ZonePack active = mod.activePack();
        ok(ctx, Lang.t("cmd.status.pack", active == null ? Lang.t("common.none") : Lang.t("cmd.status.pack_zones", active.name, active.zones.size()))
                + "  |  " + Lang.t("cmd.status.pack_total", mod.packs().all().size()));
        ok(ctx, Lang.t("cmd.status.location", wc == null ? Lang.t("cmd.status.out_of_world") : wc.toString()));
        ok(ctx, Lang.t("cmd.status.zone", match == null ? Lang.t("common.none") : match.label()));
        String playing = mod.music().nowPlaying();
        if (playing != null) ok(ctx, Lang.t("cmd.status.playing", playing));
        dim(ctx, Lang.t("cmd.status.music_dir", ConfigIO.musicDir()));
        dim(ctx, Lang.t("cmd.status.help"));
        for (String err : mod.packs().lastLoadErrors()) fail(ctx, Lang.t("cmd.load_error", err));
        return 1;
    }

    private static int help(CommandContext<FabricClientCommandSource> ctx) {
        ok(ctx, Lang.t("help.h.create"));
        dim(ctx, Lang.t("help.wand"));
        dim(ctx, Lang.t("help.pos"));
        dim(ctx, Lang.t("help.show"));
        dim(ctx, Lang.t("help.default"));
        dim(ctx, Lang.t("help.create"));
        dim(ctx, Lang.t("help.add"));
        dim(ctx, Lang.t("help.segment"));
        ok(ctx, Lang.t("help.h.manage"));
        dim(ctx, Lang.t("help.playback"));
        dim(ctx, Lang.t("help.seek"));
        dim(ctx, Lang.t("help.zone_edit"));
        dim(ctx, Lang.t("help.resize"));
        dim(ctx, Lang.t("help.volume"));
        dim(ctx, Lang.t("help.pack"));
        dim(ctx, Lang.t("help.seed"));
        dim(ctx, Lang.t("help.set"));
        dim(ctx, Lang.t("help.unfocused"));
        ok(ctx, Lang.t("help.h.share"));
        dim(ctx, Lang.t("help.export"));
        dim(ctx, Lang.t("help.import"));
        return 1;
    }

    private static int reload(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        mod.packs().reload();
        mod.tracker().invalidate();
        ok(ctx, Lang.t("cmd.reloaded", mod.packs().all().size()));
        for (String err : mod.packs().lastLoadErrors()) fail(ctx, Lang.t("cmd.load_error", err));
        return 1;
    }

    private static int here(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        WorldContext wc = mod.tracker().context();
        if (wc == null || ctx.getSource().getPlayer() == null) return fail(ctx, Lang.t("common.not_in_world"));
        BlockPos pos = ctx.getSource().getPlayer().getBlockPos();
        ok(ctx, Lang.t("cmd.here.pos", pos.toShortString(), wc));
        ZoneTracker.Match match = mod.tracker().findBestZoneOnly(wc, pos.getX(), pos.getY(), pos.getZ());
        ok(ctx, Lang.t("cmd.here.zone", match == null ? Lang.t("common.none") : match.label() + " " + match.zone().describeBounds()));
        if (match == null) {
            ZoneTracker.Match def = mod.tracker().findBest(wc, pos.getX(), pos.getY(), pos.getZ());
            if (def != null) dim(ctx, Lang.t("cmd.here.default", def.pack().name));
        }
        return 1;
    }

    private static int now(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String title = mod.music().nowPlaying();
        if (title == null) {
            ok(ctx, Lang.t("player.nothing"));
        } else {
            ZoneTracker.Match z = mod.music().currentZone();
            ok(ctx, "▶ " + title + (z != null ? "  [" + z.label() + "]" : ""));
        }
        return 1;
    }

    private static int skip(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        if (!mod.music().skip()) return fail(ctx, Lang.t("cmd.skip_none"));
        ok(ctx, Lang.t("cmd.skipped"));
        return 1;
    }

    /** /zm seek 1:30 (절대 위치) · +10 · -10 (지금 위치 기준 초). */
    private static int seek(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, String input) {
        MusicController.NowPlaying np = mod.music().nowPlayingInfo();
        if (np == null) return fail(ctx, Lang.t("seek.nothing"));
        String text = input.trim();
        long target;
        try {
            if (text.startsWith("+") || text.startsWith("-")) {
                long delta = TrackSpec.parseTime(text.substring(1).trim());
                target = np.positionMs() + (text.startsWith("-") ? -delta : delta);
            } else {
                target = TrackSpec.parseTime(text);
            }
        } catch (NumberFormatException e) {
            return fail(ctx, Lang.t("cmd.seek_format"));
        }
        String error = mod.music().seek(Math.max(0, target));
        if (error != null) return fail(ctx, error);
        long shown = Math.max(np.minPositionMs(), np.durationMs() > 0 ? Math.min(target, np.durationMs()) : target);
        ok(ctx, Lang.t("cmd.seeked", TrackSpec.format(Math.max(0, shown))));
        return 1;
    }

    /** /zm pause (전환) · /zm play (재생) · /zm stop (멈춤). 멈춘 위치에서 이어 재생된다. */
    private static int pause(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean paused) {
        mod.music().setPaused(paused);
        ok(ctx, Lang.t(paused ? "cmd.paused" : "cmd.resumed"));
        return 1;
    }

    private static int wand(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean enabled) {
        mod.settings().wandEnabled = enabled;
        mod.saveSettings();
        if (enabled) {
            ok(ctx, Lang.t("cmd.wand_on"));
            dim(ctx, Lang.t("cmd.wand_on.hint"));
        } else {
            ok(ctx, Lang.t("cmd.wand_off"));
        }
        return 1;
    }

    private static int show(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean enabled) {
        mod.settings().showZones = enabled;
        mod.saveSettings();
        ok(ctx, Lang.t(enabled ? "cmd.show_on" : "cmd.show_off"));
        if (!enabled && mod.settings().wandEnabled) dim(ctx, Lang.t("cmd.show_wand"));
        return 1;
    }

    // ---- 기본 음악 (구역 밖에서 재생) ----

    private static int defaultList(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone def = pack.defaultForEdit(mod.tracker().context());
        if (def.tracks.isEmpty()) {
            ok(ctx, Lang.t("cmd.default.none"));
            return 1;
        }
        ok(ctx, Lang.t("cmd.default.header", pack.name, def.describeWorld(), def.mode));
        for (int i = 0; i < def.tracks.size(); i++) dim(ctx, trackLine(mod, i, def.tracks.get(i)));
        return 1;
    }

    private static int defaultAdd(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, true);
        if (pack == null) return 0;
        Zone def = pack.defaultForEdit(mod.tracker().context());
        String source = normalizeSourceInput(StringArgumentType.getString(ctx, "source"));
        String problem = PackCodec.validateSource(source);
        if (problem != null) return fail(ctx, problem);
        if (def.tracks.size() >= PackCodec.MAX_TRACKS_PER_ZONE) return fail(ctx, Lang.t("cmd.track_limit"));
        if (PackCodec.isYoutubePlaylist(source)) {
            ok(ctx, Lang.t("cmd.playlist_checking"));
            mod.music().expandPlaylist(source,
                    uris -> addExpanded(ctx, mod, pack, def, uris),
                    err -> fail(ctx, Lang.t("cmd.playlist_failed", err)));
            return 1;
        }
        warnIfLocalMissing(ctx, source);
        def.tracks.add(source);
        return savePack(ctx, mod, pack, Lang.t("cmd.default.added", def.tracks.size(), source));
    }

    private static int defaultRemove(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone def = pack.defaultForEdit(mod.tracker().context());
        int index = IntegerArgumentType.getInteger(ctx, "index");
        if (index > def.tracks.size()) return fail(ctx, Lang.t("cmd.index_range", def.tracks.size()));
        String removed = def.tracks.remove(index - 1);
        return savePack(ctx, mod, pack, Lang.t("cmd.default.removed", removed));
    }

    private static int defaultClear(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        pack.defaultForEdit(mod.tracker().context()).tracks.clear();
        return savePack(ctx, mod, pack, Lang.t("cmd.default.cleared"));
    }

    private static int defaultVolume(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        int percent = IntegerArgumentType.getInteger(ctx, "percent");
        pack.defaultForEdit(mod.tracker().context()).volume = percent / 100f;
        return savePack(ctx, mod, pack, Lang.t("cmd.default.volume", percent));
    }

    private static int zoneVolume(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        int percent = IntegerArgumentType.getInteger(ctx, "percent");
        zone.volume = percent / 100f;
        return savePack(ctx, mod, pack, Lang.t("cmd.zone.volume", zone.name, percent, Math.round(mod.settings().volume * 100)));
    }

    private static int defaultMode(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        String mode = StringArgumentType.getString(ctx, "mode");
        if (!List.of(Zone.MODE_LOOP, Zone.MODE_SHUFFLE, Zone.MODE_ONCE).contains(mode)) {
            return fail(ctx, Lang.t("cmd.value_one_of", "loop, shuffle, once"));
        }
        pack.defaultForEdit(mod.tracker().context()).mode = mode;
        return savePack(ctx, mod, pack, Lang.t("cmd.default.mode", mode));
    }

    /** 목록 한 줄: 제목을 알면 "번호. 제목  음원", 모르면 "번호. 음원" (제목은 조회해 두었다가 다음 목록부터 보임). */
    private static String trackLine(ZoneMusicClient mod, int index, String source) {
        var titles = mod.music().titles();
        titles.request(source);
        var info = titles.get(source);
        if (info == null || !info.hasTitle()) return (index + 1) + ". " + source;
        return (index + 1) + ". " + titles.displayTitle(source) + "  §8" + source;
    }

    private static String normalizeSourceInput(String raw) {
        return PackCodec.normalizeSourceInput(raw);
    }

    private static void warnIfLocalMissing(CommandContext<FabricClientCommandSource> ctx, String rawSource) {
        String source = TrackSpec.stripFragment(rawSource);
        if (!source.startsWith(PackCodec.LOCAL_PREFIX)) return;
        String file = source.substring(PackCodec.LOCAL_PREFIX.length());
        if (!Files.exists(ConfigIO.musicDir().resolve(file))) {
            fail(ctx, Lang.t("cmd.file_missing", ConfigIO.musicDir().resolve(file)));
        }
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> posNode(String name, ZoneMusicClient mod, int which) {
        return literal(name)
                .executes(ctx -> mark(ctx, mod, which, null))
                .then(argument("x", CoordArgumentType.coord(CoordArgumentType.Axis.X))
                        .then(argument("y", CoordArgumentType.coord(CoordArgumentType.Axis.Y))
                                .then(argument("z", CoordArgumentType.coord(CoordArgumentType.Axis.Z))
                                        .executes(ctx -> mark(ctx, mod, which, ctx)))));
    }

    private static int mark(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, int which,
                            CommandContext<FabricClientCommandSource> coords) {
        if (ctx.getSource().getPlayer() == null) return fail(ctx, Lang.t("common.not_in_world"));
        BlockPos pos = ctx.getSource().getPlayer().getBlockPos();
        if (coords != null) {
            var player = ctx.getSource().getPlayer();
            pos = new BlockPos(
                    CoordArgumentType.get(coords, "x").resolve(player.getX()),
                    CoordArgumentType.get(coords, "y").resolve(player.getY()),
                    CoordArgumentType.get(coords, "z").resolve(player.getZ()));
        }
        if (which == 1) mod.pos1 = pos; else mod.pos2 = pos;
        ok(ctx, "pos" + which + " = " + pos.toShortString()
                + (mod.pos1 != null && mod.pos2 != null ? "  → " + Lang.t("hint.create") : ""));
        return 1;
    }

    private static int list(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        WorldContext wc = mod.tracker().context();
        ok(ctx, Lang.t("cmd.list.header", pack.name, pack.describeTarget()));
        Zone def = wc != null ? pack.defaultFor(wc) : (pack.defaults.isEmpty() ? null : pack.defaults.get(0));
        if (def != null) {
            ok(ctx, Lang.t("cmd.list.default", def.displayName(), def.mode));
            for (int i = 0; i < def.tracks.size(); i++) dim(ctx, trackLine(mod, i, def.tracks.get(i)));
        }
        if (pack.zones.isEmpty()) {
            dim(ctx, Lang.t("cmd.list.no_zones"));
            return 1;
        }
        int elsewhere = 0;
        for (Zone z : pack.zones) {
            if (wc != null && !z.appliesIn(wc)) {
                elsewhere++;
                continue;
            }
            ok(ctx, z.name + " " + z.describeBounds() + "  " + Lang.t("cmd.list.priority", z.priority) + ", " + z.mode
                    + (z.volume < 1f ? ", " + Lang.t("cmd.list.volume", Math.round(z.volume * 100)) : ""));
            if (z.tracks.isEmpty()) {
                dim(ctx, Lang.t("cmd.list.no_tracks", NameArgumentType.quoteIfSpaces(z.name)));
            } else {
                for (int i = 0; i < z.tracks.size(); i++) dim(ctx, trackLine(mod, i, z.tracks.get(i)));
            }
        }
        if (elsewhere > 0) {
            StringBuilder names = new StringBuilder();
            for (Zone z : pack.zones) {
                if (z.appliesIn(wc)) continue;
                if (names.length() > 0) names.append(", ");
                names.append(z.name);
            }
            dim(ctx, Lang.t("cmd.list.elsewhere", elsewhere, names));
        }
        return 1;
    }

    // ---- 구역 ----

    private static int zoneCreate(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, int priority) {
        if (mod.pos1 == null || mod.pos2 == null) return fail(ctx, Lang.t("cmd.need_pos"));
        ZonePack pack = activePack(ctx, mod, true);
        if (pack == null) return 0;
        String name = NameArgumentType.get(ctx, "zone");
        if (name.length() > PackCodec.MAX_NAME_LENGTH) return fail(ctx, Lang.t("cmd.zone_name_long"));
        if (pack.findZone(name) != null) return fail(ctx, Lang.t("zone.err.exists", name));
        if (pack.zones.size() >= PackCodec.MAX_ZONES) return fail(ctx, Lang.t("cmd.zone_limit"));
        Zone zone = new Zone(name, mod.pos1.getX(), mod.pos1.getY(), mod.pos1.getZ(),
                mod.pos2.getX(), mod.pos2.getY(), mod.pos2.getZ());
        zone.priority = priority;
        zone.bindTo(mod.tracker().context()); // 이 구역은 지금 월드(채널·차원)에서만
        pack.zones.add(zone);
        int r = savePack(ctx, mod, pack, Lang.t("cmd.zone.created", zone.name, zone.describeBounds(), zone.blockCount(), zone.describeWorld()));
        if (r == 1) dim(ctx, Lang.t("cmd.zone.created.hint"));
        return r;
    }

    /** /zm resize &lt;구역&gt; — 찍어 둔 pos1·pos2 로 범위만 바꾼다 (곡·설정 그대로). */
    private static int zoneResize(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        if (mod.pos1 == null || mod.pos2 == null) return fail(ctx, Lang.t("cmd.need_pos_new"));
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        String before = zone.describeBounds();
        zone.min = new int[]{mod.pos1.getX(), mod.pos1.getY(), mod.pos1.getZ()};
        zone.max = new int[]{mod.pos2.getX(), mod.pos2.getY(), mod.pos2.getZ()};
        zone.normalize();
        WorldContext wc = mod.tracker().context();
        boolean moved = wc != null && !zone.boundExactlyTo(wc);
        if (wc != null) zone.bindTo(wc);
        return savePack(ctx, mod, pack, Lang.t("cmd.zone.resized", zone.name, before, zone.describeBounds(), zone.blockCount())
                + (moved ? ", " + Lang.t("cmd.zone.moved_here") : ""));
    }

    /** /zm rename &lt;구역&gt; &lt;새 이름&gt; */
    private static int zoneRename(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        String name = NameArgumentType.get(ctx, "name").trim();
        String problem = com.gradientnick.musiczone.client.gui.ZoneMusicScreen.zoneNameProblem(pack, zone, name);
        if (problem != null) return fail(ctx, problem);
        String old = zone.name;
        zone.name = name;
        return savePack(ctx, mod, pack, Lang.t("cmd.zone.renamed", old, name));
    }

    private static int zoneRemove(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        pack.zones.remove(zone);
        return savePack(ctx, mod, pack, Lang.t("cmd.zone.removed", zone.name));
    }

    private static int zonePriority(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        zone.priority = IntegerArgumentType.getInteger(ctx, "priority");
        return savePack(ctx, mod, pack, Lang.t("cmd.zone.priority", zone.name, zone.priority));
    }

    private static int zoneMode(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        String mode = StringArgumentType.getString(ctx, "mode");
        if (!List.of(Zone.MODE_LOOP, Zone.MODE_SHUFFLE, Zone.MODE_ONCE).contains(mode)) {
            return fail(ctx, Lang.t("cmd.value_one_of", "loop, shuffle, once"));
        }
        zone.mode = mode;
        return savePack(ctx, mod, pack, Lang.t("cmd.zone.mode", zone.name, mode));
    }

    // ---- 트랙 ----

    /** zoneName 이 null 이면 서 있는 구역(현재 팩 안에서). */
    private static int trackAdd(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, String zoneName) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;

        Zone zone;
        if (zoneName != null) {
            zone = pack.findZone(zoneName);
            if (zone == null) return fail(ctx, Lang.t("cmd.zone_missing", zoneName));
        } else {
            zone = zoneAtPlayer(ctx, mod, pack);
            if (zone == null) {
                return fail(ctx, Lang.t("cmd.not_in_zone", pack.name));
            }
        }

        String source = normalizeSourceInput(StringArgumentType.getString(ctx, "source"));
        String problem = PackCodec.validateSource(source);
        if (problem != null) return fail(ctx, problem);
        if (zone.tracks.size() >= PackCodec.MAX_TRACKS_PER_ZONE) return fail(ctx, Lang.t("cmd.track_limit"));

        if (PackCodec.isYoutubePlaylist(source)) {
            ok(ctx, Lang.t("cmd.playlist_checking"));
            Zone target = zone;
            mod.music().expandPlaylist(source,
                    uris -> addExpanded(ctx, mod, pack, target, uris),
                    err -> fail(ctx, Lang.t("cmd.playlist_failed", err)));
            return 1;
        }

        warnIfLocalMissing(ctx, source);
        zone.tracks.add(source);
        int r = savePack(ctx, mod, pack, Lang.t("cmd.track.added", zone.name, zone.tracks.size(), source));
        if (r == 1 && mod.tracker().current() != null && mod.tracker().current().zone() == zone
                && !mod.music().isPlaying()) {
            dim(ctx, Lang.t("cmd.track.reenter"));
        }
        return r;
    }

    /** 재생목록에서 풀린 링크들을 남은 자리만큼 추가. */
    private static void addExpanded(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod,
                                    ZonePack pack, Zone zone, List<String> uris) {
        int room = PackCodec.MAX_TRACKS_PER_ZONE - zone.tracks.size();
        int added = 0;
        for (String uri : uris) {
            if (added >= room) break;
            if (zone.tracks.contains(uri)) continue;
            zone.tracks.add(uri);
            added++;
        }
        String msg = Lang.t("cmd.playlist_added", zone.displayName(), added, zone.tracks.size());
        if (uris.size() > added) msg += ", " + Lang.t("cmd.playlist_skipped", uris.size() - added);
        savePack(ctx, mod, pack, msg);
    }

    private static Zone zoneAtPlayer(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, ZonePack pack) {
        if (ctx.getSource().getPlayer() == null) return null;
        BlockPos pos = ctx.getSource().getPlayer().getBlockPos();
        WorldContext wc = mod.tracker().context();
        Zone best = null;
        long bestVolume = Long.MAX_VALUE;
        for (Zone z : pack.zones) {
            if (wc != null && !z.appliesIn(wc)) continue;
            if (!z.contains(pos.getX(), pos.getY(), pos.getZ())) continue;
            long vol = z.blockCount();
            if (best == null || z.priority > best.priority || (z.priority == best.priority && vol < bestVolume)) {
                best = z;
                bestVolume = vol;
            }
        }
        return best;
    }

    private static int trackRemove(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Zone zone = requireZone(ctx, pack);
        if (zone == null) return 0;
        int index = IntegerArgumentType.getInteger(ctx, "index");
        if (index > zone.tracks.size()) return fail(ctx, Lang.t("cmd.index_range", zone.tracks.size()));
        String removed = zone.tracks.remove(index - 1);
        return savePack(ctx, mod, pack, Lang.t("cmd.track.removed", zone.name, removed));
    }

    // ---- 공유 (내보내기·가져오기) ----

    private static ImportPreview pendingImport;

    private static int exportClipboard(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        String text = PackCodec.toClipboardString(pack);
        MinecraftClient.getInstance().keyboard.setClipboard(text);
        ok(ctx, Lang.t("cmd.export.copied", pack.name, text.length()));
        dim(ctx, Lang.t("cmd.export.hint"));
        return 1;
    }

    private static int exportFile(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        Path dir = ConfigIO.rootDir().resolve("export");
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(safeFileName(pack.name) + ".json");
            Files.writeString(file, PackCodec.toJson(pack), StandardCharsets.UTF_8);
            ok(ctx, Lang.t("cmd.export.file", file));
        } catch (IOException e) {
            return fail(ctx, Lang.t("common.save_failed", e.getMessage()));
        }
        return 1;
    }

    private static String safeFileName(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|]+", "_").trim();
        return s.isEmpty() ? "pack" : s;
    }

    private static int importClipboard(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String text = MinecraftClient.getInstance().keyboard.getClipboard();
        if (text == null || text.isBlank()) return fail(ctx, Lang.t("cmd.clipboard_empty"));
        return importText(ctx, mod, text.trim());
    }

    private static int importFile(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String name = StringArgumentType.getString(ctx, "file").trim();
        if (!name.endsWith(".json")) name += ".json";
        Path dir = ConfigIO.rootDir().resolve("import").toAbsolutePath().normalize();
        Path file = dir.resolve(name).toAbsolutePath().normalize();
        if (!file.startsWith(dir)) return fail(ctx, Lang.t("cmd.import.only_folder"));
        if (!Files.isRegularFile(file)) {
            try {
                Files.createDirectories(dir);
            } catch (IOException ignored) {
            }
            return fail(ctx, Lang.t("load.no_file", file));
        }
        try {
            return importText(ctx, mod, Files.readString(file, StandardCharsets.UTF_8).trim());
        } catch (IOException e) {
            return fail(ctx, Lang.t("cmd.read_failed", e.getMessage()));
        }
    }

    private static int importText(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, String text) {
        ZonePack pack;
        try {
            if (text.startsWith(PackCodec.CLIPBOARD_PREFIX)) {
                pack = PackCodec.fromClipboardString(text);
            } else if (text.startsWith("{")) {
                pack = PackCodec.fromJson(text);
            } else {
                return fail(ctx, Lang.t("cmd.import.not_pack", PackCodec.CLIPBOARD_PREFIX));
            }
        } catch (PackCodec.InvalidPackException e) {
            fail(ctx, Lang.t("cmd.import.invalid"));
            for (String p : e.problems) dim(ctx, "- " + p);
            return 0;
        }
        pendingImport = new ImportPreview(pack);
        ok(ctx, Lang.t("cmd.import.preview"));
        for (String line : pendingImport.summarize(mod.tracker().context(), mod.packs())) dim(ctx, line);
        ok(ctx, Lang.t("cmd.import.how"));
        return 1;
    }

    private static int importConfirm(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean retarget) {
        if (pendingImport == null) return fail(ctx, Lang.t("cmd.import.none"));
        ImportPreview preview = pendingImport;
        pendingImport = null;
        ZonePack pack = preview.pack;
        pack.name = preview.uniqueName(mod.packs());
        if (retarget) {
            WorldContext wc = mod.tracker().context();
            if (wc == null) return fail(ctx, Lang.t("cmd.import.here_no_world"));
            pack.targetTo(wc);
            if (pack.rebindSingleWorld(wc)) dim(ctx, Lang.t("cmd.import.moved"));
            else if (pack.worldCount() > 1) dim(ctx, Lang.t("cmd.import.multi_world"));
        }
        try {
            mod.packs().add(pack);
        } catch (IOException e) {
            return fail(ctx, Lang.t("common.save_failed", e.getMessage()));
        }
        mod.setActivePack(pack);
        mod.tracker().invalidate();
        ok(ctx, Lang.t("cmd.import.saved", pack.name, pack.describeTarget()));
        return 1;
    }

    private static int importCancel(CommandContext<FabricClientCommandSource> ctx) {
        boolean had = pendingImport != null;
        pendingImport = null;
        ok(ctx, Lang.t(had ? "cmd.import.cancelled" : "cmd.import.nothing_to_cancel"));
        return 1;
    }

    // ---- 팩 ----

    private static int packList(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        List<ZonePack> all = mod.packs().all();
        if (all.isEmpty()) {
            ok(ctx, Lang.t("cmd.pack.none"));
            return 1;
        }
        WorldContext wc = mod.tracker().context();
        ZonePack active = mod.activePack();
        for (ZonePack p : all) {
            String state = Lang.t(!p.enabled ? "pack.state.disabled" : (p.matches(wc) ? "pack.state.this_server" : "pack.state.other_server"));
            int here = 0;
            if (wc != null) for (Zone z : p.zones) if (z.appliesIn(wc)) here++;
            ok(ctx, (p == active ? "▶ " : "  ") + p.name + " [" + state + "] " + p.describeTarget()
                    + " — " + Lang.t("cmd.pack.zones", p.zones.size()) + (wc != null && p.matches(wc) ? " " + Lang.t("cmd.pack.zones_here", here) : "")
                    + ", " + Lang.t("cmd.pack.worlds", p.worldCount()));
        }
        dim(ctx, Lang.t("cmd.pack.legend"));
        return 1;
    }

    private static int packUse(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String name = NameArgumentType.get(ctx, "pack");
        ZonePack pack = mod.packs().get(name);
        if (pack == null) return fail(ctx, Lang.t("cmd.pack.not_found", name));
        mod.setActivePack(pack);
        ok(ctx, Lang.t("cmd.pack.using", pack.name));
        return 1;
    }

    private static int packCreate(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String name = NameArgumentType.get(ctx, "pack");
        try {
            ZonePack pack = mod.packs().create(name, mod.tracker().context());
            mod.setActivePack(pack);
            ok(ctx, Lang.t("cmd.pack.created", pack.name, pack.describeTarget()));
            return 1;
        } catch (IOException | PackCodec.InvalidPackException e) {
            return fail(ctx, e.getMessage());
        }
    }

    private static int packDelete(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String name = NameArgumentType.get(ctx, "pack");
        ZonePack pack = mod.packs().get(name);
        if (pack == null) return fail(ctx, Lang.t("cmd.pack.not_found", name));
        try {
            mod.packs().delete(pack);
        } catch (IOException e) {
            return fail(ctx, Lang.t("cmd.delete_failed", e.getMessage()));
        }
        if (pack.name.equalsIgnoreCase(mod.settings().activePack)) mod.setActivePack(null);
        mod.tracker().invalidate();
        ok(ctx, Lang.t("cmd.pack.deleted", pack.name));
        return 1;
    }

    /** /zm pack rename &lt;새 이름&gt; — 현재 팩 이름 바꾸기. */
    private static int packRename(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        String old = pack.name;
        try {
            mod.packs().rename(pack, NameArgumentType.get(ctx, "name"));
        } catch (IOException e) {
            return fail(ctx, e.getMessage());
        }
        mod.setActivePack(pack);
        mod.tracker().invalidate();
        ok(ctx, Lang.t("cmd.pack.renamed", old, pack.name));
        return 1;
    }

    private static int packEnable(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean enabled) {
        String name = NameArgumentType.get(ctx, "pack");
        ZonePack pack = mod.packs().get(name);
        if (pack == null) return fail(ctx, Lang.t("cmd.pack.not_found", name));
        pack.enabled = enabled;
        return savePack(ctx, mod, pack, Lang.t(enabled ? "cmd.pack.enabled" : "cmd.pack.disabled", pack.name));
    }

    private static int packTarget(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, boolean server) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        String value = StringArgumentType.getString(ctx, "value").trim();
        if (value.isEmpty()) value = ZonePack.ANY;
        if (server) {
            pack.server = value.equals(ZonePack.ANY) ? value : WorldContext.normalizeAddress(value);
            return savePack(ctx, mod, pack, Lang.t("cmd.pack.target", pack.name, pack.describeTarget()));
        }
        // /zm pack world *|here|<차원 ID> — 팩의 모든 구역·기본 음악의 차원 조건
        if (value.equalsIgnoreCase("here")) {
            WorldContext wc = mod.tracker().context();
            if (wc == null) return fail(ctx, Lang.t("common.not_in_world"));
            value = wc.world();
        }
        for (Zone z : allZonesOf(pack)) z.world = value;
        return savePack(ctx, mod, pack, Lang.t("cmd.pack.world", pack.name, value));
    }

    /**
     * /zm pack seed *|here|&lt;hex&gt; — 팩의 모든 구역·기본 음악의 월드(시드) 조건을 한꺼번에.
     * 접속할 때마다 시드를 바꿔 보내는 서버는 * 로 끈다. 채널별로 나뉜 팩에 here 를 쓰면 전부 한 채널로 모인다.
     */
    private static int packSeed(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        ZonePack pack = activePack(ctx, mod, false);
        if (pack == null) return 0;
        String value = StringArgumentType.getString(ctx, "value").trim();
        String seed;
        if (value.isEmpty() || value.equals(ZonePack.ANY)) {
            seed = ZonePack.ANY;
        } else if (value.equalsIgnoreCase("here")) {
            WorldContext wc = mod.tracker().context();
            if (wc == null) return fail(ctx, Lang.t("common.not_in_world"));
            seed = wc.seed();
        } else {
            seed = WorldContext.normalizeSeed(value);
            if (seed == null) return fail(ctx, Lang.t("cmd.pack.seed_format"));
        }
        int worldsBefore = pack.worldCount();
        for (Zone z : allZonesOf(pack)) z.seed = seed;
        int r = savePack(ctx, mod, pack, Lang.t("cmd.pack.seed", pack.name, seed)
                + (ZonePack.ANY.equals(seed) ? " " + Lang.t("cmd.pack.seed_any") : ""));
        if (r == 1 && worldsBefore > 1 && !ZonePack.ANY.equals(seed)) dim(ctx, Lang.t("cmd.pack.seed_merged"));
        return r;
    }

    private static List<Zone> allZonesOf(ZonePack pack) {
        List<Zone> all = new java.util.ArrayList<>(pack.zones);
        all.addAll(pack.defaults);
        return all;
    }

    // ---- 설정 ----

    private static int settingsShow(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        Settings s = mod.settings();
        ok(ctx, "vanillamusic = " + s.vanillaMusic + " " + Lang.t("cmd.set.vanilla_legend"));
        ok(ctx, "messages = " + s.showZoneMessages + ", youtube = " + s.youtubeEnabled + ", debug = " + s.debug
                + ", resume = " + s.resumePlayback);
        ok(ctx, "volume = " + Math.round(s.volume * 100) + "%, fade = " + s.fadeMs + "ms, exitdelay = " + s.exitDelayMs + "ms");
        ok(ctx, "notice = " + s.songNotice + " " + Lang.t("cmd.set.notice_legend"));
        ok(ctx, "unfocused = " + s.unfocused + " " + Lang.t("cmd.set.unfocused_legend", unfocusedName(s.unfocused)));
        return 1;
    }

    /** 창 비활성 시 처리 이름 (설정 탭·명령어 공용). */
    public static String unfocusedName(String value) {
        return switch (value) {
            case Settings.UNFOCUSED_MUTE -> Lang.t("unfocused.mute");
            case Settings.UNFOCUSED_PLAY -> Lang.t("unfocused.play");
            default -> Lang.t("unfocused.pause");
        };
    }

    private static int setUnfocused(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String value = StringArgumentType.getString(ctx, "value");
        if (!List.of(Settings.UNFOCUSED_PAUSE, Settings.UNFOCUSED_MUTE, Settings.UNFOCUSED_PLAY).contains(value)) {
            return fail(ctx, Lang.t("cmd.value_one_of", "pause, mute, play"));
        }
        mod.settings().unfocused = value;
        mod.saveSettings();
        ok(ctx, Lang.t("cmd.unfocused", unfocusedName(value)) + " " + Lang.t(switch (value) {
            case Settings.UNFOCUSED_MUTE -> "cmd.unfocused.mute";
            case Settings.UNFOCUSED_PLAY -> "cmd.unfocused.play";
            default -> "cmd.unfocused.pause";
        }));
        return 1;
    }

    private static int setVanillaMusic(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        String value = StringArgumentType.getString(ctx, "value");
        if (!List.of(Settings.VANILLA_ON, Settings.VANILLA_ZONE, Settings.VANILLA_OFF).contains(value)) {
            return fail(ctx, Lang.t("cmd.value_one_of", "on, zone, off"));
        }
        mod.settings().vanillaMusic = value;
        mod.saveSettings();
        ok(ctx, Lang.t("cmd.vanilla", Lang.t(switch (value) {
            case Settings.VANILLA_OFF -> "vanilla.off";
            case Settings.VANILLA_ZONE -> "vanilla.zone";
            default -> "vanilla.on";
        })));
        return 1;
    }

    private static int setBool(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod, String key) {
        boolean value = BoolArgumentType.getBool(ctx, "value");
        Settings s = mod.settings();
        switch (key) {
            case "messages" -> s.showZoneMessages = value;
            case "youtube" -> s.youtubeEnabled = value;
            case "debug" -> s.debug = value;
            case "resume" -> s.resumePlayback = value;
            default -> { return fail(ctx, Lang.t("cmd.unknown_setting", key)); }
        }
        mod.saveSettings();
        ok(ctx, key + " = " + value);
        return 1;
    }

    private static int setVolume(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        int percent = IntegerArgumentType.getInteger(ctx, "value");
        mod.settings().volume = percent / 100f;
        mod.saveSettings();
        ok(ctx, Lang.t("cmd.volume", percent));
        return 1;
    }

    private static int setFade(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        mod.settings().fadeMs = IntegerArgumentType.getInteger(ctx, "value");
        mod.saveSettings();
        ok(ctx, Lang.t("cmd.fade", mod.settings().fadeMs));
        return 1;
    }

    // ---- 디버그 ----

    private static int debugWorld(CommandContext<FabricClientCommandSource> ctx, ZoneMusicClient mod) {
        WorldContext wc = WorldContext.current(MinecraftClient.getInstance());
        if (wc == null) return fail(ctx, Lang.t("common.not_in_world"));
        ok(ctx, "server = " + wc.server());
        ok(ctx, "world  = " + wc.world());
        ok(ctx, "seed   = " + wc.seed() + (WorldContext.UNKNOWN_SEED.equals(wc.seed()) ? "  " + Lang.t("cmd.debug.seed_failed") : ""));
        ok(ctx, Lang.t("cmd.debug.packs", mod.packs().activeFor(wc).stream().map(p -> p.name).toList()));
        return 1;
    }

    /** 0단계 검증: 440Hz 사인파를 MC 사운드 엔진으로 재생. 들리면 파이프라인 OK. */
    private static int debugSine(CommandContext<FabricClientCommandSource> ctx, double seconds) {
        debugStopInternal();
        MinecraftClient client = MinecraftClient.getInstance();
        debugSine = new ZoneSoundInstance(new SinePcmSource(440.0, seconds), 1.0f);
        client.getSoundManager().play(debugSine);
        ok(ctx, Lang.t("cmd.debug.sine", seconds));
        return 1;
    }

    private static int debugStop(CommandContext<FabricClientCommandSource> ctx) {
        boolean was = debugStopInternal();
        ok(ctx, Lang.t(was ? "cmd.debug.sine_stopped" : "cmd.debug.sine_none"));
        return 1;
    }

    private static boolean debugStopInternal() {
        if (debugSine == null) return false;
        debugSine.markDone();
        MinecraftClient.getInstance().getSoundManager().stop(debugSine);
        debugSine = null;
        return true;
    }
}
