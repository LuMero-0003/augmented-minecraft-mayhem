package com.mayhem.client.mixin;

import com.mayhem.client.EnchantRevealClient;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 마법 해킹: 칸 툴팁의 단서("인챈트 . . . ?")를 부여될 인챈트 전체로 바꾼다. */
@Mixin(EnchantmentScreen.class)
public abstract class EnchantmentScreenMixin {
	@Inject(method = "getClue", at = @At("HEAD"), cancellable = true)
	private void mayhem$reveal(int slot, CallbackInfoReturnable<Component> cir) {
		Component full = EnchantRevealClient.get(slot);
		if (full != null) {
			cir.setReturnValue(full);
		}
	}
}
