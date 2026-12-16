package com.mayhem.mixin;

import com.mayhem.augment.ModAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 사다리타기 {@code mayhem:climb_speed}(동기화): 사다리·덩굴을 오르는 속도 × (1 + 값). 이동은 클라이언트가 계산한다. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbSpeedMixin {
	@Inject(method = "handleRelativeFrictionAndCalculateMovement", at = @At("RETURN"), cancellable = true)
	private void mayhem$climbFaster(Vec3 input, float friction, CallbackInfoReturnable<Vec3> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		Vec3 movement = cir.getReturnValue();
		if (!(self instanceof Player) || movement.y <= 0 || !self.onClimbable()) {
			return;
		}
		double bonus = ModAttributes.value(self, ModAttributes.CLIMB_SPEED);
		if (ModAttributes.value(self, ModAttributes.WALL_CLIMB) > 0 && !ModAttributes.drawback(self)) {
			// 종족 4단계: 거미 다리의 오르는 속도 1.5배
			bonus += com.mayhem.race.Races.RACE_BOOST - 1;
		}
		if (bonus > 0) {
			cir.setReturnValue(new Vec3(movement.x, movement.y * (1 + bonus), movement.z));
		}
	}
}
