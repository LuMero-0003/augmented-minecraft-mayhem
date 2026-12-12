package com.mayhem.mixin;

import com.mayhem.augment.MiscPassives;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 허수아비: 지켜지는 곳 근처의 토끼는 당근을 먹으러 가지 않는다. */
@Mixin(targets = "net.minecraft.world.entity.animal.rabbit.Rabbit$RaidGardenGoal")
public abstract class RabbitGardenMixin extends MoveToBlockGoal {
	protected RabbitGardenMixin(PathfinderMob mob, double speed, int range) {
		super(mob, speed, range);
	}

	@Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
	private void mayhem$scarecrow(CallbackInfoReturnable<Boolean> cir) {
		if (mob.level() instanceof ServerLevel level && MiscPassives.guarded(level, mob.blockPosition())) {
			cir.setReturnValue(false);
		}
	}
}