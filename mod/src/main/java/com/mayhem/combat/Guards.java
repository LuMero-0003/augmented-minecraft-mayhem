package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ItemGrants;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.BattleRoyaleRun;
import com.mayhem.game.BrTeams;
import com.mayhem.game.GameState;
import com.mayhem.mixin.LivingEntityHurtAccessor;
import com.mayhem.skill.DefenseSkills;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import com.mayhem.skill.Skills;
import com.mayhem.stealth.Assassin;
import com.mayhem.stealth.Scout;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.DeathProtection;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 배틀로얄 전용 방어 증강의 패시브(2026-12-16). 서버 스레드 전용, 상태는 메모리(저장 안 함).
 * <ul>
 * <li>{@link #taken}: 방어력 계산 전 배율(근접·치명타·지속 피해·증강 피해·먹는 중·진지·다수 상대·등 뒤·보루·모든 피해·결계).</li>
 * <li>{@link #finalDamage}: 방어력·저항·보호 인챈트까지 계산한 뒤(mixin/GuardDamageMixin). "한 번에 받는 피해"를 보는 효과
 * (적응형 장갑 → 장갑판 → 충격 흡수 → 사슬 → 인과응보 → 이지스 상한 → 고통 분산 순서).</li>
 * <li>나눠 받는 피해·대신 받는 피해는 {@link #loseHealth}로 직접 깎는다(다른 효과가 다시 줄이거나 나누지 않음).</li>
 * </ul>
 */
public final class Guards {
	public static final float SANS_EVADE = 0.99F;
	public static final int PARRY_WINDOW = 6;
	public static final int PARRY_COOLDOWN = 120;
	public static final int ENTRENCH_TICKS = 40;
	public static final double ENTRENCH_RADIUS = 2;
	public static final float BURST_LIMIT = 8F;
	public static final int ADAPTIVE_RESET = 120;
	public static final int ADAPTIVE_MAX = 5;
	public static final double OUTNUMBERED_RADIUS = 16;
	public static final int PAIN_TICKS = 80;
	private static final int PAIN_STEP = 10;
	public static final float OVERHEAL_MAX = 6F;
	public static final int ORB_TICKS = 200;
	public static final int PLATE_TICKS = 240;
	public static final float PLATE_MIN_DAMAGE = 4F;
	public static final double CHAIN_RADIUS = 16;
	public static final float CHAIN_STOP_HEALTH = 0.3F;
	public static final int RECENT_TICKS = 60;

	private enum Kind {
		MELEE, PROJECTILE, EXPLOSION, AUGMENT
	}

	private record Anchor(Vec3 pos, int since) {
	}

	private record Adapted(Kind kind, int stacks, int tick) {
	}

	private record Pain(float left, float perStep, @Nullable LivingEntity attacker) {
	}

	private record Recent(int tick, float amount) {
	}

	/** 구슬·장갑판처럼 시간이 지나면 채워지는 수 */
	private record Charges(int count, int nextAt) {
	}

	private static final Map<UUID, Anchor> ANCHOR = ServerMemory.map();
	private static final Map<UUID, Adapted> ADAPTED = ServerMemory.map();
	private static final Map<UUID, Pain> PAIN = ServerMemory.map();
	private static final Map<UUID, Deque<Recent>> RECENT = ServerMemory.map();
	private static final Map<UUID, Charges> ORBS = ServerMemory.map();
	private static final Map<UUID, Charges> PLATES = ServerMemory.map();
	private static final Map<UUID, Integer> PARRY_READY = ServerMemory.map();
	/** loseHealth의 마무리 피해를 처리하는 중(다른 방어 효과를 다시 태우지 않음) */
	private static boolean settling;
	/** 방패 반사끼리 되풀이되지 않게 */
	private static boolean reflecting;
	/** hurtServer가 처리 중인 피해(방패 판정이 근접인지 보려고 기억) */
	private static @Nullable DamageSource incoming;

	private Guards() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Guards::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				PAIN.remove(player.getUUID());
				RECENT.remove(player.getUUID());
			}
			// 고통 분산: 적을 처치하면 남은 피해가 사라진다
			if (source.getEntity() instanceof ServerPlayer killer && killer != entity
					&& (entity instanceof Enemy || entity instanceof Player)) {
				PAIN.remove(killer.getUUID());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> clear(handler.player.getUUID()));
	}

	private static void clear(UUID id) {
		ANCHOR.remove(id);
		ADAPTED.remove(id);
		PAIN.remove(id);
		RECENT.remove(id);
		ORBS.remove(id);
		PLATES.remove(id);
		PARRY_READY.remove(id);
	}

	/** 새 게임·디버그 초기화 */
	public static void reset(ServerPlayer player) {
		clear(player.getUUID());
	}

	private static int now(LivingEntity entity) {
		return entity.level().getServer().getTickCount();
	}

	private static double value(LivingEntity entity, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute) {
		return ModAttributes.value(entity, attribute);
	}

	private static boolean melee(DamageSource source) {
		AugmentDamage.Hit augment = AugmentDamage.current();
		return (augment == null || augment.normalAttack()) && source.getDirectEntity() instanceof LivingEntity direct
				&& direct == source.getEntity() && !source.is(DamageTypeTags.IS_PROJECTILE) && !source.is(DamageTypeTags.IS_EXPLOSION);
	}

	private static boolean augmentHit(LivingEntity target) {
		AugmentDamage.Hit augment = AugmentDamage.current();
		return augment != null && !augment.normalAttack() && augment.attacker() != target;
	}

	/** 출혈·독·위더·화염·빙결처럼 시간에 걸쳐 들어오는 피해 */
	private static boolean overTime(LivingEntity target, DamageSource source) {
		if (source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.LAVA)
				|| source.is(DamageTypes.WITHER) || source.is(DamageTypes.FREEZE) || Bleed.ticking()) {
			return true;
		}
		// 바닐라 독은 공격자 없는 마법 피해
		return source.is(DamageTypes.MAGIC) && source.getEntity() == null && AugmentDamage.current() == null
				&& target.hasEffect(MobEffects.POISON);
	}

	/** hurtServer 시작: 샌즈 회피·결계·수호 구슬. @return true면 피해를 받지 않는다 */
	static boolean immune(LivingEntity target, DamageSource source) {
		if (settling || !(target instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		if (evades(player)) {
			player.level().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 1, player.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
			Skills.sound(player, ModSounds.SKILL_DODGE, 0.7F);
			return true;
		}
		if (!source.is(DamageTypeTags.IS_PROJECTILE) || !(source.getDirectEntity() instanceof Projectile projectile)) {
			return false;
		}
		if (DefenseSkills.domeBlocks(player, projectile)) {
			return true;
		}
		Charges orbs = ORBS.get(player.getUUID());
		if (orbs == null || orbs.count() <= 0 || projectile.getOwner() == player || value(player, ModAttributes.GUARDIAN_ORBS) <= 0) {
			return false;
		}
		ORBS.put(player.getUUID(), new Charges(orbs.count() - 1, Math.max(orbs.nextAt(), now(player) + 1)));
		player.level().sendParticles(ParticleTypes.ENCHANTED_HIT, projectile.getX(), projectile.getY(), projectile.getZ(), 14, 0.15,
				0.15, 0.15, 0.2);
		Skills.sound(player, ModSounds.SKILL_ORB_BLOCK, 1F);
		player.sendSystemMessage(Component.translatable("mayhem.guard.orbs", orbs.count() - 1), true);
		// 삼지창·던진 도끼는 실제 아이템이라 지우지 않는다(바닐라·ThrownAxe가 떨어뜨린다)
		if (!(projectile instanceof ThrownTrident) && !(projectile instanceof ThrownAxe)) {
			projectile.discard();
		}
		return true;
	}

	/** 와 샌즈!: 다른 증강·시너지와 무관한 고정 확률 */
	private static boolean evades(LivingEntity entity) {
		return value(entity, ModAttributes.SANS) > 0 && entity.getRandom().nextFloat() < SANS_EVADE;
	}

	/** mixin/LivingEntityEffectMixin: 상태 효과를 받아도 되는가(샌즈 = 모든 효과 99% 회피, 강철 의지 = 해로운 효과 면역) */
	public static boolean allowEffect(LivingEntity entity, MobEffectInstance effect) {
		return !(entity instanceof ServerPlayer player) || !evades(player) && !DefenseSkills.effectImmune(player, effect);
	}

	/** 방어력 계산 전 받는 피해 배율 */
	static float taken(LivingEntity target, DamageSource source) {
		incoming = source;
		if (settling || !(target instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return 1;
		}
		double scale = 1 - value(player, ModAttributes.ALL_RESIST);
		if (melee(source)) {
			scale *= 1 - value(player, ModAttributes.MELEE_RESIST);
		}
		if (DamageCredit.critical(player, source)) {
			scale *= 1 - value(player, ModAttributes.CRIT_RESIST);
		}
		if (overTime(player, source)) {
			scale *= 1 - value(player, ModAttributes.DOT_RESIST);
		}
		if (augmentHit(player)) {
			scale *= 1 - value(player, ModAttributes.AUGMENT_RESIST);
		}
		if (player.isUsingItem()) {
			ItemUseAnimation animation = player.getUseItem().getUseAnimation();
			if (animation == ItemUseAnimation.EAT || animation == ItemUseAnimation.DRINK) {
				scale *= 1 - value(player, ModAttributes.USE_GUARD);
			}
		}
		if (entrenched(player)) {
			scale *= 1 - value(player, ModAttributes.ENTRENCHED);
		}
		if (value(player, ModAttributes.OUTNUMBERED) > 0) {
			scale *= 1 - outnumbered(enemiesNear(player));
		}
		double behind = value(player, ModAttributes.EYES_BEHIND);
		if (behind > 0 && source.getEntity() instanceof LivingEntity attacker && attacker != player && Assassin.behind(attacker, player)) {
			scale *= 1 - behind;
			Scout.mark(player, attacker, 60);
		}
		if (value(player, ModAttributes.LAST_BASTION) > 0 && bastion(player.level().getServer())) {
			scale *= 1 - value(player, ModAttributes.LAST_BASTION);
		}
		return (float) Math.max(0, scale * DefenseSkills.domeScale(player));
	}

	private static boolean entrenched(ServerPlayer player) {
		Anchor anchor = ANCHOR.get(player.getUUID());
		return anchor != null && now(player) - anchor.since() >= ENTRENCH_TICKS;
	}

	private static int enemiesNear(ServerPlayer player) {
		int count = 0;
		for (ServerPlayer other : player.level().players()) {
			if (other != player && other.distanceToSqr(player) <= OUTNUMBERED_RADIUS * OUTNUMBERED_RADIUS && Targets.canHit(player, other)) {
				count++;
			}
		}
		return count;
	}

	/** 일당백: 적 2명 −10%, 한 명 더마다 −5%, 최대 −20% */
	public static double outnumbered(int enemies) {
		return enemies < 2 ? 0 : Math.min(0.2, 0.1 + 0.05 * (enemies - 2));
	}

	/** 최후의 보루: 팀전에서 남은 팀이 절반 이하인가 */
	private static boolean bastion(MinecraftServer server) {
		GameState state = GameState.get(server);
		return state.battleRoyale() && bastion(state.battleRoyaleRun());
	}

	public static boolean bastion(BattleRoyaleRun run) {
		return run.teamGame() && run.aliveTeams() * 2 <= new HashSet<>(run.teams().values()).size();
	}

	/** mixin/GuardDamageMixin: 방어력·저항·보호까지 계산한 피해(흡수 체력 계산 전) */
	public static float finalDamage(LivingEntity target, DamageSource source, float amount) {
		if (settling || amount <= 0 || !(target instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
		amount = adapt(player, source, amount);
		amount = breakPlate(player, amount);
		double burst = value(player, ModAttributes.BURST_GUARD);
		if (burst > 0 && amount > BURST_LIMIT) {
			amount = BURST_LIMIT + (amount - BURST_LIMIT) * (float) (1 - burst);
		}
		amount = shareWithTeam(player, attacker, amount);
		amount = DefenseSkills.karmaReduce(player, amount);
		double cap = value(player, ModAttributes.DAMAGE_CAP);
		if (cap > 0) {
			amount = Math.min(amount, player.getMaxHealth() * (float) cap);
		}
		double split = value(player, ModAttributes.PAIN_SPLIT);
		if (split > 0) {
			float later = amount * (float) split;
			amount -= later;
			Pain pain = PAIN.get(player.getUUID());
			float left = later + (pain == null ? 0 : pain.left());
			PAIN.put(player.getUUID(), new Pain(left, left * PAIN_STEP / PAIN_TICKS, attacker != null || pain == null ? attacker : pain.attacker()));
		}
		record(player, amount);
		return amount;
	}

	/** 적응형 장갑: 같은 종류를 이어서 받을수록 감소. 첫 타는 줄지 않는다. */
	private static float adapt(ServerPlayer player, DamageSource source, float amount) {
		double perStack = value(player, ModAttributes.ADAPTIVE_ARMOR);
		Kind kind = augmentHit(player) ? Kind.AUGMENT : source.is(DamageTypeTags.IS_PROJECTILE) ? Kind.PROJECTILE
				: source.is(DamageTypeTags.IS_EXPLOSION) ? Kind.EXPLOSION : melee(source) ? Kind.MELEE : null;
		if (perStack <= 0 || kind == null) {
			return amount;
		}
		Adapted last = ADAPTED.get(player.getUUID());
		int stacks = last != null && last.kind() == kind && now(player) - last.tick() <= ADAPTIVE_RESET ? last.stacks() : 0;
		ADAPTED.put(player.getUUID(), new Adapted(kind, Math.min(ADAPTIVE_MAX, stacks + 1), now(player)));
		return amount * (float) (1 - perStack * stacks);
	}

	private static float breakPlate(ServerPlayer player, float amount) {
		Charges plates = PLATES.get(player.getUUID());
		if (amount < PLATE_MIN_DAMAGE || plates == null || plates.count() <= 0 || value(player, ModAttributes.ARMOR_PLATES) <= 0) {
			return amount;
		}
		PLATES.put(player.getUUID(), new Charges(plates.count() - 1, Math.max(plates.nextAt(), now(player) + 1)));
		player.level().sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1, player.getZ(), 14, 0.35, 0.4, 0.35, 0.2);
		Skills.sound(player, ModSounds.SKILL_PLATE_BREAK, 1F);
		player.sendSystemMessage(Component.translatable("mayhem.guard.plates", plates.count() - 1), true);
		return amount * 0.5F;
	}

	/** 수호의 사슬: 가장 가까운 보유 팀원 1명이 20%를 절반으로 줄여 대신 받는다 */
	private static float shareWithTeam(ServerPlayer victim, @Nullable LivingEntity attacker, float amount) {
		ServerPlayer holder = null;
		for (ServerPlayer mate : victim.level().players()) {
			if (mate != victim && value(mate, ModAttributes.GUARDIAN_CHAIN) > 0 && mate.isAlive() && !mate.isSpectator()
					&& mate.getHealth() > mate.getMaxHealth() * CHAIN_STOP_HEALTH && BrTeams.teammates(mate, victim)
					&& mate.distanceToSqr(victim) <= CHAIN_RADIUS * CHAIN_RADIUS
					&& (holder == null || mate.distanceToSqr(victim) < holder.distanceToSqr(victim))) {
				holder = mate;
			}
		}
		if (holder == null) {
			return amount;
		}
		float shared = amount * (float) value(holder, ModAttributes.GUARDIAN_CHAIN);
		loseHealth(holder, shared * 0.5F, attacker);
		Vec3 from = holder.position().add(0, 1, 0);
		Vec3 step = victim.position().add(0, 1, 0).subtract(from);
		for (int i = 0; i <= 8; i++) {
			Vec3 at = from.add(step.scale(i / 8.0));
			victim.level().sendParticles(ParticleTypes.WAX_ON, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
		}
		return amount - shared;
	}

	private static void record(ServerPlayer player, float amount) {
		Deque<Recent> recent = RECENT.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
		int now = now(player);
		recent.removeIf(r -> now - r.tick() > RECENT_TICKS);
		recent.add(new Recent(now, amount));
	}

	/** 상처 되감기: 최근 3초 동안 받은 피해(꺼내면 비운다) */
	public static float takeRecentDamage(ServerPlayer player) {
		Deque<Recent> recent = RECENT.remove(player.getUUID());
		if (recent == null) {
			return 0;
		}
		int now = now(player);
		return (float) recent.stream().filter(r -> now - r.tick() <= RECENT_TICKS).mapToDouble(Recent::amount).sum();
	}

	/** 이미 계산이 끝난 피해를 그대로 깎는다(흡수 체력 먼저). 죽을 양이면 attacker의 처치로 마무리한다. */
	private static void loseHealth(ServerPlayer player, float amount, @Nullable LivingEntity attacker) {
		if (amount <= 0 || !player.isAlive() || player.isSpectator() || player.getAbilities().invulnerable || Survivor.invulnerableNow(player)) {
			return;
		}
		float absorbed = Math.min(player.getAbsorptionAmount(), amount);
		player.setAbsorptionAmount(player.getAbsorptionAmount() - absorbed);
		float rest = amount - absorbed;
		record(player, amount);
		if (rest < player.getHealth()) {
			player.setHealth(player.getHealth() - rest);
			return;
		}
		LivingEntity killer = attacker != null && !attacker.isRemoved() ? attacker : null;
		DamageSource source = killer != null ? player.damageSources().indirectMagic(killer, killer) : player.damageSources().magic();
		LivingEntityHurtAccessor hurt = (LivingEntityHurtAccessor) player;
		player.damageCooldownTime = 0;
		player.setInvulnerableTime(0);
		hurt.mayhem$setLastHurt(0);
		boolean before = settling;
		settling = true;
		try {
			player.hurtServer(player.level(), source, 10000F);
		} finally {
			settling = before;
		}
	}

	/** 나눠 받는 피해를 마무리하는 중인가(DamageHooks가 다른 배율을 건너뛴다) */
	static boolean settling() {
		return settling;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			Anchor anchor = ANCHOR.get(id);
			if (value(player, ModAttributes.ENTRENCHED) <= 0) {
				ANCHOR.remove(id);
			} else if (anchor == null || anchor.pos().distanceToSqr(player.position()) > ENTRENCH_RADIUS * ENTRENCH_RADIUS) {
				ANCHOR.put(id, new Anchor(player.position(), now));
			}
			Pain pain = PAIN.get(id);
			if (pain != null && now % PAIN_STEP == 0) {
				float step = Math.min(pain.left(), pain.perStep());
				float left = pain.left() - step;
				if (left <= 0.01F) {
					PAIN.remove(id);
				} else {
					PAIN.put(id, new Pain(left, pain.perStep(), pain.attacker()));
				}
				loseHealth(player, step, pain.attacker());
			}
			refill(player, now, ORBS, (int) value(player, ModAttributes.GUARDIAN_ORBS), ORB_TICKS, 0, "mayhem.guard.orbs");
			int plates = (int) value(player, ModAttributes.ARMOR_PLATES);
			refill(player, now, PLATES, plates, PLATE_TICKS, plates, "mayhem.guard.plates");
			if (now % 2 == 0) {
				showOrbs(player, now);
			}
			if (now % 20 == 0) {
				steady(player);
			}
		}
	}

	private static void refill(ServerPlayer player, int now, Map<UUID, Charges> map, int max, int period, int start, String message) {
		UUID id = player.getUUID();
		if (max <= 0) {
			map.remove(id);
			return;
		}
		Charges charges = map.get(id);
		if (charges == null) {
			map.put(id, new Charges(start, now + period));
		} else if (charges.count() >= max) {
			map.put(id, new Charges(max, now + period));
		} else if (now >= charges.nextAt()) {
			map.put(id, new Charges(charges.count() + 1, now + period));
			player.sendSystemMessage(Component.translatable(message, charges.count() + 1), true);
		}
	}

	private static void showOrbs(ServerPlayer player, int now) {
		Charges orbs = ORBS.get(player.getUUID());
		if (orbs == null || player.isSpectator() || Assassin.isVanished(player)) {
			return;
		}
		for (int i = 0; i < orbs.count(); i++) {
			double angle = now * 0.12 + Math.PI * 2 * i / orbs.count();
			player.level().sendParticles(ParticleTypes.GLOW, player.getX() + Math.cos(angle) * 1.1, player.getY() + 1.1,
					player.getZ() + Math.sin(angle) * 1.1, 1, 0, 0, 0, 0);
		}
	}

	/** 1초마다: 주변에 팀원이 없는 수호의 사슬(방어력 +3), 최후의 보루(최대 체력 +4) */
	private static void steady(ServerPlayer player) {
		if (value(player, ModAttributes.GUARDIAN_CHAIN) > 0 && player.level().players().stream().noneMatch(mate -> mate != player
				&& mate.isAlive() && !mate.isSpectator() && BrTeams.teammates(player, mate)
				&& mate.distanceToSqr(player) <= CHAIN_RADIUS * CHAIN_RADIUS)) {
			TimedModifiers.apply(player, Attributes.ARMOR, Mayhem.id("guardian_chain_alone"), 3, AttributeModifier.Operation.ADD_VALUE, 25);
		}
		if (value(player, ModAttributes.LAST_BASTION) > 0 && bastion(player.level().getServer())) {
			TimedModifiers.apply(player, Attributes.MAX_HEALTH, Mayhem.id("last_bastion"), 4, AttributeModifier.Operation.ADD_VALUE, 25);
		}
	}

	/** 자기장 축소 시작(BrRewards.onShrink): 야전 정비·축소 대비 */
	public static void onShrink(ServerPlayer player) {
		double repair = value(player, ModAttributes.FIELD_REPAIR);
		if (repair > 0) {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack stack = player.getItemBySlot(slot);
				if (stack.isDamaged()) {
					stack.setDamageValue(Math.max(0, stack.getDamageValue() - (int) Math.ceil(stack.getMaxDamage() * repair)));
				}
			}
			Skills.sound(player, ModSounds.SKILL_FIELD_REPAIR, 0.7F);
		}
		double absorb = value(player, ModAttributes.ZONE_ABSORB);
		if (absorb > 0) {
			addAbsorption(player, "zone_preparation", (float) absorb, 600);
		}
	}

	/** ticks 동안만 유지되는 흡수 체력: 상한(max_absorption)을 같이 올렸다가 내려 남은 양을 바닐라가 잘라 낸다 */
	public static void addAbsorption(ServerPlayer player, String id, float amount, int ticks) {
		TimedModifiers.apply(player, Attributes.MAX_ABSORPTION, Mayhem.id(id), amount, AttributeModifier.Operation.ADD_VALUE, ticks);
		player.setAbsorptionAmount(player.getAbsorptionAmount() + amount);
	}

	/** mixin/LivingEntityHealMixin: 생명의 장막(넘친 회복량 → 흡수 체력, 최대 {@link #OVERHEAL_MAX}) */
	public static void onHeal(LivingEntity entity, float amount) {
		if (!(entity instanceof ServerPlayer player) || amount <= 0 || player.getHealth() <= 0) {
			return;
		}
		double ratio = value(player, ModAttributes.OVERHEAL);
		float extra = amount - (player.getMaxHealth() - player.getHealth());
		if (ratio > 0 && extra > 0 && player.getAbsorptionAmount() < OVERHEAL_MAX) {
			player.setAbsorptionAmount(Math.min(OVERHEAL_MAX, player.getAbsorptionAmount() + extra * (float) ratio));
		}
	}

	private static boolean parryReady(ServerPlayer player) {
		return value(player, ModAttributes.SHIELD_PARRY) > 0 && PARRY_READY.getOrDefault(player.getUUID(), 0) <= now(player);
	}

	/** mixin/GuardDamageMixin: 바닐라 방어 지연(우클릭 뒤 0.25초)이 지나기 전에도 막는가 */
	public static boolean blocksInstantly(LivingEntity entity) {
		return entity instanceof ServerPlayer player && (value(player, ModAttributes.SHIELD_TRAINING) > 0
				|| player.getTicksUsingItem() <= PARRY_WINDOW && parryReady(player) && incoming != null && melee(incoming));
	}

	public static boolean perfectGuard(LivingEntity entity) {
		return entity instanceof ServerPlayer player && value(player, ModAttributes.PERFECT_GUARD) > 0;
	}

	/** 방패 무력화 시간 배율(방패 수련) */
	public static float disableScale(LivingEntity entity) {
		return (float) (1 - value(entity, ModAttributes.SHIELD_TRAINING) * 0.5);
	}

	/** 방패로 막은 뒤: 패링·절대 방어 반사 */
	public static void onBlocked(LivingEntity entity, DamageSource source, float blocked) {
		if (!(entity instanceof ServerPlayer player) || blocked <= 0 || !(source.getEntity() instanceof LivingEntity attacker)
				|| !Targets.canHit(player, attacker)) {
			return;
		}
		if (melee(source) && player.getTicksUsingItem() <= PARRY_WINDOW && parryReady(player)) {
			PARRY_READY.put(player.getUUID(), now(player) + PARRY_COOLDOWN);
			Vec3 push = attacker.position().subtract(player.position()).multiply(1, 0, 1).normalize().scale(0.9);
			attacker.push(push.x, 0.35, push.z);
			attacker.needsSync = true;
			if (attacker instanceof ServerPlayer other) {
				other.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(other));
			}
			attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 2), player);
			attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 0), player);
			player.level().sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX() + push.x, player.getY() + 1.2, player.getZ() + push.z, 20,
					0.2, 0.2, 0.2, 0.3);
			Skills.sound(player, ModSounds.SKILL_PARRY, 1.2F);
			Skills.cue(player, "dash", 6);
		}
		double reflect = value(player, ModAttributes.PERFECT_GUARD);
		if (reflect > 0 && !reflecting) {
			reflecting = true;
			try {
				SkillService.runGuarded(() -> AugmentDamage.deal(player, attacker, player.damageSources().thorns(player),
						blocked * (float) reflect, false));
			} finally {
				reflecting = false;
			}
		}
	}

	/** mixin/GuardDamageMixin: 손에 토템이 없을 때 인벤토리의 토템(품속의 토템). 바닐라 처리와 같은 순서 */
	public static boolean pocketTotem(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| value(player, ModAttributes.POCKET_TOTEM) <= 0) {
			return false;
		}
		for (ItemStack stack : player.getInventory()) {
			DeathProtection protection = stack.get(DataComponents.DEATH_PROTECTION);
			if (protection == null) {
				continue;
			}
			ItemStack used = stack.copy();
			stack.shrink(1);
			player.awardStat(Stats.ITEM_USED.get(used.getItem()));
			player.setHealth(1);
			protection.applyEffects(used, player);
			player.level().broadcastEntityEvent(player, (byte) 35);
			return true;
		}
		return false;
	}

	/** 잔발(스킬 nimble_retreat): 2초 동안 이동 속도 +20% × power */
	public static boolean nimbleRetreat(Skill.Context c) {
		TimedModifiers.apply(c.player(), Attributes.MOVEMENT_SPEED, Mayhem.id("nimble_retreat"), 0.2 * c.power(),
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE, 40);
		c.player().level().sendParticles(ParticleTypes.CLOUD, c.player().getX(), c.player().getY() + 0.1, c.player().getZ(), 6, 0.2, 0.05,
				0.2, 0.03);
		return true;
	}
}
