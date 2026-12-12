package com.mayhem.mixin;

import com.mayhem.race.Races;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 종족 2단계: 같은 종족 몹이 그 플레이어를 대상으로 잡지 않는다. */
@Mixin(Mob.class)
public abstract class MobTargetMixin {
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void mayhem$racePeace(@Nullable LivingEntity target, CallbackInfo ci) {
		if (target != null && (Races.peaceful((Mob) (Object) this, target) || com.mayhem.music.Musician.lullaby((Mob) (Object) this, target))) {
			ci.cancel();
			return;
		}
		com.mayhem.augment.SimplePassives.onTarget((Mob) (Object) this, target);
	}
}
