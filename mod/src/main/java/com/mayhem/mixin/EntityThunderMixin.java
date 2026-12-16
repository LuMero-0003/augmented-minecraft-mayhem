package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mayhem.combat.Swordsman;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;

/**
 * 천둥 1단계: 자신이 일으킨 낙뢰에 맞지 않는다(피해·점화 모두).
 * 플레이어가 일으킨 낙뢰는 직전 타격의 무적 시간에 막히지 않는다(낙뢰 하나가 같은 대상을 두 번 맞히지는 않음).
 */
@Mixin(Entity.class)
public abstract class EntityThunderMixin {
	@WrapMethod(method = "thunderHit")
	private void mayhem$ownLightning(ServerLevel level, LightningBolt bolt, Operation<Void> original) {
		if (Swordsman.immuneToLightning((Entity) (Object) this, bolt)) {
			return;
		}
		// 내가 일으킨 번개는 내 소환수·길들인 동물을 맞히지 않는다(2026-12-12)
		if (bolt.getCause() != null && (Object) this instanceof net.minecraft.world.entity.LivingEntity living
				&& !((Object) this instanceof net.minecraft.world.entity.player.Player)
				&& bolt.getCause().getUUID().equals(com.mayhem.pet.TamerBonus.owner(living))) {
			return;
		}
		com.mayhem.combat.DamageCredit.noteLightning((Entity) (Object) this, bolt.getCause());
		com.mayhem.combat.Storm.strike((Entity) (Object) this, bolt, () -> original.call(level, bolt));
	}
}
