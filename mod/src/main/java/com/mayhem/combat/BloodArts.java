package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentMarks;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;

/**
 * 혈귀 시너지·증강(2026-12-14). 흡혈 ×2(혈귀 2)는 {@link Skills} lifesteal이 본다.
 * <ul>
 * <li>{@code blood_growth}(혈귀 4): 배틀로얄이 아니면 처치 3번마다 최대 체력 +0.5, 배틀로얄은 플레이어 처치마다 +2(둘 다 최대 +10).
 * 누적은 AugmentMarks {@code blood_growth}(체력 ×10, 게임마다 초기화).</li>
 * <li>{@code blood_scent}(혈향): 반경 안 체력 50% 이하 적을 나에게만 발광.</li>
 * <li>{@code blood_feast}(피의 만찬): 출혈 중인 적을 처치하면 값만큼 회복.</li>
 * <li>{@code sun_burn}(뱀파이어 단점): 낮에 하늘이 보이면 불이 붙는다(투구가 있으면 없음, 물·비 제외).</li>
 * <li>스킬 blood_magic(피의 마법): 체력 6을 써서 8칸 안 적에게 출혈 III 5초.</li>
 * </ul>
 */
public final class BloodArts {
	public static final int KILLS_PER_GROWTH = 3;
	public static final int GROWTH_CAP_TENTHS = 100;
	private static final Identifier GROWTH_ID = Mayhem.id("blood_growth");
	public static final double MAGIC_RADIUS = 8;
	public static final float MAGIC_COST = 6F;

	private BloodArts() {
	}

	public static void register() {
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player) {
				onKill(player, killed);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				server.getPlayerList().getPlayers().forEach(BloodArts::tick);
			}
		});
	}

	private static void onKill(ServerPlayer player, LivingEntity killed) {
		if (!GameState.get(player.level().getServer()).allowsSkills()) {
			return;
		}
		double feast = ModAttributes.value(player, ModAttributes.BLOOD_FEAST);
		if (feast > 0 && killed.hasEffect(Bleed.BLEEDING)) {
			player.heal((float) feast);
			player.level().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.8, player.getZ(), 3, 0.3, 0.2, 0.3, 0);
		}
		if (ModAttributes.value(player, ModAttributes.BLOOD_GROWTH) <= 0) {
			return;
		}
		int gain;
		if (GameState.get(player.level().getServer()).battleRoyale()) {
			gain = killed instanceof Player ? 20 : 0;
		} else {
			gain = AugmentMarks.add(player, "blood_kills", 1) % KILLS_PER_GROWTH == 0 ? 5 : 0;
		}
		int before = AugmentMarks.get(player, "blood_growth", 0);
		if (gain > 0 && before < GROWTH_CAP_TENTHS) {
			AugmentMarks.set(player, "blood_growth", Math.min(GROWTH_CAP_TENTHS, before + gain));
			applyGrowth(player);
			player.level().sendParticles(new DustParticleOptions(0x990000, 1.2F), player.getX(), player.getY() + 1, player.getZ(), 12, 0.4,
					0.6, 0.4, 0);
		}
	}

	private static void applyGrowth(ServerPlayer player) {
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		double amount = ModAttributes.value(player, ModAttributes.BLOOD_GROWTH) > 0 ? AugmentMarks.get(player, "blood_growth", 0) / 10.0 : 0;
		AttributeModifier current = health.getModifier(GROWTH_ID);
		if (amount <= 0) {
			if (current != null) {
				health.removeModifier(GROWTH_ID);
			}
			return;
		}
		if (current == null || current.amount() != amount) {
			health.addOrUpdateTransientModifier(new AttributeModifier(GROWTH_ID, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	private static void tick(ServerPlayer player) {
		applyGrowth(player);
		if (!player.isAlive() || player.isSpectator() || !GameState.get(player.level().getServer()).allowsSkills()) {
			return;
		}
		double scent = ModAttributes.value(player, ModAttributes.BLOOD_SCENT);
		if (scent > 0) {
			for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(scent),
					e -> e.getHealth() <= e.getMaxHealth() * 0.5F && Targets.canHit(player, e))) {
				com.mayhem.stealth.Scout.mark(player, e, 30);
			}
		}
		if (ModAttributes.value(player, ModAttributes.SUN_BURN) > 0 && ModAttributes.drawback(player)) {
			ServerLevel level = player.level();
			boolean day = com.mayhem.augment.Conditions.When.DAY.test(player);
			if (day && !player.isInWaterOrRain() && level.getBrightness(LightLayer.SKY, player.blockPosition().above()) >= 15
					&& player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
				player.igniteForSeconds(3);
			}
		}
	}

	/** 피의 마법(액티브) */
	public static boolean bloodMagic(Skill.Context c) {
		ServerPlayer player = c.player();
		if (player.getHealth() <= MAGIC_COST + 1) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mayhem.skill.blood_magic.low_health"), true);
			return false;
		}
		player.hurtServer(player.level(), player.damageSources().magic(), MAGIC_COST);
		ServerLevel level = player.level();
		double radius = MAGIC_RADIUS * c.power();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
				e -> Targets.canHit(player, e) && e.distanceToSqr(player) <= radius * radius)) {
			Bleed.apply(e, 100, 2, player);
			level.sendParticles(new DustParticleOptions(0xB00000, 1.5F), e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 10, 0.3,
					0.4, 0.3, 0);
		}
		com.mayhem.fx.SkillFx.spawn(level, player.position(), "blood_ring", (float) radius, 16, null);
		Skills.sound(player, ModSounds.SKILL_BLOOD_MAGIC, 1F);
		Skills.cue(player, "rage", 10);
		return true;
	}
}
