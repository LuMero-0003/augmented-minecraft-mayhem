package com.mayhem.mixin;

import com.mayhem.item.BoundItems;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 귀속 아이템은 번들에 넣을 수 없다(번들째 넘겨주기 방지). */
@Mixin(BundleContents.class)
public abstract class BundleBoundMixin {
	@Inject(method = "canItemBeInBundle", at = @At("HEAD"), cancellable = true)
	private static void mayhem$bound(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (BoundItems.isBound(stack)) {
			cir.setReturnValue(false);
		}
	}
}
