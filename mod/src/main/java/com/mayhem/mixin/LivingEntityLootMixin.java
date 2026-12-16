package com.mayhem.mixin;

import com.mayhem.combat.Hunter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 사냥꾼·무두장이·박제사: 바닐라 전리품·경험치 드롭 뒤에 추가로 굴린다(combat/Hunter). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityLootMixin {
	@Unique
	private static boolean mayhem$rolling;

	@Shadow
	protected abstract void dropFromLootTable(ServerLevel level, DamageSource source, boolean playerKilled);

	@Inject(method = "dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;Z)V",
			at = @At("TAIL"))
	private void mayhem$extraLoot(ServerLevel level, DamageSource source, boolean playerKilled, CallbackInfo ci) {
		if (mayhem$rolling) {
			return;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		Hunter.extraBossDrop(self, level, source);
		int extra = Hunter.extraRolls(self, level, source);
		int tanner = Hunter.tannerRolls(self, level, source);
		if (extra <= 0 && tanner <= 0) {
			return;
		}
		mayhem$rolling = true;
		try {
			for (int i = 0; i < extra; i++) {
				dropFromLootTable(level, source, playerKilled);
			}
			var table = self.getLootTable();
			for (int i = 0; i < tanner && table.isPresent(); i++) {
				self.dropFromLootTable(level, source, playerKilled, table.get(), stack -> {
					if (stack.is(Hunter.TANNER_DROPS)) {
						self.spawnAtLocation(level, stack);
					}
				});
			}
		} finally {
			mayhem$rolling = false;
		}
	}

	@Inject(method = "dropExperience", at = @At("TAIL"))
	private void mayhem$extraExperience(ServerLevel level, Entity killer, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (Hunter.doubleExperience(self, level, killer)) {
			ExperienceOrb.award(level, self.position(), self.getExperienceReward(level, killer));
		}
	}
}