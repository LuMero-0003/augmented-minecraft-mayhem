package com.mayhem.alchemy;

import com.mayhem.augment.ModAttributes;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * 포션 주사위 {@code mayhem:potion_dice} &gt; 0: {@link #PERIOD} tick마다 무작위 상태 효과 I을 {@link #DURATION} tick.
 * 즉시 효과(치유 등)는 1번 적용. 흉조 계열(흉조·습격 징조·시련 징조)·공중 부양·즉시 피해·위더는 뽑지 않는다.
 */
public final class PotionDice {
	public static final int PERIOD = 200;
	public static final int DURATION = 100;
	private static final List<Holder<MobEffect>> EXCLUDED = List.of(MobEffects.BAD_OMEN, MobEffects.RAID_OMEN,
			MobEffects.TRIAL_OMEN, MobEffects.LEVITATION, MobEffects.INSTANT_DAMAGE, MobEffects.WITHER);

	private PotionDice() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive() && !player.isSpectator() && ModAttributes.value(player, ModAttributes.POTION_DICE) > 0) {
					roll(player);
				}
			}
		});
	}

	public static Holder<MobEffect> roll(ServerPlayer player) {
		List<Holder.Reference<MobEffect>> pool = BuiltInRegistries.MOB_EFFECT.listElements()
				.filter(effect -> EXCLUDED.stream().noneMatch(excluded -> excluded.is(effect.key()))).toList();
		Holder<MobEffect> effect = pool.get(player.getRandom().nextInt(pool.size()));
		if (effect.value().isInstantaneous()) {
			effect.value().applyInstantaneousEffect(player.level(), null, null, player, 0, 1.0);
		} else {
			player.addEffect(new MobEffectInstance(effect, DURATION, 0));
		}
		return effect;
	}
}
