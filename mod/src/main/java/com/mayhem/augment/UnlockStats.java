package com.mayhem.augment;

import com.mayhem.Mayhem;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageTypes;

/**
 * 에메랄드 증강 획득 조건용 바닐라 사용자 통계(2026-12-14). 조건 JSON은 {@code {"type": "stat", "target": "mayhem:..."}}.
 * <ul>
 * <li>{@code mayhem:fall_to_one}: 최대 체력에서 낙하 피해 한 번으로 체력 1 이하가 되고 살아남음(슈퍼히어로 착지).</li>
 * <li>{@code mayhem:drowned}: 익사로 사망(Drowning).</li>
 * </ul>
 * {@code mayhem:diamond_smelted}는 mining/LabDiamond.
 */
public final class UnlockStats {
	public static final Identifier FALL_TO_ONE = Mayhem.id("fall_to_one");
	public static final Identifier DROWNED = Mayhem.id("drowned");

	private UnlockStats() {
	}

	public static void register() {
		for (Identifier id : new Identifier[] {FALL_TO_ONE, DROWNED}) {
			Registry.register(BuiltInRegistries.CUSTOM_STAT, id, id);
			Stats.CUSTOM.get(id, StatFormatter.DEFAULT);
		}
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && source.is(DamageTypes.FALL) && player.isAlive() && player.getHealth() <= 1
					&& player.getHealth() + taken >= player.getMaxHealth() - 0.01F) {
				player.awardStat(FALL_TO_ONE);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && source.is(DamageTypes.DROWN)) {
				player.awardStat(DROWNED);
			}
		});
	}
}
