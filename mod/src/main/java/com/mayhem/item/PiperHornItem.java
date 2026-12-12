package com.mayhem.item;

import com.mayhem.pet.PiedPiper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** 피리 부는 사나이의 뿔피리: 사용하면 {@link PiedPiper#blow}, 재사용 대기 = 유인 시간. */
public class PiperHornItem extends Item {
	public PiperHornItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player instanceof ServerPlayer serverPlayer) {
			PiedPiper.blow(serverPlayer);
		}
		player.getCooldowns().addCooldown(stack, PiedPiper.LURE_TICKS);
		return InteractionResult.SUCCESS;
	}
}
