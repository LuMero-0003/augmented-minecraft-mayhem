package com.mayhem.item;

import com.mayhem.augment.CombatTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelData;

/** 귀환 주문서(2026-12-13): 2초 동안 읽으면 스폰 지점(침대·정박기가 없으면 월드 스폰)으로. 전투 중에는 쓸 수 없다. 1회용. */
public class RecallScrollItem extends Item {
	public static final int USE_TICKS = 40;

	public RecallScrollItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer && CombatTracker.inCombat(serverPlayer)) {
			serverPlayer.sendSystemMessage(Component.translatable("mayhem.recall.in_combat"), true);
			return InteractionResult.FAIL;
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return USE_TICKS;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.BOW;
	}

	@Override
	public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
		if (level instanceof ServerLevel serverLevel && remaining % 4 == 0) {
			serverLevel.sendParticles(ParticleTypes.PORTAL, entity.getX(), entity.getY() + 1, entity.getZ(), 6, 0.4, 0.6, 0.4, 0.1);
		}
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
		if (!(entity instanceof ServerPlayer player)) {
			return stack;
		}
		if (CombatTracker.inCombat(player)) {
			player.sendSystemMessage(Component.translatable("mayhem.recall.in_combat"), true);
			return stack;
		}
		var config = player.getRespawnConfig();
		LevelData.RespawnData data = config != null ? config.respawnData() : player.level().getServer().getRespawnData();
		ServerLevel target = player.level().getServer().getLevel(data.dimension());
		if (target == null) {
			return stack;
		}
		BlockPos pos = data.pos();
		if (config == null) {
			pos = target.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
		}
		player.teleportTo(target, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, java.util.Set.of(), player.getYRot(),
				player.getXRot(), true);
		target.playSound(null, pos, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1F, 1F);
		target.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 40, 0.4, 0.8, 0.4, 0.05);
		stack.consume(1, player);
		return stack;
	}
}