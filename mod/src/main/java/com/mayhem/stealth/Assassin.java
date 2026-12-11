package com.mayhem.stealth;

import com.mayhem.Mayhem;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 암살자 증강·시너지.
 * <ul>
 * <li>{@code mayhem:detection}·{@code mayhem:sneak_detection}(웅크린 동안): 몹이 알아채는 거리 감소 비율.
 * 바닐라 {@code LivingEntity.getVisibilityPercent}에 곱한다({@code mixin/LivingEntityStealthMixin}).</li>
 * <li>{@code mayhem:backstab}: 뒤에서 근접 공격하면 치명타(피해 ×{@link #BACKSTAB_MULTIPLIER}).</li>
 * <li>{@code mayhem:armor_pierce}: 대상 방어력을 그만큼 무시하고 방어구 내구도 소모 2배.</li>
 * <li>{@code mayhem:sneak_vanish}: {@link #SNEAK_VANISH_TICKS} 동안 웅크리고 있으면 투명화(웅크리는 동안 유지).</li>
 * <li>스킬 {@code vanish}: 완전 투명화(투명화 + 다른 플레이어에게 장비를 빈 칸으로 보냄), 스킬 {@code shadow_step}: 대상 뒤로 순간이동.</li>
 * </ul>
 */
public final class Assassin {
	public static final Holder<Attribute> DETECTION = attribute("detection", 0.95);
	public static final Holder<Attribute> SNEAK_DETECTION = attribute("sneak_detection", 0.95);
	public static final Holder<Attribute> BACKSTAB = attribute("backstab", 1);
	public static final Holder<Attribute> ARMOR_PIERCE = attribute("armor_pierce", 30);
	public static final Holder<Attribute> SNEAK_VANISH = attribute("sneak_vanish", 1);

	public static final float BACKSTAB_MULTIPLIER = 1.5F;
	public static final int SNEAK_VANISH_TICKS = 50;
	public static final int VANISH_TICKS = 60;
	public static final double SHADOW_STEP_RANGE = 16;

	private static final Map<UUID, Integer> SNEAK_START = new HashMap<>();
	/** 완전 투명화가 끝나는 서버 tick */
	private static final Map<UUID, Integer> VANISHED = new HashMap<>();

	private Assassin() {
	}

	private static Holder<Attribute> attribute(String name, double max) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Assassin::tick);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.getAttributeValue(SNEAK_VANISH) > 0 && player.isShiftKeyDown() && !player.isSpectator()) {
				int start = SNEAK_START.computeIfAbsent(player.getUUID(), id -> now);
				if (now - start >= SNEAK_VANISH_TICKS && now % 5 == 0) {
					player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 10, 0, true, false, true));
				}
			} else {
				SNEAK_START.remove(player.getUUID());
			}
		}
		var iterator = VANISHED.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				iterator.remove();
				continue;
			}
			if (now >= entry.getValue() || !player.isAlive()) {
				iterator.remove();
				sendEquipment(player, false);
			} else if (now % 10 == 0) {
				sendEquipment(player, true);
			}
		}
	}

	public static boolean isVanished(Entity entity) {
		return VANISHED.containsKey(entity.getUUID());
	}

	/** 다른 플레이어에게 이 플레이어의 장비를 빈 칸(hidden) 또는 실제 장비로 보낸다. */
	private static void sendEquipment(ServerPlayer player, boolean hidden) {
		List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot == EquipmentSlot.BODY || slot == EquipmentSlot.SADDLE) {
				continue;
			}
			slots.add(Pair.of(slot, hidden ? ItemStack.EMPTY : player.getItemBySlot(slot).copy()));
		}
		player.level().getChunkSource().sendToTrackingPlayers(player,
				new ClientboundSetEquipmentPacket(player.getId(), slots));
	}

	/** 몹이 알아채는 거리 배율(getVisibilityPercent에 곱함) */
	public static double visibility(LivingEntity entity) {
		if (!(entity instanceof ServerPlayer player)) {
			return 1;
		}
		double scale = 1 - player.getAttributeValue(DETECTION);
		if (player.isShiftKeyDown()) {
			scale *= 1 - player.getAttributeValue(SNEAK_DETECTION);
		}
		return Math.max(0.05, scale);
	}

	/** 뒤치기: 공격자가 대상의 등 쪽(몸 방향과 반대 반구)에서 직접 근접 공격하면 피해 배율. */
	public static float backstab(LivingEntity target, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof ServerPlayer attacker) || source.getDirectEntity() != attacker
				|| attacker == target || attacker.getAttributeValue(BACKSTAB) <= 0) {
			return amount;
		}
		Vec3 facing = Vec3.directionFromRotation(0, target.getYHeadRot()).multiply(1, 0, 1);
		Vec3 toAttacker = attacker.position().subtract(target.position()).multiply(1, 0, 1);
		if (facing.lengthSqr() < 1.0E-4 || toAttacker.lengthSqr() < 1.0E-4
				|| facing.normalize().dot(toAttacker.normalize()) > -0.3) {
			return amount;
		}
		ServerLevel level = attacker.level();
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(),
				12, 0.3, 0.3, 0.3, 0.1);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
				SoundSource.PLAYERS, 1F, 1F);
		return amount * BACKSTAB_MULTIPLIER;
	}

	/** 공격자의 방어구 관통 수치(없으면 0) */
	public static double armorPierce(DamageSource source) {
		return source.getEntity() instanceof ServerPlayer attacker ? attacker.getAttributeValue(ARMOR_PIERCE) : 0;
	}

	/** 스킬 vanish: 3초 × power 완전 투명화 */
	public static boolean vanish(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(VANISH_TICKS * c.power());
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, ticks, 0, false, false, true));
		VANISHED.put(player.getUUID(), player.level().getServer().getTickCount() + ticks);
		sendEquipment(player, true);
		player.level().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 20,
				0.4, 0.6, 0.4, 0.02);
		Skills.sound(player, ModSounds.SKILL_TELEPORT, 0.6F);
		return true;
	}

	/** 스킬 shadow_step: 조준선 근처 {@link #SHADOW_STEP_RANGE}칸 안 대상의 등 뒤로 순간이동해 대상을 바라본다. */
	public static boolean shadowStep(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		LivingEntity target = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SHADOW_STEP_RANGE),
				e -> e != player && e.isAlive() && !e.isSpectator() && e != player.getVehicle()
						&& e.distanceToSqr(player) <= SHADOW_STEP_RANGE * SHADOW_STEP_RANGE && player.hasLineOfSight(e)
						&& e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > Math.cos(Math.toRadians(15)))
				.stream().min(Comparator.comparingDouble(e -> -e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look)))
				.orElse(null);
		if (target == null) {
			return false;
		}
		Vec3 back = Vec3.directionFromRotation(0, target.getYHeadRot()).multiply(-1, 0, -1).normalize();
		double distance = target.getBbWidth() / 2 + 0.9;
		Vec3 from = player.position();
		for (Vec3 offset : List.of(back, back.yRot((float) Math.toRadians(45)), back.yRot((float) Math.toRadians(-45)),
				back.yRot((float) Math.toRadians(90)), back.yRot((float) Math.toRadians(-90)))) {
			Vec3 at = target.position().add(offset.scale(distance));
			if (level.noCollision(player, player.getBoundingBox().move(at.subtract(from)))) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y + 1, from.z, 20, 0.3, 0.5, 0.3, 0.02);
				Vec3 face = target.position().subtract(at);
				float yaw = (float) (Math.atan2(face.z, face.x) * 180 / Math.PI) - 90F;
				player.teleportTo(level, at.x, at.y, at.z, java.util.Set.of(), yaw, player.getXRot(), true);
				player.resetFallDistance();
				level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1, at.z, 20, 0.3, 0.5, 0.3, 0.02);
				Skills.sound(player, ModSounds.SKILL_TELEPORT, 0.8F);
				return true;
			}
		}
		return false;
	}

	public static void init() {
	}
}
