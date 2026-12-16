package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 연금술사: 마신 물약의 사용자 표시와 절약. */
@Mixin(PotionContents.class)
public abstract class PotionContentsMixin {
	@Unique
	private static final ThreadLocal<ServerPlayer> mayhem$previous = new ThreadLocal<>();

	@Inject(method = "onConsume", at = @At("HEAD"))
	private void mayhem$drinkStart(Level level, LivingEntity user, ItemStack stack, Consumable consumable, CallbackInfo ci) {
		if (level.isClientSide()) {
			return;
		}
		mayhem$previous.set(Alchemy.push(user));
		if (stack.getItem() instanceof PotionItem && user instanceof ServerPlayer player && Alchemy.save(player)) {
			Alchemy.refundDrink(player, stack);
		}
	}

	@Inject(method = "onConsume", at = @At("RETURN"))
	private void mayhem$drinkEnd(Level level, LivingEntity user, ItemStack stack, Consumable consumable, CallbackInfo ci) {
		if (!level.isClientSide()) {
			Alchemy.pop(mayhem$previous.get());
			mayhem$previous.remove();
		}
	}

	/** 연금술사 3: 내가 마신 물약의 즉시 피해도 받지 않는다 */
	@com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "lambda$applyToLivingEntity$0", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/effect/MobEffect;applyInstantaneousEffect(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;"
					+ "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/LivingEntity;ID)V"))
	private static boolean mayhem$selfInstant(net.minecraft.world.effect.MobEffect effect, net.minecraft.server.level.ServerLevel level,
			net.minecraft.world.entity.Entity source, net.minecraft.world.entity.Entity owner, LivingEntity target, int amplifier, double scale) {
		return Alchemy.allowInstant(target, effect);
	}
}
