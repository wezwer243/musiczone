package com.gradientnick.musiczone.client.audio;

/** 0단계 검증용: 지정 주파수 사인파를 정해진 길이만큼 생성한다. */
public final class SinePcmSource implements PcmSource {
    private final double frequency;
    private final long totalFrames;
    private long frame;

    public SinePcmSource(double frequency, double seconds) {
        this.frequency = frequency;
        this.totalFrames = (long) (seconds * SAMPLE_RATE);
    }

    @Override
    public synchronized int read(byte[] dst, int off, int len) {
        int frames = (int) Math.min(len / BYTES_PER_FRAME, totalFrames - frame);
        if (frames <= 0) return 0;
        int i = off;
        for (int f = 0; f < frames; f++, frame++) {
            double t = frame / (double) SAMPLE_RATE;
            // 시작·끝 0.05초 페이드로 클릭 방지
            double env = Math.min(1.0, Math.min(frame, totalFrames - frame) / (0.05 * SAMPLE_RATE));
            short s = (short) (Math.sin(2 * Math.PI * frequency * t) * 0.3 * env * Short.MAX_VALUE);
            for (int c = 0; c < CHANNELS; c++) {
                dst[i++] = (byte) (s & 0xFF);
                dst[i++] = (byte) ((s >> 8) & 0xFF);
            }
        }
        return frames * BYTES_PER_FRAME;
    }

    @Override
    public synchronized boolean isEnded() {
        return frame >= totalFrames;
    }

    @Override
    public synchronized int available() {
        return (int) Math.min(Integer.MAX_VALUE, (totalFrames - frame) * BYTES_PER_FRAME);
    }
}
