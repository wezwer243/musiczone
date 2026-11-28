package com.gradientnick.musiczone.client.mixin;

import com.gradientnick.musiczone.client.ZoneMusicClient;
import net.minecraft.client.sound.MusicTracker;
import net.minecraft.client.sound.SoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 바닐라 배경음악 차단. 설정(vanillaMusic)과 현재 구역 상태에 따라
 * MusicTracker.tick()을 통째로 건너뛰어 새 곡 선택을 막고, 재생 중이던 곡은 멈춘다.
 * 효과음·주크박스 등 다른 사운드에는 영향이 없다.
 */
@Mixin(MusicTracker.class)
public abstract class MusicTrackerMixin {
    @Shadow
    private SoundInstance current;

    @Shadow
    public abstract void stop();

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void zonemusic$blockVanillaMusic(CallbackInfo ci) {
        ZoneMusicClient mod = ZoneMusicClient.get();
        if (mod == null || !mod.shouldBlockVanillaMusic()) return;
        if (current != null) {
            stop();
        }
        ci.cancel();
    }
}
