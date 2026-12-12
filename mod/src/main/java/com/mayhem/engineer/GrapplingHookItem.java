package com.mayhem.engineer;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** 갈고리 총(기술자): 사용하면 바라보는 블록(최대 {@link #RANGE}칸) 쪽으로 끌려간다. 재사용 {@link #COOLDOWN} tick. */
public class GrapplingHookItem extends Item {
	public static final double RANGE = 28;
	public static final int COOLDOWN = 90;

	public GrapplingHookItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) {
			if (!Engineer.grapple(serverPlayer)) {
				return InteractionResult.FAIL;
			}
			player.getCooldowns().addCooldown(player.getItemInHand(hand), COOLDOWN);
		}
		return InteractionResult.SUCCESS;
	}
}