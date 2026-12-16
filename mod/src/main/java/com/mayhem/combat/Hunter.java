package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.augment.NetheriteRewards;
import com.mayhem.pet.TamerBonus;
import com.mayhem.stealth.Scout;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/**
 * 사냥꾼(2026-12-13).
 * <ul>
 * <li>{@code mayhem:loot_reroll}(사냥꾼 2): 내가(소환수·길들인 동물 포함) 처치한 몹의 전리품을 그 수만큼 한 번 더 굴린다</li>
 * <li>{@code mayhem:hunter_streak}(사냥꾼 3): 같은 종류를 연속 처치할 때마다 그 종류에게 주는 피해 +값(최대 {@link #STREAK_MAX}번)</li>
 * <li>{@code mayhem:elite_fragment}(사냥꾼 4): 정예 몹 처치 조각 × (1 + 값) — monster/Elites</li>
 * <li>{@code mayhem:tanner}(무두장이): 동물 전리품 중 태그 {@code mayhem:tanner_drops}(가죽·날고기)를 값만큼 더</li>
 * <li>{@code mayhem:tracker_eye}(추적자의 눈, 초): 마지막으로 피해를 준 대상을 그 시간 동안 발광(본인에게만, stealth/Scout)</li>
 * <li>{@code mayhem:taxidermist}(박제사): 보스(태그 mayhem:netherite_bosses) 처치 보상 2배 — 전리품·바닐라 경험치·증강 경험치·네더라이트 선택권</li>
 * </ul>
 * 전리품·경험치는 mixin/LivingEntityLootMixin이 바닐라 드롭 뒤에 부른다.
 */
public final class Hunter {
	public static final TagKey<Item> TANNER_DROPS = TagKey.create(Registries.ITEM, Mayhem.id("tanner_drops"));
	public static final int STREAK_MAX = 10;

	private record Streak(EntityType<?> type, int count) {
	}

	private static final Map<UUID, Streak> STREAKS = ServerMemory.map();
	private static final Map<UUID, Entity> TRACKED = ServerMemory.map();
	/** 엔더 드래곤을 마지막으로 때린 플레이어: 경험치는 쓰러지는 연출(10초) 중에 나와 바닐라 기록이 사라진 뒤다 */
	private static final Map<Entity, UUID> DRAGON_HIT = new java.util.WeakHashMap<>();

	private Hunter() {
	}

	public static void register() {
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player && !(killed instanceof Player)
					&& ModAttributes.value(player, ModAttributes.HUNTER_STREAK) > 0) {
				Streak streak = STREAKS.get(player.getUUID());
				int count = streak != null && streak.type() == killed.getType() ? Math.min(STREAK_MAX, streak.count() + 1) : 1;
				STREAKS.put(player.getUUID(), new Streak(killed.getType(), count));
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon && source.getEntity() != null
					&& entity.level() instanceof ServerLevel level) {
				ServerPlayer last = credited(level, source);
				if (last != null) {
					DRAGON_HIT.put(entity, last.getUUID());
				}
			}
			if (damageTaken > 0 && source.getEntity() instanceof ServerPlayer player && player != entity) {
				double seconds = ModAttributes.value(player, ModAttributes.TRACKER_EYE);
				if (seconds > 0 && entity.isAlive()) {
					Entity previous = TRACKED.put(player.getUUID(), entity);
					if (previous != entity) {
						// 새로 표시한 대상: 본인에게만 보이는 표식 입자
						player.level().sendParticles(player, net.minecraft.core.particles.ParticleTypes.END_ROD, true, false, entity.getX(),
								entity.getY() + entity.getBbHeight() + 0.5, entity.getZ(), 8, 0.15, 0.15, 0.15, 0.02);
					}
					if (previous != null && previous != entity) {
						Scout.unmark(player, previous);
					}
					Scout.mark(player, entity, (int) Math.round(seconds * 20));
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			STREAKS.remove(handler.player.getUUID());
			TRACKED.remove(handler.player.getUUID());
		});
	}

	public static float modify(LivingEntity target, DamageSource source, float amount) {
		if (source.getEntity() instanceof ServerPlayer attacker && attacker != target) {
			double per = ModAttributes.value(attacker, ModAttributes.HUNTER_STREAK);
			Streak streak = per > 0 ? STREAKS.get(attacker.getUUID()) : null;
			if (streak != null && streak.type() == target.getType()) {
				amount *= 1 + (float) (per * streak.count());
			}
		}
		return amount;
	}

	private static ServerPlayer credited(ServerLevel level, DamageSource source) {
		return source.getEntity() == null ? null : TamerBonus.creditedPlayer(level.getServer(), source.getEntity());
	}

	public static boolean boss(Entity entity) {
		return entity.getType().builtInRegistryHolder().is(NetheriteRewards.BOSSES);
	}

	/** 박제사가 보스를 잡았으면 2, 아니면 1 */
	public static int bossMultiplier(ServerPlayer player, Entity killed) {
		return boss(killed) && ModAttributes.value(player, ModAttributes.TAXIDERMIST) > 0 ? 2 : 1;
	}

	/** 바닐라 전리품을 몇 번 더 굴릴지(사냥꾼 2 + 박제사) */
	public static int extraRolls(LivingEntity killed, ServerLevel level, DamageSource source) {
		ServerPlayer player = credited(level, source);
		if (player == null || killed instanceof Player) {
			return 0;
		}
		return (int) Math.round(ModAttributes.value(player, ModAttributes.LOOT_REROLL)) + bossMultiplier(player, killed) - 1;
	}

	/** 무두장이: 가죽·날고기만 더 굴린다(값만큼) */
	public static int tannerRolls(LivingEntity killed, ServerLevel level, DamageSource source) {
		ServerPlayer player = credited(level, source);
		return player == null || killed instanceof Player ? 0 : (int) Math.round(ModAttributes.value(player, ModAttributes.TANNER));
	}

	/** 박제사: 전리품 테이블 밖에서 나오는 보스 보상(위더의 네더의 별)을 하나 더 */
	public static void extraBossDrop(LivingEntity killed, ServerLevel level, DamageSource source) {
		ServerPlayer player = credited(level, source);
		if (killed instanceof net.minecraft.world.entity.boss.wither.WitherBoss && player != null && bossMultiplier(player, killed) > 1) {
			var star = killed.spawnAtLocation(level, net.minecraft.world.item.Items.NETHER_STAR);
			if (star != null) {
				star.setExtendedLifetime();
			}
		}
	}

	/** EnderDragonXpMixin: 박제사가 마지막으로 때린 드래곤이면 경험치 2배 */
	public static int dragonExperience(Entity dragon, int amount) {
		UUID id = DRAGON_HIT.get(dragon);
		ServerPlayer player = id == null || dragon.level().getServer() == null ? null : dragon.level().getServer().getPlayerList().getPlayer(id);
		return player == null ? amount : amount * bossMultiplier(player, dragon);
	}

	/** 박제사: 바닐라 경험치를 한 번 더 */
	public static boolean doubleExperience(LivingEntity killed, ServerLevel level, Entity killer) {
		ServerPlayer player = killer == null ? null : TamerBonus.creditedPlayer(level.getServer(), killer);
		return player != null && bossMultiplier(player, killed) > 1;
	}

	public static void init() {
	}
}