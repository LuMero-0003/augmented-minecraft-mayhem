package com.mayhem.client.mixin;

import com.mayhem.client.combat.CombatClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 검객 공중 베기: 허공을 휘두를 때(바닐라가 공격 충전을 초기화하기 전) 서버에 알린다. */
@Mixin(Minecraft.class)
public abstract class MinecraftAttackMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void mayhem$airSweep(CallbackInfoReturnable<Boolean> cir) {
		// 지점 지정 스킬 조준 중 좌클릭 = 시전 확정
		if (com.mayhem.client.SkillAimClient.onAttack()) {
			cir.setReturnValue(false);
			return;
		}
		// 붐박스를 들고 웅크린 좌클릭 = 이전 음반(공격·채굴하지 않음)
		if (CombatClient.onBoomboxClick((Minecraft) (Object) this)) {
			cir.setReturnValue(false);
			return;
		}
		CombatClient.onMissSwing((Minecraft) (Object) this);
	}
}
