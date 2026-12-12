package com.mayhem.mixin;

import com.mayhem.item.BoundItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 사망 시 장비를 떨어뜨리기 전에 귀속 아이템을 보관함으로 뺀다(부활 시 BoundItems.restore). */
@Mixin(Player.class)
public abstract class PlayerDeathBoundMixin {
	@Inject(method = "dropEquipment", at = @At("HEAD"))
	private void mayhem$stashBound(ServerLevel level, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) {
			BoundItems.stashOnDeath(player);
			com.mayhem.augment.MiscPassives.stashOnDeath(player);
		}
	}
}
