package com.mayhem.mixin;

import com.mayhem.pet.Companions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 울프 라이더: 말처럼 조종(WASD·시선 회전·점프). 조종은 탑승한 클라이언트가 계산한다. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityRidingMixin {
	@Inject(method = "tickRidden", at = @At("HEAD"), cancellable = true)
	private void mayhem$steer(Player player, Vec3 input, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!Companions.rideable(self)) {
			return;
		}
		self.setYRot(player.getYRot());
		self.setXRot(player.getXRot() * 0.5F);
		self.yRotO = self.getYRot();
		self.yBodyRot = self.getYRot();
		self.yHeadRot = self.getYRot();
		if (((LivingEntityJumpAccessor) player).mayhem$jumping() && self.onGround()) {
			self.jumpFromGround();
		}
		ci.cancel();
	}

	@Inject(method = "getRiddenInput", at = @At("HEAD"), cancellable = true)
	private void mayhem$input(Player player, Vec3 input, CallbackInfoReturnable<Vec3> cir) {
		if (Companions.rideable((LivingEntity) (Object) this)) {
			float forward = player.zza <= 0 ? player.zza * 0.25F : player.zza;
			cir.setReturnValue(new Vec3(player.xxa * 0.5F, 0, forward));
		}
	}

	@Inject(method = "getRiddenSpeed", at = @At("HEAD"), cancellable = true)
	private void mayhem$speed(Player player, CallbackInfoReturnable<Float> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (Companions.rideable(self)) {
			cir.setReturnValue((float) self.getAttributeValue(Attributes.MOVEMENT_SPEED));
		}
	}
}
