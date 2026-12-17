package com.mayhem.fx;

import com.mayhem.Mayhem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 스킬 월드 이펙트(2026-12-13): 서버가 잠깐 띄우는 보이지 않는 엔티티. 바닐라 엔티티 추적으로 주변 플레이어 모두에게 보이고,
 * 클라이언트 {@code SkillFxRenderer}가 종류({@link #kind()})에 맞는 이펙트(빛나는 띠·고리 등)를 그린다.
 * 저장하지 않고 {@link #lifetime()} tick 뒤 사라진다. 따라가는 대상이 있으면 매 tick 그 발밑으로 옮긴다.
 */
public class SkillFx extends Entity {
	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Mayhem.id("skill_fx"));
	public static final EntityType<SkillFx> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
			EntityType.Builder.<SkillFx>of(SkillFx::new, MobCategory.MISC).sized(0.1F, 0.1F).noSave().noSummon()
					.fireImmune().clientTrackingRange(8).updateInterval(1).build(KEY));

	private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(SkillFx.class,
			EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(SkillFx.class,
			EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(SkillFx.class,
			EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> FOLLOW = SynchedEntityData.defineId(SkillFx.class,
			EntityDataSerializers.INT);

	public SkillFx(EntityType<? extends SkillFx> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	/** 서버: 이펙트를 띄운다. follow가 있으면 그 엔티티를 따라간다. */
	public static SkillFx spawn(ServerLevel level, Vec3 at, String kind, float radius, int lifetime, Entity follow) {
		return spawn(level, at, kind, radius, lifetime, follow, 0F, 0F);
	}

	/** yRot·xRot은 생성 패킷으로 함께 가는 값: kind마다 쓰는 뜻이 다르다(산데비스탄 잔상 = 몸 방향·팔다리 흔들림 각도). */
	public static SkillFx spawn(ServerLevel level, Vec3 at, String kind, float radius, int lifetime, Entity follow, float yRot, float xRot) {
		SkillFx fx = new SkillFx(TYPE, level);
		fx.setPos(at);
		fx.setYRot(yRot);
		fx.setXRot(xRot);
		fx.entityData.set(KIND, kind);
		fx.entityData.set(RADIUS, radius);
		fx.entityData.set(LIFETIME, lifetime);
		fx.entityData.set(FOLLOW, follow == null ? -1 : follow.getId());
		level.addFreshEntity(fx);
		return fx;
	}

	/** 클라이언트 전용 미리보기(조준 범위 등): 서버에 없는 엔티티를 만든다. 레벨에 넣고 빼는 건 호출한 쪽이 한다. */
	public static SkillFx preview(Level level, String kind, float radius) {
		SkillFx fx = new SkillFx(TYPE, level);
		fx.entityData.set(KIND, kind);
		fx.entityData.set(RADIUS, radius);
		return fx;
	}

	public void setRadius(float radius) {
		entityData.set(RADIUS, radius);
	}

	public static void register() {
		// 클래스 로딩으로 엔티티 타입 등록
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(KIND, "");
		builder.define(RADIUS, 1F);
		builder.define(LIFETIME, 10);
		builder.define(FOLLOW, -1);
	}

	public String kind() {
		return entityData.get(KIND);
	}

	public float radius() {
		return entityData.get(RADIUS);
	}

	public int lifetime() {
		return entityData.get(LIFETIME);
	}

	public Entity followed() {
		int id = entityData.get(FOLLOW);
		return id < 0 ? null : level().getEntity(id);
	}

	@Override
	public void tick() {
		super.tick();
		Entity follow = followed();
		// 갈고리는 걸린 지점에 고정하고 따라갈 대상은 밧줄 시작점(손)으로만 쓴다
		if (follow != null && follow.isAlive() && !"grapple".equals(kind())) {
			setPos(follow.position());
		}
		// 따라가던 대상이 사라지거나 죽으면 같이 끝난다(머리 위 아이콘 등)
		if (!level().isClientSide() && entityData.get(FOLLOW) >= 0 && (follow == null || !follow.isAlive()
				|| com.mayhem.combat.WaterPrison.FX.equals(kind()) && follow instanceof net.minecraft.world.entity.LivingEntity living
						&& !com.mayhem.combat.WaterPrison.active(living))) {
			discard();
			return;
		}
		if (!level().isClientSide() && tickCount >= lifetime()) {
			discard();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	/**
	 * 바닐라는 렌더 거리를 판정 상자 크기(0.1 × 64 = 6.4칸)로 정해, 조금만 떨어져도 다른 플레이어의 이펙트가 안 보인다.
	 * 이펙트 크기와 무관하게 64칸(시야 거리 배율 적용)까지 그린다.
	 */
	@Override
	public boolean shouldRenderAtSqrDistance(double distanceSqr) {
		double range = 64 * getViewScale();
		return distanceSqr < range * range;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
