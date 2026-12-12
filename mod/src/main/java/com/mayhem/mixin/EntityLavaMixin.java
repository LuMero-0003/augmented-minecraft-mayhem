package com.mayhem.mixin;

import com.mayhem.mobility.LavaSwim;
import net.minecraft.tags.FluidTags;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 용암 수영(LavaSwim, 화산태생): 용암에 닿아도 불붙지 않고 용암 피해를 받지 않는다.
 * 용암을 물로 판정한다(2026-12-13 결정): 물에 있는지·물속인지가 용암에서도 참이라 물 증강
 * (돌고래 지느러미·바다의 축복 등)과 수영 자세가 용암에서도 그대로 동작한다. 서버·클라이언트 공용.
 * 숨(익사)은 눈이 실제 물에 있을 때만 줄어든다(isEyeInFluid는 바꾸지 않음).
 */
@Mixin(Entity.class)
public abstract class EntityLavaMixin {
	@Inject(method = {"lavaHurt", "lavaIgnite"}, at = @At("HEAD"), cancellable = true)
	private void mayhem$lavaImmune(CallbackInfo ci) {
		if (LavaSwim.has((Entity) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "isInWater", at = @At("RETURN"), cancellable = true)
	private void mayhem$lavaIsWater(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (!cir.getReturnValueZ() && LavaSwim.has(self) && self.isInLava()) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isUnderWater", at = @At("RETURN"), cancellable = true)
	private void mayhem$underLava(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (!cir.getReturnValueZ() && LavaSwim.has(self) && self.isEyeInFluid(FluidTags.LAVA)) {
			cir.setReturnValue(true);
		}
	}

	/** 수영 가능한 액체: 용암도 물처럼 수영(달리기 키)을 유지한다. */
	@Inject(method = "isInSwimmableLiquid", at = @At("RETURN"), cancellable = true)
	private void mayhem$swimInLava(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (!cir.getReturnValueZ() && LavaSwim.has(self) && self.isInLava()) {
			cir.setReturnValue(true);
		}
	}

	/** 수영 시작 조건(눈이 물속·발밑 칸이 물)을 용암에도 적용한다. */
	@WrapOperation(method = "updateSwimming", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean mayhem$startSwimEye(Entity self, TagKey<Fluid> tag, Operation<Boolean> original) {
		return original.call(self, tag) || (LavaSwim.has(self) && original.call(self, FluidTags.LAVA));
	}

	@WrapOperation(method = "updateSwimming", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean mayhem$startSwimBlock(FluidState state, TagKey<Fluid> tag, Operation<Boolean> original) {
		return original.call(state, tag)
				|| (LavaSwim.has((Entity) (Object) this) && original.call(state, FluidTags.LAVA));
	}

	/** 낙하 거리: 물처럼 용암에 들어가면 0(바닐라 용암은 절반). */
	@WrapOperation(method = "updateFallDistanceAndCheckFallDamage", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/EntityFluidInteraction;getFallDistanceMultiplier()F"))
	private float mayhem$lavaBreaksFall(EntityFluidInteraction fluids, Operation<Float> original) {
		Entity self = (Entity) (Object) this;
		return LavaSwim.has(self) && self.isInLava() ? 0F : original.call(fluids);
	}
}
