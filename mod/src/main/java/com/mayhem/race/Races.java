package com.mayhem.race;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Archery;
import com.mayhem.game.GameState;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 종족 시너지·증강.
 * <ul>
 * <li>{@code mayhem:race_peace}(종족 2단계): 보유한 종족 증강마다 엔티티 태그 {@code mayhem:race_kin/<증강 path>}의 몹이
 * 그 플레이어를 대상으로 삼지 않는다({@code mixin/MobTargetMixin}).</li>
 * <li>{@code mayhem:race_no_drawback}(종족 4단계, 동기화): 종족 증강의 단점(화염 약점·물 피해·가라앉기·scaled source drawback·
 * scaled drawback:true)을 끄고, 종족 증강 효과를 {@link #RACE_BOOST}배로 키운다({@link #boost}).</li>
 * <li>눈사람 {@code mayhem:snow_trail}(반경 칸): 땅에 있으면 발밑에 눈(강수가 없는 바이옴·네더 제외), 1초마다 반경 안 적대 몹
 * (배틀로얄은 다른 플레이어도)에게 빙결 2초.</li>
 * <li>블레이즈 {@code mayhem:water_weakness}(초당 피해): 물·비에 닿아 있으면 1초마다 익사 피해.</li>
 * <li>거미 {@code mayhem:wall_climb}·{@code mayhem:web_immune}(동기화): 벽에 붙으면 사다리처럼 오름, 거미줄 감속 없음.</li>
 * <li>크리퍼 {@code mayhem:death_explosion}: 죽으면 폭발(위력 {@link #EXPLOSION_PER_20_HEALTH} × 최대 체력/20). 떨어진 아이템은 부수지 않는다.</li>
 * <li>골렘 {@code mayhem:heavy}(동기화): 물에서 빠르게 가라앉는다(클라이언트 이동 {@link #sink}).</li>
 * </ul>
 */
public final class Races {
	public static final float EXPLOSION_PER_20_HEALTH = 3F;
	public static final double SINK_SPEED = 0.05;
	/** 종족 시너지 4단계: 종족 증강 효과 배율(속성·스킬 위력 × 1.5, 상태 효과 +1단계) */
	public static final double RACE_BOOST = 1.5;

	private Races() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			int tick = server.getTickCount();
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!player.isAlive() || player.isSpectator()) {
					continue;
				}
				if (tick % 5 == 0) {
					snowTrail(player);
				}
				if (tick % 20 == 0) {
					freezeAround(player);
					waterDamage(player);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				deathExplosion(player);
			}
		});
	}

	/**
	 * 종족 시너지 4단계(단점 제거가 켜짐)면 종족 증강(태그 race)의 효과 배율 {@link #RACE_BOOST}, 아니면 1.
	 * AugmentService.applyEffects·ScaledEffects·SkillService가 증강 효과마다 곱한다.
	 */
	public static double boost(LivingEntity player, com.mayhem.augment.AugmentDefinition definition) {
		return definition.tags().contains("race") && !ModAttributes.drawback(player) ? RACE_BOOST : 1;
	}

	/** 언데드로 치는 종족 증강(퇴마사 배틀로얄 추가 효과) */
	private static final java.util.Set<Identifier> UNDEAD_RACES = java.util.Set.of(Mayhem.id("vampire"));

	public static boolean undead(ServerPlayer player) {
		return UNDEAD_RACES.stream().anyMatch(id -> AugmentService.data(player).stacks(id) > 0);
	}

	/** MobTargetMixin: true면 이 몹은 대상을 잡지 않는다 */
	public static boolean peaceful(Mob mob, LivingEntity target) {
		if (!(target instanceof ServerPlayer player) || ModAttributes.value(player, ModAttributes.RACE_PEACE) <= 0) {
			return false;
		}
		EntityType<?> type = mob.getType();
		for (Identifier id : AugmentService.data(player).owned().keySet()) {
			TagKey<EntityType<?>> kin = TagKey.create(Registries.ENTITY_TYPE, Mayhem.id("race_kin/" + id.getPath()));
			if (type.builtInRegistryHolder().is(kin)) {
				return true;
			}
		}
		return false;
	}

	private static void snowTrail(ServerPlayer player) {
		if (ModAttributes.value(player, ModAttributes.SNOW_TRAIL) <= 0 || !player.onGround()) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos pos = player.blockPosition();
		if (level.dimension() == Level.NETHER || !level.getBiome(pos).value().hasPrecipitation()) {
			return;
		}
		BlockState snow = Blocks.SNOW.defaultBlockState();
		if (level.getBlockState(pos).isAir() && snow.canSurvive(level, pos)) {
			level.setBlockAndUpdate(pos, snow);
		}
	}

	private static void freezeAround(ServerPlayer player) {
		double radius = ModAttributes.value(player, ModAttributes.SNOW_TRAIL);
		if (radius <= 0) {
			return;
		}
		boolean battleRoyale = GameState.get(player.level().getServer()).battleRoyale();
		for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class,
				new AABB(player.blockPosition()).inflate(radius), e -> e != player && e.isAlive()
						&& e.distanceToSqr(player) <= radius * radius
						&& com.mayhem.combat.Targets.canHit(player, e))) {
			com.mayhem.combat.Frost.freeze(target, 40, 0, player);
		}
	}

	private static void waterDamage(ServerPlayer player) {
		double damage = ModAttributes.value(player, ModAttributes.WATER_WEAKNESS);
		// 용암 수영 중 용암은 물로 판정되지만(EntityLavaMixin) 블레이즈 약점은 실제 물·비에만
		boolean lavaOnly = com.mayhem.mobility.LavaSwim.has(player) && player.isInLava();
		if (damage > 0 && ModAttributes.drawback(player) && player.isInWaterOrRain() && !lavaOnly) {
			player.hurtServer(player.level(), player.damageSources().drown(), (float) damage);
		}
	}

	private static void deathExplosion(ServerPlayer player) {
		if (ModAttributes.value(player, ModAttributes.DEATH_EXPLOSION) <= 0) {
			return;
		}
		// 속성은 켜짐 표시(최대 1)라 종족 4단계 강화를 폭발력에 직접 곱한다
		float power = EXPLOSION_PER_20_HEALTH * player.getMaxHealth() / 20F * (ModAttributes.drawback(player) ? 1F : (float) RACE_BOOST);
		player.level().explode(player, null, KEEP_ITEMS, player.getX(), player.getY(), player.getZ(), power, false,
				Level.ExplosionInteraction.MOB);
	}

	private static final ExplosionDamageCalculator KEEP_ITEMS = new ExplosionDamageCalculator() {
		@Override
		public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
			return !(entity instanceof ItemEntity) && super.shouldDamageEntity(explosion, entity);
		}
	};

	/** 클라이언트 이동(로컬 플레이어)에서 매 tick: 골렘의 신체는 물에서 가라앉는다 */
	public static void sink(Player player) {
		if (player.isInWater() && !player.getAbilities().flying && ModAttributes.value(player, ModAttributes.HEAVY) > 0
				&& ModAttributes.drawback(player)) {
			player.setDeltaMovement(player.getDeltaMovement().add(0, -SINK_SPEED, 0));
		}
	}

	/** LivingEntityClimbMixin: 거미 다리 */
	public static boolean climbsWalls(LivingEntity entity) {
		return entity instanceof Player && entity.horizontalCollision && ModAttributes.value(entity, ModAttributes.WALL_CLIMB) > 0;
	}

	/** EntityWebMixin: 거미줄 무시 */
	public static boolean ignoresWeb(Entity entity, BlockState state) {
		return state.is(Blocks.COBWEB) && entity instanceof LivingEntity living
				&& ModAttributes.value(living, ModAttributes.WEB_IMMUNE) > 0;
	}

	public static void init() {
	}
}
