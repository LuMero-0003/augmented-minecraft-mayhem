package com.mayhem.mixin;

import com.mayhem.combat.Archery;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 궁수: 화살 중력 배율(동기화 첨부, 양쪽 사이드)과 튕김(서버 판정, 클라이언트 예측)·튕기는 화살의 사수 무시. */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
	@Inject(method = "getDefaultGravity", at = @At("RETURN"), cancellable = true)
	private void mayhem$gravity(CallbackInfoReturnable<Double> cir) {
		double scale = Archery.gravityScale((AbstractArrow) (Object) this);
		if (scale != 1) {
			cir.setReturnValue(cir.getReturnValue() * scale);
		}
	}

	@Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
	private void mayhem$ignoreOwner(net.minecraft.world.entity.Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (Archery.ignoresOwner((AbstractArrow) (Object) this, entity)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "onHitBlock", at = @At("HEAD"), cancellable = true)
	private void mayhem$bounce(BlockHitResult hit, CallbackInfo ci) {
		if (Archery.bounce((AbstractArrow) (Object) this, hit)) {
			ci.cancel();
		}
	}
}
