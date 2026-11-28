package com.gradientnick.musiczone.client.mixin;

import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 구역 음악 소스를 OpenAL 수준에서 일시정지·재개하려고 SoundSystem 에 접근. */
@Mixin(SoundManager.class)
public interface SoundManagerAccessor {
    @Accessor("soundSystem")
    SoundSystem musiczone$getSoundSystem();
}
