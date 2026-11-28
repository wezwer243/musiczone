package com.gradientnick.musiczone.client.audio;

import net.minecraft.client.sound.AudioStream;
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * {@link PcmSource}를 MC {@link AudioStream}으로 감싼다.
 *
 * 바닐라 Source는 setStream 시 1초짜리 버퍼 4개를 즉시 요청하고, 이후 매 틱 소비된 만큼 다시 요청한다.
 * 지연을 줄이기 위해 요청 크기와 무관하게 최대 CHUNK_BYTES만 돌려주고,
 * 데이터가 모자라면 무음으로 채운다(빈 버퍼를 돌려주면 스트림 종료로 취급될 수 있음).
 */
public final class LavaAudioStream implements AudioStream {
    public static final AudioFormat FORMAT =
            new AudioFormat(PcmSource.SAMPLE_RATE, 16, PcmSource.CHANNELS, true, false);

    /** 버퍼 한 개 분량: 0.25초 → 큐 4개면 최대 약 1초 지연. */
    private static final int CHUNK_BYTES = PcmSource.BYTES_PER_SECOND / 4;
    /** 데이터가 부족할 때 최소로 돌려주는 크기: 0.1초. */
    private static final int MIN_BYTES = PcmSource.BYTES_PER_SECOND / 10;

    private final PcmSource source;
    private final byte[] scratch = new byte[CHUNK_BYTES];

    public LavaAudioStream(PcmSource source) {
        this.source = source;
    }

    @Override
    public AudioFormat getFormat() {
        return FORMAT;
    }

    @Override
    public ByteBuffer read(int size) {
        int want = Math.min(size, CHUNK_BYTES);
        want -= want % PcmSource.BYTES_PER_FRAME;
        if (want <= 0) want = MIN_BYTES;

        int n = source.read(scratch, 0, want);
        n -= n % PcmSource.BYTES_PER_FRAME;
        if (n < MIN_BYTES) {
            Arrays.fill(scratch, n, MIN_BYTES, (byte) 0);
            n = MIN_BYTES;
        }
        ByteBuffer buf = BufferUtils.createByteBuffer(n);
        buf.put(scratch, 0, n);
        buf.flip();
        return buf;
    }

    /**
     * 링은 닫지 않는다. 링의 수명은 MusicController 세션이 관리한다(Session.release).
     * 위치 이동·마스터 볼륨 0·인스턴스 재생성처럼 사운드 인스턴스만 내리고 같은 링을 계속 쓰는 경우가 있어서,
     * 여기서 닫으면 링이 끝난 것으로 처리돼 다음 곡으로 넘어간다.
     */
    @Override
    public void close() {
    }
}
