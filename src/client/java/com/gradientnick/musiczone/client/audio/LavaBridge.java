package com.gradientnick.musiczone.client.audio;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.config.ConfigIO;
import com.gradientnick.musiczone.client.pack.PackCodec;
import com.gradientnick.musiczone.client.pack.TrackSpec;
import com.sedmelluq.discord.lavaplayer.format.Pcm16AudioDataFormat;
import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.http.HttpAudioSourceManager;
import com.sedmelluq.discord.lavaplayer.source.local.LocalAudioSourceManager;
import dev.lavalink.youtube.YoutubeAudioSourceManager;
import dev.lavalink.youtube.clients.Android;
import dev.lavalink.youtube.clients.AndroidVr;
import dev.lavalink.youtube.clients.Ios;
import dev.lavalink.youtube.clients.Music;
import dev.lavalink.youtube.clients.TvHtml5Simply;
import dev.lavalink.youtube.clients.Web;
import dev.lavalink.youtube.clients.WebEmbedded;
import dev.lavalink.youtube.clients.skeleton.Client;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Future;

/**
 * lavaplayer 매니저 래퍼. 출력은 항상 48kHz 스테레오 16bit LE PCM.
 * 음원 문자열 → lavaplayer 식별자 변환과 안전 검사도 여기서 한다.
 */
public final class LavaBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("ZoneMusic");

    /** 20ms 프레임 (960 샘플/채널). */
    public static final Pcm16AudioDataFormat OUTPUT_FORMAT =
            new Pcm16AudioDataFormat(PcmSource.CHANNELS, PcmSource.SAMPLE_RATE, 960, false);

    private final DefaultAudioPlayerManager manager;

    public LavaBridge() {
        manager = new DefaultAudioPlayerManager();
        manager.getConfiguration().setOutputFormat(OUTPUT_FORMAT);
        manager.setFrameBufferDuration(5_000);
        // 탐색 중에 옛 위치 프레임(고스팅)을 계속 내보내지 않도록. 유튜브처럼 탐색이 느리면 옛 소리가 이어진다
        manager.setUseSeekGhosting(false);
        manager.setPlayerCleanupThreshold(60_000);
        // 유튜브를 먼저 등록해야 http 소스가 유튜브 링크를 가로채지 않는다.
        // 클라이언트 순서: 앞에서부터 시도해 실패하면 다음으로.
        //  ANDROID_VR: 대부분의 영상, 빠름 / IOS·ANDROID: ANDROID_VR이 "로그인 필요"라 하는 영상도 재생됨(2026-08 스냅샷 기준)
        //  TVHTML5_SIMPLY·WEB·WEB_EMBEDDED·MUSIC: 나머지 보조. poToken·OAuth는 쓰지 않는다.
        try {
            manager.registerSourceManager(new YoutubeAudioSourceManager(false, new Client[]{
                    new AndroidVr(), new Ios(), new Android(),
                    new TvHtml5Simply(), new Web(), new WebEmbedded(), new Music()
            }));
        } catch (Throwable t) {
            LOGGER.warn("유튜브 소스 초기화 실패 — 유튜브 링크는 재생되지 않습니다", t);
        }
        manager.registerSourceManager(new HttpAudioSourceManager());
        manager.registerSourceManager(new LocalAudioSourceManager());
    }

    public AudioPlayer createPlayer() {
        return manager.createPlayer();
    }

    public Future<Void> load(String identifier, AudioLoadResultHandler handler) {
        return manager.loadItem(identifier, handler);
    }

    public void shutdown() {
        manager.shutdown();
    }

    /**
     * 팩의 음원 문자열을 lavaplayer 식별자로 바꾼다.
     * local: 은 zonemusic/music/ 안의 실제 파일 경로여야 하고, 링크는 https만 허용.
     *
     * @throws IllegalArgumentException 허용되지 않거나 존재하지 않는 음원
     */
    public static String toIdentifier(String rawSource, boolean youtubeEnabled) {
        String problem = PackCodec.validateSource(rawSource);
        if (problem != null) throw new IllegalArgumentException(problem);
        String source = TrackSpec.stripFragment(rawSource);

        if (source.startsWith(PackCodec.LOCAL_PREFIX)) {
            String fileName = PackCodec.normalizeLocalPath(source.substring(PackCodec.LOCAL_PREFIX.length()));
            Path musicDir = ConfigIO.musicDir().toAbsolutePath().normalize();
            Path file = musicDir.resolve(fileName).toAbsolutePath().normalize();
            if (!file.startsWith(musicDir)) throw new IllegalArgumentException(Lang.t("load.outside_music", fileName));
            if (!Files.isRegularFile(file)) throw new IllegalArgumentException(Lang.t("load.no_file", file));
            try {
                Path real = file.toRealPath();
                if (!real.startsWith(musicDir.toRealPath())) {
                    throw new IllegalArgumentException(Lang.t("load.link_outside", fileName));
                }
            } catch (IOException e) {
                throw new IllegalArgumentException(Lang.t("load.cannot_open", file));
            }
            return file.toString();
        }
        if (PackCodec.isYoutube(source) && !youtubeEnabled) {
            throw new IllegalArgumentException(Lang.t("load.youtube_off"));
        }
        return source;
    }
}
