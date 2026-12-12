package com.mayhem.client.mixin;

import com.mayhem.client.mobility.MovementPerksClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 높이뛰기: 내 플레이어가 땅에서 뛸 때 충전된 만큼 점프 속도를 키운다(MovementPerksClient). */
@Mixin(LivingEntity.class)
public abstract class LocalPlayerJumpMixin {
	@Inject(method = "jumpFromGround", at = @At("TAIL"))
	private void mayhem$crouchLeap(CallbackInfo ci) {
		if (!((Object) this instanceof LocalPlayer player)) {
			return;
		}
		float scale = MovementPerksClient.consumeJumpScale(player);
		if (scale > 1F) {
			Vec3 motion = player.getDeltaMovement();
			player.setDeltaMovement(motion.x, motion.y * scale, motion.z);
		}
	}
}
