package com.gradientnick.musiczone.client.pack;

import com.gradientnick.musiczone.client.Lang;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 트랙 문자열의 구간 표기. 음원 뒤에 {@code #시작} 또는 {@code #시작-끝}을 붙인다.
 * 시간은 초(90), 분:초(1:30), 시:분:초(1:02:03), 소수점(30.5) 허용.
 * 예) local:노래.mp3#30 → 30초부터, https://...#1:00-2:30 → 1분~2분30초 구간만.
 *
 * @param source  구간 표기를 뗀 원래 음원 문자열
 * @param startMs 시작 위치(ms), 없으면 0
 * @param endMs   끝 위치(ms), 없으면 -1
 */
public record TrackSpec(String source, long startMs, long endMs) {
    private static final Pattern FRAGMENT = Pattern.compile(
            "#(\\d+(?::\\d{1,2}){0,2}(?:\\.\\d+)?)(?:-(\\d+(?::\\d{1,2}){0,2}(?:\\.\\d+)?))?$");

    public static TrackSpec parse(String raw) {
        if (raw == null) return new TrackSpec("", 0, -1);
        Matcher m = FRAGMENT.matcher(raw);
        if (!m.find()) return new TrackSpec(raw, 0, -1);
        long start = parseTime(m.group(1));
        long end = m.group(2) != null ? parseTime(m.group(2)) : -1;
        return new TrackSpec(raw.substring(0, m.start()), start, end);
    }

    /** 구간 표기만 뗀 음원 문자열. */
    public static String stripFragment(String raw) {
        return parse(raw).source;
    }

    public boolean hasSegment() {
        return startMs > 0 || endMs >= 0;
    }

    /** 잘못된 구간이면 이유, 아니면 null. */
    public String validate() {
        if (endMs >= 0 && endMs <= startMs) return Lang.t("track.segment_invalid");
        return null;
    }

    public String describe() {
        if (!hasSegment()) return "";
        if (endMs < 0) return Lang.t("track.from", format(startMs));
        return format(startMs) + "~" + format(endMs);
    }

    /** "90", "1:30", "1:02:03", "12.5" → ms. 형식이 틀리면 NumberFormatException. */
    public static long parseTime(String text) {
        String[] parts = text.split(":");
        double seconds = 0;
        for (String p : parts) seconds = seconds * 60 + Double.parseDouble(p);
        return Math.round(seconds * 1000);
    }

    public static String format(long ms) {
        long totalSec = ms / 1000;
        long h = totalSec / 3600, m = (totalSec % 3600) / 60, s = totalSec % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }
}
