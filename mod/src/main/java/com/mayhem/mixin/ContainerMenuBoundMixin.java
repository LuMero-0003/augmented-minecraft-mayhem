package com.mayhem.mixin;

import com.mayhem.item.BoundItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 귀속 아이템을 플레이어 인벤토리 밖으로 옮기거나 버리는 클릭을 막는다(양쪽 사이드). */
@Mixin(AbstractContainerMenu.class)
public abstract class ContainerMenuBoundMixin {
	@Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
	private void mayhem$bound(int slotId, int button, ContainerInput input, Player player, CallbackInfo ci) {
		if (BoundItems.blocksClick((AbstractContainerMenu) (Object) this, slotId, button, input, player)) {
			ci.cancel();
		}
	}
}
