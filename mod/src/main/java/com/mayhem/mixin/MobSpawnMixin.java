package com.mayhem.mixin;

import com.mayhem.monster.MonsterAugments;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 새로 스폰되는 몹에 몬스터 진영 증강을 맞춘다(청크 로딩은 MonsterFactionApply의 엔티티 로드). */
@Mixin(Mob.class)
public abstract class MobSpawnMixin {
	@Inject(method = "finalizeSpawn", at = @At("RETURN"))
	private void mayhem$rollMonsterAugments(ServerLevelAccessor level, DifficultyInstance difficulty,
			EntitySpawnReason reason, SpawnGroupData groupData, CallbackInfoReturnable<SpawnGroupData> cir) {
		com.mayhem.augment.MobXp.onSpawn((Mob) (Object) this, reason);
		com.mayhem.monster.MonsterFactionApply.sync((Mob) (Object) this);
	}
}
