package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mayhem.combat.Guards;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** 방어 증강({@link Guards}): 최종 피해, 방패 즉시 방어·모든 방향 방어, 인벤토리 토템. */
@Mixin(LivingEntity.class)
public abstract class GuardDamageMixin {
	@Shadow
	protected ItemStack useItem;

	@ModifyReturnValue(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"))
	private float mayhem$finalDamage(float damage, DamageSource source, float original) {
		return ((LivingEntity) (Object) this).level().isClientSide() ? damage
				: Guards.finalDamage((LivingEntity) (Object) this, source, damage);
	}

	@ModifyReturnValue(method = "getItemBlockingWith", at = @At("RETURN"))
	private @Nullable ItemStack mayhem$instantBlock(@Nullable ItemStack blocking) {
		LivingEntity self = (LivingEntity) (Object) this;
		return blocking == null && self.isUsingItem() && useItem.has(DataComponents.BLOCKS_ATTACKS) && Guards.blocksInstantly(self)
				? useItem : blocking;
	}

	@ModifyArg(method = "applyItemBlocking", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/component/BlocksAttacks;resolveBlockedDamage(Lnet/minecraft/world/damagesource/DamageSource;FD)Ljava/util/Optional;"),
			index = 2)
	private double mayhem$allDirections(double angle) {
		return Guards.perfectGuard((LivingEntity) (Object) this) ? 0 : angle;
	}

	@ModifyReturnValue(method = "checkTotemDeathProtection", at = @At("RETURN"))
	private boolean mayhem$pocketTotem(boolean saved, DamageSource source) {
		return saved || Guards.pocketTotem((LivingEntity) (Object) this, source);
	}
}
