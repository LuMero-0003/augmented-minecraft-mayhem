package com.mayhem.mixin;

import com.mayhem.item.BoundItems;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Q로 손에 든 귀속 아이템을 버리지 못하게 한다. 클라이언트가 미리 지운 칸은 다시 보낸다. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerBoundMixin {
	@Inject(method = "drop(Z)V", at = @At("HEAD"), cancellable = true)
	private void mayhem$keepBound(boolean all, CallbackInfo ci) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		if (BoundItems.isBound(player.getInventory().getSelectedItem())) {
			ci.cancel();
			player.containerMenu.sendAllDataToRemote();
			BoundItems.notify(player);
		}
	}
}
