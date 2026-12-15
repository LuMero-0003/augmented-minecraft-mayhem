package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 연금술사: 잔류 구름이 효과를 줄 때 만든 플레이어 표시. */
@Mixin(AreaEffectCloud.class)
public abstract class AreaEffectCloudMixin {
	@Unique
	private ServerPlayer mayhem$previous;
	/** 이 구름이 성수로 이미 회복시킨 대상 */
	@Unique
	private final java.util.Set<java.util.UUID> mayhem$healed = new java.util.HashSet<>();

	@Inject(method = "serverTick", at = @At("HEAD"))
	private void mayhem$tickStart(ServerLevel level, CallbackInfo ci) {
		mayhem$previous = Alchemy.push(((AreaEffectCloud) (Object) this).getOwner());
		Alchemy.thrown(mayhem$healed);
	}

	@Inject(method = "serverTick", at = @At("RETURN"))
	private void mayhem$tickEnd(ServerLevel level, CallbackInfo ci) {
		Alchemy.pop(mayhem$previous);
		mayhem$previous = null;
		Alchemy.thrown(null);
	}

	/** 성수: 아군에게 해로운 즉시 효과를 막는다 */
	@com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "serverTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/effect/MobEffect;applyInstantaneousEffect(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;"
					+ "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/LivingEntity;ID)V"))
	private boolean mayhem$holyInstant(MobEffect effect, ServerLevel level, Entity source, Entity owner, LivingEntity target, int amplifier,
			double scale) {
		return Alchemy.allowInstant(target, effect);
	}
}
