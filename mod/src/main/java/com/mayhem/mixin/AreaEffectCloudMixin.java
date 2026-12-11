package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AreaEffectCloud;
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

	@Inject(method = "serverTick", at = @At("HEAD"))
	private void mayhem$tickStart(ServerLevel level, CallbackInfo ci) {
		mayhem$previous = Alchemy.push(((AreaEffectCloud) (Object) this).getOwner());
	}

	@Inject(method = "serverTick", at = @At("RETURN"))
	private void mayhem$tickEnd(ServerLevel level, CallbackInfo ci) {
		Alchemy.pop(mayhem$previous);
		mayhem$previous = null;
	}
}
