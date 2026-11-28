package com.gradientnick.musiczone.client;

import net.minecraft.client.resource.language.I18n;

/**
 * 화면·채팅 문구 번역. 키는 "musiczone." 뒤 부분만 넘긴다.
 * 문구는 assets/musiczone/lang/en_us.json·ko_kr.json 에 있고 게임 언어 설정을 따른다(없는 언어는 영어).
 * 형식은 String.format: %s, 순서를 바꿀 땐 %1$s, 글자 % 는 %%.
 */
public final class Lang {
    public static final String PREFIX = "musiczone.";

    private Lang() {}

    public static String t(String key, Object... args) {
        return I18n.translate(PREFIX + key, args);
    }

    public static String onOff(boolean value) {
        return t(value ? "common.on" : "common.off");
    }
}
