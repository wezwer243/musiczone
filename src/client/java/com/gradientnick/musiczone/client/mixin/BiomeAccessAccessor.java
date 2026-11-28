package com.gradientnick.musiczone.client.mixin;

import net.minecraft.world.biome.source.BiomeAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 서버가 보낸 해시 시드를 읽기 위한 접근자.
 * ClientWorld 는 패킷의 해시 시드를 BiomeAccess.hashSeed() 로 한 번 더 해시해 여기에만 보관한다.
 * 같은 월드면 항상 같은 값이므로 월드 식별자로 쓴다.
 */
@Mixin(BiomeAccess.class)
public interface BiomeAccessAccessor {
    @Accessor("seed")
    long zonemusic$seed();
}
