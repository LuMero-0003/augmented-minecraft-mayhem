package com.mayhem.music;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * 붐박스(음악가): 사용 = 현재 음반 재생/정지, 웅크리고 사용 = 다음 음반, 웅크리고 좌클릭 = 이전 음반
 * (클라이언트가 C2S {@code mayhem:boombox_previous}). 처리는 {@link Musician}.
 */
public class BoomboxItem extends Item {
	public BoomboxItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) {
			if (player.isShiftKeyDown()) {
				Musician.change(serverPlayer, player.getItemInHand(hand), 1);
			} else {
				Musician.toggle(serverPlayer, player.getItemInHand(hand));
			}
		}
		return InteractionResult.SUCCESS;
	}
}
