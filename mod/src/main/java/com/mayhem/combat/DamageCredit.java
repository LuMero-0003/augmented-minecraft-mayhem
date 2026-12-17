package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.network.DamageNumberPayload;
import java.util.Deque;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * 피해 귀속(2026-12-13): 생명체가 실제로 잃은 체력(흡수 포함)을 "누가 준 피해인지"와 함께 알린다.
 * <ul>
 * <li>플레이어가 직접(근접·투사체) 준 피해, 증강 피해({@link AugmentDamage}), 그리고 공격자 없는 화염·낙뢰 피해도
 * 시전자에게 돌린다: 화염은 바닐라 "마지막으로 때린 플레이어"(처치 판정과 같은 기억), 낙뢰는 번개를 일으킨 플레이어.</li>
 * <li>{@link #DEALT} 이벤트로 알린다(추후 콤보·피해 누적 증강의 기반). 기본 수신자는 피해량 표시 패킷
 * S2C {@code mayhem:damage_number}(때린 본인에게만).</li>
 * <li>치명타: 증강 치명타 배율({@link Crits})과 바닐라 낙하 치명타(×1.5)를 따로 기록해 함께 보낸다.</li>
 * </ul>
 * 서버 스레드 전용.
 */
public final class DamageCredit {
	public enum Kind {
		/** 근접·투사체 */
		NORMAL,
		/** 증강이 직접 준 피해 */
		AUGMENT,
		FIRE,
		LIGHTNING
	}

	/** 귀속된 피해 1건. critMultiplier는 증강 치명타 배율(없으면 1), vanillaCrit은 바닐라 낙하 치명타. */
	public record Hit(ServerPlayer attacker, LivingEntity target, float amount, Kind kind, float critMultiplier,
			boolean vanillaCrit) {
	}

	@FunctionalInterface
	public interface Dealt {
		void onDealt(Hit hit);
	}

	public static final Event<Dealt> DEALT = EventFactory.createArrayBacked(Dealt.class, listeners -> hit -> {
		for (Dealt listener : listeners) {
			listener.onDealt(hit);
		}
	});

	private record Before(LivingEntity target, float health, int tick) {
	}

	private record Note(float value, int tick) {
	}

	private record VanillaCrit(Player attacker, Entity target, int tick) {
	}

	private record Bolt(ServerPlayer caster, int tick) {
	}

	/** hurtServer가 중첩될 수 있으므로(반사 피해 등) 스택. 취소로 RETURN이 안 불린 항목은 다음 pop 때 버린다. */
	private static final Deque<Before> BEFORE = ServerMemory.deque();
	private static final Map<LivingEntity, Note> CRIT = new WeakHashMap<>();
	private static final Map<LivingEntity, Bolt> LIGHTNING = new WeakHashMap<>();
	private static @Nullable VanillaCrit vanillaCrit;

	private DamageCredit() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(DamageNumberPayload.TYPE, DamageNumberPayload.CODEC);
		DEALT.register(DamageCredit::sendNumber);
	}

	private static int now(LivingEntity entity) {
		return entity.level().getServer() == null ? 0 : entity.level().getServer().getTickCount();
	}

	/** hurtServer 시작(믹스인). */
	public static void begin(LivingEntity target) {
		if (target.level() instanceof ServerLevel) {
			if (BEFORE.size() > 64) {
				BEFORE.clear();
			}
			BEFORE.push(new Before(target, target.getHealth() + target.getAbsorptionAmount(), now(target)));
		}
	}

	/** hurtServer가 끝나면(믹스인) 잃은 체력을 계산해 귀속한다. */
	public static void end(LivingEntity target, DamageSource source) {
		Before before = null;
		while (!BEFORE.isEmpty()) {
			Before top = BEFORE.pop();
			if (top.target() == target) {
				before = top;
				break;
			}
		}
		if (before == null || before.tick() != now(target)) {
			return;
		}
		Note crit = CRIT.remove(target);
		float lost = before.health() - Math.max(0F, target.getHealth()) - target.getAbsorptionAmount();
		if (lost <= 0.001F) {
			return;
		}
		ServerPlayer attacker = null;
		Kind kind = Kind.NORMAL;
		AugmentDamage.Hit augment = AugmentDamage.current();
		if (augment != null) {
			attacker = augment.attacker();
			kind = source.is(DamageTypeTags.IS_FIRE) ? Kind.FIRE : augment.normalAttack() ? Kind.NORMAL : Kind.AUGMENT;
		} else if (source.getEntity() instanceof ServerPlayer player) {
			attacker = player;
		} else if (source.is(DamageTypes.LIGHTNING_BOLT)) {
			Bolt bolt = LIGHTNING.get(target);
			if (bolt != null && now(target) - bolt.tick() <= 2) {
				attacker = bolt.caster();
				kind = Kind.LIGHTNING;
			}
		} else if (source.is(DamageTypeTags.IS_FIRE) && source.getEntity() == null
				&& target.getLastHurtByPlayer() instanceof ServerPlayer player) {
			attacker = player;
			kind = Kind.FIRE;
		} else if (source.is(DamageTypeTags.IS_FREEZING) && Frost.freezeOwner(target) != null) {
			// 냉기술사 2: 내가 건 빙결 피해는 내 피해(처치 포함)
			attacker = Frost.freezeOwner(target);
			kind = Kind.AUGMENT;
		} else if (source.is(DamageTypeTags.IS_DROWNING) && WaterPrison.owner(target) != null) {
			// 물 감옥으로 익사시키면 건 플레이어의 피해(처치 포함)
			attacker = WaterPrison.owner(target);
			kind = Kind.AUGMENT;
		}
		if (attacker == null || attacker == target) {
			return;
		}
		float critMultiplier = crit != null && crit.tick() == now(target) ? crit.value() : 1F;
		VanillaCrit vanilla = vanillaCrit;
		boolean vanillaHit = vanilla != null && vanilla.attacker() == attacker && vanilla.target() == target
				&& vanilla.tick() == now(target) && source.is(DamageTypes.PLAYER_ATTACK) && augment == null;
		DEALT.invoker().onDealt(new Hit(attacker, target, lost, kind, critMultiplier, vanillaHit));
	}

	/** {@link Crits}가 증강 치명타를 냈을 때. */
	static void noteCrit(LivingEntity target, float multiplier) {
		CRIT.put(target, new Note(multiplier, now(target)));
	}

	/** 지금 계산 중인 피해가 치명타(증강 또는 바닐라 낙하)인가 */
	static boolean critical(LivingEntity target, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer attacker)) {
			return false;
		}
		Note crit = CRIT.get(target);
		if (crit != null && crit.tick() == now(target)) {
			return true;
		}
		VanillaCrit vanilla = vanillaCrit;
		return vanilla != null && vanilla.attacker() == attacker && vanilla.target() == target && vanilla.tick() == now(target)
				&& source.is(DamageTypes.PLAYER_ATTACK) && AugmentDamage.current() == null;
	}

	/** Player.canCriticalAttack이 참일 때(믹스인): 이번 공격은 바닐라 치명타(×1.5). */
	public static void noteVanillaCrit(Player attacker, Entity target) {
		if (attacker instanceof ServerPlayer && target instanceof LivingEntity living) {
			vanillaCrit = new VanillaCrit(attacker, target, now(living));
		}
	}

	/**
	 * 플레이어가 일으킨 낙뢰가 맞았을 때(믹스인): 낙뢰 피해를 시전자에게 돌리고, 이어지는 불 피해·처치도 시전자 몫이 되도록
	 * 바닐라 "마지막으로 때린 플레이어"를 시전자로 둔다.
	 */
	public static void noteLightning(Entity entity, @Nullable Entity cause) {
		if (entity instanceof LivingEntity living && cause instanceof ServerPlayer caster && living != caster) {
			LIGHTNING.put(living, new Bolt(caster, now(living)));
			living.setLastHurtByPlayer(caster, 100);
		}
	}

	/** 방금(2 tick 안) 이 대상을 맞힌 낙뢰를 일으킨 플레이어(천둥 3 피해 증가용) */
	public static @Nullable ServerPlayer lightningCaster(LivingEntity target) {
		Bolt bolt = LIGHTNING.get(target);
		return bolt != null && now(target) - bolt.tick() <= 2 ? bolt.caster() : null;
	}

	private static void sendNumber(Hit hit) {
		ServerPlayer attacker = hit.attacker();
		if (!ServerPlayNetworking.canSend(attacker, DamageNumberPayload.TYPE)) {
			return;
		}
		LivingEntity target = hit.target();
		ServerPlayNetworking.send(attacker, new DamageNumberPayload(target.getId(), (float) target.getX(),
				(float) (target.getY() + target.getBbHeight()), (float) target.getZ(), hit.amount(),
				(byte) hit.kind().ordinal(), hit.critMultiplier(), hit.vanillaCrit()));
	}
}
