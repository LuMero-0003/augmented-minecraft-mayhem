package com.mayhem.mixin;

import com.mayhem.game.GameState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 배틀로얄 모드에서는 server.properties의 spawn-protection과 관계없이 스폰 근처도 부수고 설치할 수 있다. */
@Mixin(DedicatedServer.class)
public abstract class SpawnProtectionMixin {
	@Inject(method = "isUnderSpawnProtection", at = @At("HEAD"), cancellable = true)
	private void mayhem$noSpawnProtection(ServerLevel level, BlockPos pos, Player player, CallbackInfoReturnable<Boolean> cir) {
		if (GameState.get(level.getServer()).battleRoyale()) {
			cir.setReturnValue(false);
		}
	}
}
