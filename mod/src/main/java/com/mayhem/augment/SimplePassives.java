package com.mayhem.augment;

import com.mayhem.ServerMemory;
import com.mayhem.combat.AugmentDamage;
import com.mayhem.combat.Targets;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.SkillService;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * 시너지 없는 증강 50종 중 작은 패시브(2026-12-13). 피해 배율은 {@code combat/DamageMods}.
 * <ul>
 * <li>{@code extra_log}(확률): 원목을 캘 때 그 원목 1개 더 / {@code harvest_hand}: 다 자란 작물 우클릭 = 수확 후 다시 심기</li>
 * <li>{@code homing}: 1초마다 스폰 지점 방향 화살표·거리를 액션바에 / {@code sixth_sense}(칸): 적대 몹이 나를 대상으로 잡으면 본인에게만 알림음</li>
 * <li>{@code magnet}(칸): 줍는 범위 + / {@code miners_lamp}(밝기): 하늘빛이 어두운 곳에서 눈높이에 보이지 않는 빛 블록을 둔다(옮기면 지움)</li>
 * <li>{@code keep_xp}: 사망해도 바닐라 경험치 유지(구슬 안 떨굼, PlayerXpMixin) / {@code respawn_bonus}(초): 부활 뒤 저항 II(불사조 부활 포함)</li>
 * <li>{@code deep_sleep}(초): 자고 일어나 낮이면 재생 I / {@code meat_lover}(초): 고기를 먹으면 재생 I</li>
 * <li>{@code antidote}: 받는 해로운 효과 지속시간 × (1 − 값) / {@code quick_recovery}(초): 전투가 끝나면 재생 III</li>
 * <li>{@code shield_generator}(상한): {@link #SHIELD_DELAY} 동안 피해를 받지 않으면 흡수 {@link #SHIELD_CHARGE} 충전(최대 흡수 속성도 필요)</li>
 * <li>{@code shield_counter}(피해): 방패로 근접 공격을 막으면 공격자에게 피해 / {@code cleave}(비율): 근접 적중 시 대상 주변 {@link #CLEAVE_RADIUS}칸 적에게 피해 × 비율</li>
 * </ul>
 */
public final class SimplePassives {
	public static final int SHIELD_DELAY = 100;
	public static final float SHIELD_CHARGE = 2F;
	public static final double CLEAVE_RADIUS = 2;
	public static final int SIXTH_SENSE_COOLDOWN = 40;
	private static final String[] ARROWS = { "↑", "↗", "→", "↘", "↓", "↙", "←", "↖" };

	private static final Map<UUID, Integer> LAST_HURT = ServerMemory.map();
	private static final Map<UUID, Integer> LAST_CHARGE = ServerMemory.map();
	private static final Map<UUID, Integer> LAST_ALERT = ServerMemory.map();
	private static final Set<UUID> WAS_IN_COMBAT = ServerMemory.set();
	private static final Map<UUID, GlobalPos> LAMPS = ServerMemory.map();

	private SimplePassives() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel && state.is(BlockTags.LOGS)
					&& GameState.get(serverLevel.getServer()).isPlaying()
					&& serverPlayer.getRandom().nextDouble() < ModAttributes.value(serverPlayer, ModAttributes.EXTRA_LOG)) {
				Block.popResource(serverLevel, pos, new ItemStack(state.getBlock().asItem()));
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)
					|| hand != InteractionHand.MAIN_HAND || ModAttributes.value(player, ModAttributes.HARVEST_HAND) <= 0) {
				return InteractionResult.PASS;
			}
			return harvest(serverLevel, serverPlayer, hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(SimplePassives::tick);
		ServerPlayerEvents.AFTER_RESPAWN.register(com.mayhem.Mayhem.AFTER_COPY, (oldPlayer, newPlayer, alive) -> {
			if (alive) {
				return;
			}
			if (ModAttributes.value(oldPlayer, ModAttributes.KEEP_XP) > 0) {
				newPlayer.experienceLevel = oldPlayer.experienceLevel;
				newPlayer.totalExperience = oldPlayer.totalExperience;
				newPlayer.experienceProgress = oldPlayer.experienceProgress;
			}
		});
		EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player && sleptThroughNight(player)) {
				double seconds = ModAttributes.value(player, ModAttributes.DEEP_SLEEP);
				if (seconds > 0) {
					player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) Math.round(seconds * 20), 0));
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && taken > 0) {
				LAST_HURT.put(player.getUUID(), player.level().getServer().getTickCount());
			}
			cleave(entity, source, taken);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			removeLamp(server, id);
			LAST_HURT.remove(id);
			LAST_CHARGE.remove(id);
			LAST_ALERT.remove(id);
			WAS_IN_COMBAT.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : Set.copyOf(LAMPS.keySet())) {
				removeLamp(server, id);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator()) {
				removeLamp(server, player.getUUID());
				continue;
			}
			double magnet = ModAttributes.value(player, ModAttributes.MAGNET);
			if (magnet > 0) {
				magnet(player, magnet);
			}
			if (now % 5 == 0) {
				lamp(player);
			}
			if (now % 20 == 0) {
				homing(player);
				recovery(player);
				shieldGenerator(player, now);
			}
		}
	}

	// ---- 수확 ----

	private static boolean harvest(ServerLevel level, ServerPlayer player, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) {
			return false;
		}
		boolean seedTaken = false;
		for (ItemStack drop : Block.getDrops(state, level, pos, null, player, player.getMainHandItem())) {
			if (!seedTaken && drop.is(state.getBlock().asItem())) {
				drop.shrink(1);
				seedTaken = true;
			}
			if (!drop.isEmpty()) {
				Block.popResource(level, pos, drop);
			}
		}
		level.setBlockAndUpdate(pos, crop.getStateForAge(0));
		// 캔 것과 똑같이: 풍년·경험의 씨앗
		if (GameState.get(level.getServer()).isPlaying()) {
			MiscPassives.bumperHarvest(level, player, pos, state);
		}
		com.mayhem.farm.FarmerSkills.harvest(level, player, pos, state);
		level.playSound(null, pos, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 0.8F, 1F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
		return true;
	}

	// ---- 이동·감각 ----

	private static void magnet(ServerPlayer player, double range) {
		AABB box = player.getBoundingBox().inflate(1 + range, 0.5 + range, 1 + range);
		for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, box)) {
			item.playerTouch(player);
		}
		for (ExperienceOrb orb : player.level().getEntitiesOfClass(ExperienceOrb.class, box)) {
			orb.playerTouch(player);
		}
	}

	private static void homing(ServerPlayer player) {
		if (ModAttributes.value(player, ModAttributes.HOMING) <= 0) {
			return;
		}
		ServerPlayer.RespawnConfig config = player.getRespawnConfig();
		var data = config != null ? config.respawnData() : player.level().getServer().getRespawnData();
		if (!data.dimension().equals(player.level().dimension())) {
			player.sendSystemMessage(Component.translatable("mayhem.homing.other_dimension"), true);
			return;
		}
		BlockPos target = data.pos();
		double dx = target.getX() + 0.5 - player.getX();
		double dz = target.getZ() + 0.5 - player.getZ();
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		int index = Math.floorMod(Math.round((float) Mth.wrapDegrees(yaw - player.getYRot()) / 45F), 8);
		int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
		player.sendSystemMessage(Component.translatable("mayhem.homing.arrow", ARROWS[index], distance), true);
	}

	/** MobTargetMixin: 몹이 대상을 바꿀 때 */
	public static void onTarget(Mob mob, @Nullable LivingEntity target) {
		if (!(target instanceof ServerPlayer player) || !(mob instanceof Enemy) || mob.getTarget() == player) {
			return;
		}
		double range = ModAttributes.value(player, ModAttributes.SIXTH_SENSE);
		if (range <= 0 || mob.distanceToSqr(player) > range * range) {
			return;
		}
		int now = player.level().getServer().getTickCount();
		Integer last = LAST_ALERT.get(player.getUUID());
		if (last != null && now - last < SIXTH_SENSE_COOLDOWN) {
			return;
		}
		LAST_ALERT.put(player.getUUID(), now);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(ModSounds.SKILL_SIXTH_SENSE,
				SoundSource.HOSTILE, player.getX(), player.getEyeY(), player.getZ(), 1F, 1F, player.getRandom().nextLong()));
	}

	// ---- 광부의 등불 ----

	private static void lamp(ServerPlayer player) {
		double brightness = ModAttributes.value(player, ModAttributes.MINERS_LAMP);
		ServerLevel level = player.level();
		BlockPos pos = BlockPos.containing(player.getEyePosition());
		GlobalPos current = LAMPS.get(player.getUUID());
		boolean dark = level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken() <= Conditions.DARK_LIGHT;
		if (brightness <= 0 || !dark) {
			removeLamp(level.getServer(), player.getUUID());
			return;
		}
		if (current != null && current.dimension().equals(level.dimension()) && current.pos().equals(pos)) {
			return;
		}
		removeLamp(level.getServer(), player.getUUID());
		BlockState state = level.getBlockState(pos);
		boolean water = state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource() && state.is(Blocks.WATER);
		if (!state.isAir() && !water) {
			return;
		}
		int light = Math.clamp(Math.round(brightness), 1, 15);
		level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light)
				.setValue(BlockStateProperties.WATERLOGGED, water), Block.UPDATE_CLIENTS);
		LAMPS.put(player.getUUID(), GlobalPos.of(level.dimension(), pos));
	}

	private static void removeLamp(MinecraftServer server, UUID id) {
		GlobalPos lamp = LAMPS.remove(id);
		if (lamp == null) {
			return;
		}
		ServerLevel level = server.getLevel(lamp.dimension());
		if (level == null || !level.isLoaded(lamp.pos())) {
			return;
		}
		BlockState state = level.getBlockState(lamp.pos());
		if (state.is(Blocks.LIGHT)) {
			level.setBlock(lamp.pos(), state.getValue(BlockStateProperties.WATERLOGGED) ? Blocks.WATER.defaultBlockState()
					: Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	// ---- 회복·보호 ----

	/** 끝까지 자서 아침이 됐는가. 깨는 순간 시각은 아침이지만 하늘 밝기는 아직 갱신되지 않아 밝기로는 알 수 없다 */
	private static boolean sleptThroughNight(ServerPlayer player) {
		return player.isSleepingLongEnough() && Conditions.morning(player);
	}

	/** 부활로 친다: 부활 보너스 + 불굴 4단계(source respawned) */
	public static void revived(ServerPlayer player) {
		respawnBonus(player);
		BuffTimers.mark(player, "respawn");
	}

	/** 부활 직후. 바닐라 리스폰은 증강 속성을 다시 붙인 뒤(Mayhem), 배틀로얄은 부활 대기가 끝났을 때(BrRespawn) 부른다 */
	public static void respawnBonus(ServerPlayer player) {
		double seconds = ModAttributes.value(player, ModAttributes.RESPAWN_BONUS);
		if (seconds > 0) {
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, (int) Math.round(seconds * 20), 1));
		}
	}

	/** FoodPropertiesMixin: 음식을 먹은 뒤 */
	public static void afterEat(LivingEntity entity, ItemStack stack) {
		double seconds = ModAttributes.value(entity, ModAttributes.MEAT_LOVER);
		// 2026-12-14: 익힌 고기만(아이템 태그 mayhem:cooked_meat)
		if (seconds > 0 && stack.is(COOKED_MEAT)) {
			entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) Math.round(seconds * 20), 0));
		}
		com.mayhem.farm.Gourmet.afterEat(entity, stack);
	}

	public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> COOKED_MEAT = net.minecraft.tags.TagKey.create(
			net.minecraft.core.registries.Registries.ITEM, com.mayhem.Mayhem.id("cooked_meat"));

	/** LivingEntityEffectMixin: 해독제 */
	public static MobEffectInstance antidote(LivingEntity entity, MobEffectInstance effect) {
		double cut = ModAttributes.value(entity, ModAttributes.ANTIDOTE);
		if (cut <= 0 || effect.isInfiniteDuration() || effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
			return effect;
		}
		int duration = Math.max(1, (int) Math.round(effect.getDuration() * (1 - cut)));
		return new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(), effect.isAmbient(), effect.isVisible(),
				effect.showIcon());
	}

	private static void recovery(ServerPlayer player) {
		boolean combat = CombatTracker.inCombat(player);
		boolean was = combat ? !WAS_IN_COMBAT.add(player.getUUID()) : WAS_IN_COMBAT.remove(player.getUUID());
		double seconds = ModAttributes.value(player, ModAttributes.QUICK_RECOVERY);
		if (!combat && was && seconds > 0) {
			player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) Math.round(seconds * 20), 2));
			player.level().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.8, player.getZ(), 3, 0.3, 0.2, 0.3, 0);
		}
	}

	private static void shieldGenerator(ServerPlayer player, int now) {
		double cap = ModAttributes.value(player, ModAttributes.SHIELD_GENERATOR);
		if (cap <= 0) {
			return;
		}
		int sinceHurt = now - LAST_HURT.getOrDefault(player.getUUID(), Integer.MIN_VALUE / 2);
		int sinceCharge = now - LAST_CHARGE.getOrDefault(player.getUUID(), Integer.MIN_VALUE / 2);
		float current = player.getAbsorptionAmount();
		if (sinceHurt < SHIELD_DELAY || sinceCharge < SHIELD_DELAY || current >= cap) {
			return;
		}
		player.setAbsorptionAmount(Math.min((float) cap, current + SHIELD_CHARGE));
		if (player.getAbsorptionAmount() > current) {
			LAST_CHARGE.put(player.getUUID(), now);
			player.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1, player.getZ(), 12, 0.4, 0.6,
					0.4, 0.05);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_SHIELD_CHARGE,
					SoundSource.PLAYERS, 0.6F, 1F);
		}
	}

	/** LivingEntityDamageMixin: 방패로 막았을 때 */
	public static void onShieldBlock(LivingEntity entity, DamageSource source, float blocked) {
		if (!(entity instanceof ServerPlayer player) || blocked <= 0
				|| !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker) {
			return;
		}
		float damage = (float) ModAttributes.value(player, ModAttributes.SHIELD_COUNTER);
		if (damage <= 0 || !Targets.canHit(player, attacker)) {
			return;
		}
		SkillService.runGuarded(() -> AugmentDamage.deal(player, attacker, player.damageSources().thorns(player), damage, false));
		player.level().sendParticles(ParticleTypes.CRIT, attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.6,
				attacker.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_SHIELD_COUNTER,
				SoundSource.PLAYERS, 0.8F, 1F);
	}

	private static void cleave(LivingEntity target, DamageSource source, float taken) {
		if (taken <= 0 || SkillService.isRunning() || !source.is(DamageTypes.PLAYER_ATTACK)
				|| !(source.getDirectEntity() instanceof ServerPlayer attacker) || attacker == target) {
			return;
		}
		double ratio = ModAttributes.value(attacker, ModAttributes.CLEAVE);
		if (ratio <= 0) {
			return;
		}
		float damage = (float) (taken * ratio);
		var around = target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(CLEAVE_RADIUS),
				e -> e != target && Targets.canHit(attacker, e));
		if (around.isEmpty()) {
			return;
		}
		SkillService.runGuarded(() -> around.forEach(e -> AugmentDamage.deal(attacker, e, attacker.damageSources().playerAttack(attacker),
				damage, false)));
		ServerLevel level = (ServerLevel) target.level();
		// 대상 둘레를 도는 휘두름 궤적 + 반경(2칸)까지 퍼지는 고리(SkillFx cleave), 적중음은 한 번(전용 묵직한 타격음)
		com.mayhem.fx.SkillFx.spawn(level, target.position().add(0, target.getBbHeight() * 0.5, 0), "cleave", (float) CLEAVE_RADIUS, 9,
				null);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 1, 0,
				0, 0, 0);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), ModSounds.SKILL_CLEAVE, SoundSource.PLAYERS, 1F, 1F);
	}

	public static void init() {
	}
}
