package com.mayhem.mixin;

import com.mayhem.augment.AugmentXpSources;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 발전과제가 이번 award 호출로 처음 완료되었을 때 증강 경험치를 지급한다. */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
	@Shadow
	private ServerPlayer player;

	@Unique
	private boolean mayhem$wasDone;

	@Shadow
	public abstract AdvancementProgress getOrStartProgress(AdvancementHolder advancement);

	@Inject(method = "award", at = @At("HEAD"))
	private void mayhem$rememberProgress(AdvancementHolder advancement, String criterion,
			CallbackInfoReturnable<Boolean> cir) {
		mayhem$wasDone = getOrStartProgress(advancement).isDone();
	}

	@Inject(method = "award", at = @At("RETURN"))
	private void mayhem$grantXp(AdvancementHolder advancement, String criterion, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && !mayhem$wasDone && getOrStartProgress(advancement).isDone()) {
			AugmentXpSources.onAdvancementDone(player, advancement);
		}
	}
}
