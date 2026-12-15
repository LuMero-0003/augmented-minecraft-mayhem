package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 연금술사: 투척 물약을 던진 플레이어 표시와 범위 배율. */
@Mixin(AbstractThrownPotion.class)
public abstract class ThrownPotionMixin {
	@Unique
	private ServerPlayer mayhem$previous;

	@Inject(method = "onHit", at = @At("HEAD"))
	private void mayhem$hitStart(HitResult hit, CallbackInfo ci) {
		AbstractThrownPotion self = (AbstractThrownPotion) (Object) this;
		if (!self.level().isClientSide()) {
			mayhem$previous = Alchemy.push(self.getOwner() instanceof LivingEntity owner ? owner : null);
			Alchemy.thrown(new java.util.HashSet<>());
		}
	}

	@Inject(method = "onHit", at = @At("RETURN"))
	private void mayhem$hitEnd(HitResult hit, CallbackInfo ci) {
		if (!((AbstractThrownPotion) (Object) this).level().isClientSide()) {
			Alchemy.pop(mayhem$previous);
			Alchemy.thrown(null);
			mayhem$previous = null;
		}
	}

	@ModifyConstant(method = "affectEntitiesAround", constant = {@Constant(doubleValue = 4.0), @Constant(doubleValue = 2.0)})
	private double mayhem$area(double value) {
		return value * Alchemy.radiusScale(((AbstractThrownPotion) (Object) this).getOwner());
	}

	@ModifyConstant(method = "affectEntitiesAround", constant = @Constant(doubleValue = 16.0))
	private double mayhem$areaSq(double value) {
		double scale = Alchemy.radiusScale(((AbstractThrownPotion) (Object) this).getOwner());
		return value * scale * scale;
	}
}
