package com.mayhem.item;

import com.mayhem.Mayhem;
import com.mayhem.combat.Cleric;
import com.mayhem.combat.TimedModifiers;
import com.mayhem.skill.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;

/**
 * 떠돌이 음유시인의 수금(2026-12-13): 우클릭을 누르고 있는 동안 연주. 1초마다 {@link #RADIUS}칸 안 아군(자신·동물 포함)에게
 * 재생 I 3초와 흡수 ½칸(최대 {@link #MAX_ABSORPTION}칸). 흡수 상한은 연주 뒤 3초 동안 유지되는 최대 흡수 모디파이어로 둔다.
 */
public class BardLyreItem extends Item {
	public static final double RADIUS = 8;
	public static final float MAX_ABSORPTION = 6F;

	public BardLyreItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.TOOT_HORN;
	}

	@Override
	public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
		if (!(entity instanceof ServerPlayer player)) {
			return;
		}
		int used = getUseDuration(stack, entity) - remaining;
		if (used % 10 == 0) {
			float pitch = (float) Math.pow(2, (player.getRandom().nextInt(13) - 6) / 12.0);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_LYRE, SoundSource.PLAYERS, 0.9F, pitch);
			player.level().sendParticles(ParticleTypes.NOTE, player.getX(), player.getY() + 2.1, player.getZ(), 1, 0.4, 0.1, 0.4, 1);
		}
		if (used % 20 != 0) {
			return;
		}
		for (LivingEntity ally : Cleric.allies(player, RADIUS)) {
			ally.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 0), player);
			TimedModifiers.apply(ally, Attributes.MAX_ABSORPTION, Mayhem.id("bard_lyre"), MAX_ABSORPTION,
					AttributeModifier.Operation.ADD_VALUE, 60);
			// 다른 효과로 이미 더 많으면 깎지 않는다
			if (ally.getAbsorptionAmount() < MAX_ABSORPTION) {
				ally.setAbsorptionAmount(Math.min(MAX_ABSORPTION, ally.getAbsorptionAmount() + 1));
			}
			player.level().sendParticles(ParticleTypes.NOTE, ally.getX(), ally.getY() + ally.getBbHeight() + 0.4, ally.getZ(), 2, 0.3,
					0.1, 0.3, 1);
		}
	}
}