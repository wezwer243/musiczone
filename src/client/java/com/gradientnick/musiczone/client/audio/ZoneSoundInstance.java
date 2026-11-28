package com.gradientnick.musiczone.client.audio;

import net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundLoader;
import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;

import java.util.concurrent.CompletableFuture;

/**
 * 구역 음악 한 곡 = 사운드 인스턴스 하나. 위치와 무관하게(MUSIC 카테고리, 감쇠 없음) 재생된다.
 * volume은 매 틱 SoundSystem이 다시 읽으므로 setVolume으로 페이드가 가능하다.
 */
public final class ZoneSoundInstance extends AbstractSoundInstance implements TickableSoundInstance, FabricSoundInstance {
    public static final Identifier SOUND_ID = Identifier.of("musiczone", "zone_music");

    /**
     * 링 버퍼가 비어도 OpenAL 큐에는 최대 약 1초분이 남아 있다.
     * 바로 done 처리하면 곡 끝이 잘리므로 이만큼 더 기다린다.
     */
    private static final int DRAIN_TICKS = 24;

    private final PcmSource source;
    private volatile boolean done;
    private int drainedTicks;

    public ZoneSoundInstance(PcmSource source, float volume) {
        super(SOUND_ID, SoundCategory.MUSIC, SoundInstance.createRandom());
        this.source = source;
        this.volume = volume;
        this.pitch = 1.0f;
        this.repeat = false;
        this.relative = true;
        this.attenuationType = AttenuationType.NONE;
        this.x = this.y = this.z = 0;
    }

    public PcmSource source() {
        return source;
    }

    public void setVolume(float volume) {
        this.volume = Math.max(0f, Math.min(1f, volume));
    }

    /** 다음 틱에 SoundSystem이 이 인스턴스를 정리하도록 표시. */
    public void markDone() {
        done = true;
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public void tick() {
        if (done) return;
        if (source.isEnded() && source.available() == 0) {
            if (++drainedTicks >= DRAIN_TICKS) done = true;
        } else {
            drainedTicks = 0;
        }
    }

    @Override
    public boolean shouldAlwaysPlay() {
        // 페이드 중 volume이 0이어도 소스가 끊기지 않게
        return true;
    }

    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundLoader loader, Identifier id, boolean repeatInstantly) {
        return CompletableFuture.completedFuture(new LavaAudioStream(source));
    }
}
