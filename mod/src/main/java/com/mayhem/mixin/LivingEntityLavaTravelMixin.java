package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.mobility.LavaSwim;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 용암 수영(LavaSwim): 용암 안 이동을 물 이동 계산으로 바꾼다.
 * 돌고래의 가호 II 이상(종족 4단계 돌고래 지느러미): 물 속 가속을 단계마다 +50%(바닐라는 단계를 보지 않는다).
 * 이동은 클라이언트도 계산하므로 서버·클라이언트 공용.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityLavaTravelMixin {
	@Shadow
	protected abstract void travelInWater(Vec3 input, double baseGravity, boolean isFalling, double oldY);

	@WrapOperation(method = "travelInFluid", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;travelInLava(Lnet/minecraft/world/phys/Vec3;DZD)V"))
	private void mayhem$swimInLava(LivingEntity self, Vec3 input, double baseGravity, boolean isFalling, double oldY,
			Operation<Void> original) {
		if (LavaSwim.has(self)) {
			travelInWater(input, baseGravity, isFalling, oldY);
		} else {
			original.call(self, input, baseGravity, isFalling, oldY);
		}
	}

	@ModifyArg(method = "travelInWater", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"), index = 0)
	private float mayhem$dolphinsGraceLevel(float speed) {
		MobEffectInstance grace = ((LivingEntity) (Object) this).getEffect(MobEffects.DOLPHINS_GRACE);
		return grace != null && grace.getAmplifier() > 0 ? speed * (1 + 0.5F * grace.getAmplifier()) : speed;
	}
}
