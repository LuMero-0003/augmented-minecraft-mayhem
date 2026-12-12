package com.mayhem.mixin;

import com.mayhem.combat.TimeWarp;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 시간 감속 영역 안 엔티티(플레이어 제외)는 배율만큼만 tick을 돈다(탄 승객도 함께 멈춘다). */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTimeWarpMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void mayhem$timeWarp(Entity entity, CallbackInfo ci) {
		if (TimeWarp.skipTick(entity)) {
			ci.cancel();
		}
	}
}
