package com.mayhem.mixin;

import com.mayhem.combat.Swordsman;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 천둥 1단계: 자신이 일으킨 낙뢰에 맞지 않는다(피해·점화 모두). */
@Mixin(Entity.class)
public abstract class EntityThunderMixin {
	@Inject(method = "thunderHit", at = @At("HEAD"), cancellable = true)
	private void mayhem$ownLightning(ServerLevel level, LightningBolt bolt, CallbackInfo ci) {
		if (Swordsman.immuneToLightning((Entity) (Object) this, bolt)) {
			ci.cancel();
			return;
		}
		// 내가 일으킨 번개는 내 소환수·길들인 동물을 맞히지 않는다(2026-12-12)
		if (bolt.getCause() != null && (Object) this instanceof net.minecraft.world.entity.LivingEntity living
				&& !((Object) this instanceof net.minecraft.world.entity.player.Player)
				&& bolt.getCause().getUUID().equals(com.mayhem.pet.TamerBonus.owner(living))) {
			ci.cancel();
			return;
		}
		com.mayhem.combat.DamageCredit.noteLightning((Entity) (Object) this, bolt.getCause());
	}
}
