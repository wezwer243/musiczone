package com.gradientnick.musiczone.client.audio;

/**
 * 48kHz 스테레오 16bit LE PCM 바이트를 공급하는 소스.
 * 사운드 스레드에서 호출되므로 구현은 스레드 안전해야 한다.
 */
public interface PcmSource extends AutoCloseable {
    int SAMPLE_RATE = 48000;
    int CHANNELS = 2;
    int BYTES_PER_FRAME = CHANNELS * 2;
    int BYTES_PER_SECOND = SAMPLE_RATE * BYTES_PER_FRAME;

    /** 최대 len 바이트를 dst에 복사하고 복사한 바이트 수를 돌려준다. 데이터가 없으면 0. */
    int read(byte[] dst, int off, int len);

    /** 더 이상 새 데이터가 들어오지 않으면 true. */
    boolean isEnded();

    /** 지금 즉시 읽을 수 있는 바이트 수. */
    int available();

    @Override
    default void close() {}
}
