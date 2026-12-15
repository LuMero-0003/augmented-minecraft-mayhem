package com.mayhem.engineer;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Targets;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 드론(기술자, 2026-12-14, 속성 {@code mayhem:drone}): 주인 머리 위를 따라다니며 {@link #PERIOD}마다 주인이 최근
 * {@link #MEMORY}tick 안에 때린 대상에게 화살을 쏜다(피해 = {@link #ARROW_DAMAGE} × (1 + device_damage)). 저장하지 않고 속성이 없어지면 사라진다.
 * 모습은 클라이언트 DroneRenderer(아이템 모델 {@code mayhem:drone_model}).
 */
public class Drone extends Entity {
	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Mayhem.id("drone"));
	public static final EntityType<Drone> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
			EntityType.Builder.<Drone>of(Drone::new, MobCategory.MISC).sized(0.6F, 0.3F).noSave().noSummon().fireImmune()
					.clientTrackingRange(8).updateInterval(1).build(KEY));
	public static final int PERIOD = 20;
	public static final int MEMORY = 100;
	public static final double RANGE = 16;
	public static final double ARROW_DAMAGE = 3;

	private static final Map<UUID, UUID> DRONES = ServerMemory.map();

	private UUID owner;

	public Drone(EntityType<? extends Drone> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Drone::manage);
	}

	private static void manage(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean wanted = ModAttributes.value(player, ModAttributes.DRONE) > 0 && player.isAlive() && !player.isSpectator()
					&& GameState.get(server).allowsSkills();
			UUID id = DRONES.get(player.getUUID());
			Entity existing = id == null ? null : player.level().getEntity(id);
			if (!wanted) {
				if (existing != null) {
					existing.discard();
				}
				DRONES.remove(player.getUUID());
			} else if (existing == null || !existing.isAlive()) {
				Drone drone = new Drone(TYPE, player.level());
				drone.owner = player.getUUID();
				drone.snapTo(player.getX(), player.getY() + 2.5, player.getZ(), player.getYRot(), 0);
				player.level().addFreshEntity(drone);
				DRONES.put(player.getUUID(), drone.getUUID());
			}
		}
		DRONES.keySet().removeIf(owner -> server.getPlayerList().getPlayer(owner) == null);
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		if (player == null || player.level() != level || !player.getUUID().equals(owner)
				|| !getUUID().equals(DRONES.get(owner))) {
			discard();
			return;
		}
		// 주인 어깨 뒤 위쪽으로 부드럽게 따라간다
		Vec3 back = Vec3.directionFromRotation(0, player.getYRot()).scale(-0.8);
		Vec3 wanted = player.position().add(back.x, player.getBbHeight() + 0.9 + Math.sin(tickCount * 0.15) * 0.1, back.z);
		Vec3 pos = position();
		Vec3 next = wanted.distanceToSqr(pos) > 24 * 24 ? wanted : pos.add(wanted.subtract(pos).scale(0.25));
		setPos(next.x, next.y, next.z);
		if (tickCount % PERIOD != 0) {
			return;
		}
		LivingEntity target = player.getLastHurtMob();
		if (target == null || !target.isAlive() || player.tickCount - player.getLastHurtMobTimestamp() > MEMORY
				|| target.distanceToSqr(this) > RANGE * RANGE || !Targets.canHit(player, target)) {
			return;
		}
		Vec3 muzzle = position();
		Vec3 aim = target.getBoundingBox().getCenter().subtract(muzzle);
		setYRot((float) (Mth.atan2(aim.z, aim.x) * Mth.RAD_TO_DEG) - 90F);
		Arrow arrow = new Arrow(level, muzzle.x, muzzle.y, muzzle.z, new ItemStack(Items.ARROW), null);
		arrow.setOwner(player);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		arrow.setBaseDamage(ARROW_DAMAGE * (1 + ModAttributes.value(player, ModAttributes.DEVICE_DAMAGE)));
		Vec3 start = muzzle.add(aim.normalize().scale(0.5));
		arrow.setPos(start.x, start.y, start.z);
		arrow.shoot(aim.x, aim.y + aim.horizontalDistance() * 0.04, aim.z, 2.4F, 0.5F);
		level.addFreshEntity(arrow);
		level.playSound(null, getX(), getY(), getZ(), ModSounds.SKILL_TURRET, SoundSource.PLAYERS, 0.6F, 1.5F);
		level.sendParticles(ParticleTypes.SMOKE, start.x, start.y, start.z, 2, 0.05, 0.05, 0.05, 0.01);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distanceSqr) {
		double range = 64 * getViewScale();
		return distanceSqr < range * range;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
