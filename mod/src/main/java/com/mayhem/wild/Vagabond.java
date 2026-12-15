package com.mayhem.wild;

import com.mayhem.augment.CombatTracker;
import com.mayhem.augment.Conditions;
import com.mayhem.augment.ModAttributes;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.phys.Vec3;

/**
 * 방랑자(2026-12-14, 동기화 속성 {@code vagabond}): 밤에 웅크린 채 빈손으로 블록을 우클릭하면 그 자리에서 잔다(침대 없이 밤 넘기기에 포함).
 * 바닐라는 잠든 자리에 침대가 없으면 깨우므로 mixin/LivingEntityBedMixin이 이 속성이 있으면 침대 검사를 통과시킨다. 전투 중에는 못 잔다.
 */
public final class Vagabond {
	private Vagabond() {
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()
					|| !(player instanceof ServerPlayer server) || ModAttributes.value(server, ModAttributes.VAGABOND) <= 0
					|| server.isSleeping() || level.getBlockState(hit.getBlockPos()).getBlock() instanceof AbstractBedBlock) {
				return InteractionResult.PASS;
			}
			if (Conditions.day(server) || !server.onGround() || CombatTracker.inCombat(server)) {
				server.sendSystemMessage(Component.translatable("mayhem.vagabond.cannot_sleep"), true);
				return InteractionResult.PASS;
			}
			sleep(server);
			return InteractionResult.SUCCESS;
		});
	}

	/**
	 * 침대 없이 그 자리에서 잠든다. 26.4 {@code LivingEntity.startSleeping}은 그 자리 블록이 침대가 아니면 아무것도 하지 않고
	 * false를 돌려주므로 같은 처리를 직접 한다(잠든 시간도 0부터: 남아 있으면 밤이 바로 넘어간다).
	 */
	public static void sleep(ServerPlayer player) {
		if (player.isPassenger()) {
			player.stopRiding();
		}
		((com.mayhem.mixin.PlayerSleepAccessor) player).mayhem$setSleepCounter(0);
		player.setPose(Pose.SLEEPING);
		player.setSleepingPos(player.blockPosition());
		player.setDeltaMovement(Vec3.ZERO);
		player.needsSync = true;
		player.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
		player.level().updateSleepingPlayerList();
	}

	/** LivingEntityBedMixin: 침대 없이 자는 방랑자 */
	public static boolean sleepsAnywhere(LivingEntity entity) {
		return entity instanceof Player && ModAttributes.value(entity, ModAttributes.VAGABOND) > 0;
	}
}
