package com.mayhem.client.mixin;

import com.mayhem.client.EspClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ESP 대상 엔티티를 발광(벽 너머 테두리)으로 그린다. */
@Mixin(Minecraft.class)
public abstract class MinecraftGlowingMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void mayhem$esp(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (EspClient.glowing(entity) || com.mayhem.client.ScoutClient.glowing(entity)) {
			cir.setReturnValue(true);
		}
	}
}
