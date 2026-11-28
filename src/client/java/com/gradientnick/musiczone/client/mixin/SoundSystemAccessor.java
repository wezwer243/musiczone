package com.gradientnick.musiczone.client.mixin;

import net.minecraft.client.sound.Channel;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** 사운드 인스턴스 → 재생 소스. 클라이언트 스레드에서만 읽는다 (SoundSystem 도 그렇게 쓴다). */
@Mixin(SoundSystem.class)
public interface SoundSystemAccessor {
    @Accessor("sources")
    Map<SoundInstance, Channel.SourceManager> musiczone$getSources();
}
