package com.mayhem.mixin;

import com.mayhem.gear.Blacksmith;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 대장장이 2단계: 내구도 소모를 확률로 무시(바닐라 내구성 계산 뒤). */
@Mixin(ItemStack.class)
public abstract class ItemDurabilityMixin {
	@Inject(method = "processDurabilityChange", at = @At("RETURN"), cancellable = true)
	private void mayhem$saveDurability(int amount, ServerLevel level, ServerPlayer player, CallbackInfoReturnable<Integer> cir) {
		if (player != null && ((ItemStack) (Object) this).is(net.minecraft.tags.ItemTags.PICKAXES)
				&& com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.PICKAXE_UNBREAKABLE) > 0) {
			cir.setReturnValue(0); // 광신: 곡괭이 내구도가 닳지 않음
			return;
		}
		int saved = Blacksmith.saveDurability(cir.getReturnValue(), player, level.getRandom());
		if (saved != cir.getReturnValue()) {
			cir.setReturnValue(saved);
		}
	}
}
