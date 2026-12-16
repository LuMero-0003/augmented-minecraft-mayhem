package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 정예 몹(서버 전용): 그룹 진영 증강 + 그 그룹 뽑기 목록의 추가 증강 2개를 가진 강한 몹.
 * 처치(플레이어 기여)하면 추가 증강을 그 그룹 뽑기 목록에서 이번 게임 동안 봉인하고, 처치자는 선택권·조각을 받는다.
 * 멀리서 알아볼 수 있게(붉은 빛줄기·오라·이름·보스바), 도망칠 수 있게(이동 속도 상한·추적 거리) 만든다.
 */
public final class Elites {
	public record Elite(Identifier group, List<Identifier> extra, int forgeExtra, int gameId, long expireTick) {
		public static final Codec<Elite> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Identifier.CODEC.fieldOf("group").forGetter(Elite::group),
				Identifier.CODEC.listOf().fieldOf("extra").forGetter(Elite::extra),
				Codec.INT.fieldOf("forge_extra").forGetter(Elite::forgeExtra),
				Codec.INT.fieldOf("game_id").forGetter(Elite::gameId),
				Codec.LONG.fieldOf("expire_tick").forGetter(Elite::expireTick)
		).apply(instance, Elite::new));
	}

	public static final AttachmentType<Elite> ELITE = AttachmentRegistry.<Elite>builder()
			.persistent(Elite.CODEC)
			.buildAndRegister(Mayhem.id("elite"));

	static final Identifier HEALTH_MODIFIER = Mayhem.id("elite_health");
	static final Identifier SPEED_CAP = Mayhem.id("elite_speed_cap");
	public static final int EXTRA = 2;
	public static final int SPAWN_INTERVAL = 1200;
	static final int MIN_DISTANCE = 24;
	static final int MAX_DISTANCE = 48;
	static final int SPAWN_PROTECT = 64;
	static final double LEASH = 24;
	static final double NOTICE = 32;
	static final double BAR_DROP = 48;
	static final double SPEED_SCALE = 0.9;
	static final int BEAM_HEIGHT = 32;
	private static final DustParticleOptions BEAM = new DustParticleOptions(0xFF2020, 1.6F);

	private static final Map<UUID, ServerBossEvent> BARS = ServerMemory.map();

	private Elites() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				update(server);
			}
			if (server.getTickCount() % SPAWN_INTERVAL == 0) {
				trySpawn(server);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob mob && isElite(mob)) {
				onDeath(mob, source);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && isElite(mob)) {
				onLoad(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			TRACKED.remove(entity);
			dropBar(entity.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BARS.values().forEach(ServerBossEvent::removeAllPlayers);
			BARS.clear();
			TRACKED.clear();
		});
	}

	public static boolean isElite(Mob mob) {
		return mob.hasAttached(ELITE);
	}

	/** 그 그룹의 다음 라운드 등급 후보 우선으로 추가 증강 2개, 모자라면 모자란 수 × 2 단련. */
	public static Elite compose(MinecraftServer server, Identifier group, RandomSource random) {
		GameState state = GameState.get(server);
		MonsterFaction faction = MonsterFaction.get(server);
		AugmentTier tier = MonsterRules.roundTier(faction.rounds() + 1, random);
		var picked = new ArrayList<>(MonsterDraft.pickWeighted(MonsterDraft.candidates(server, faction, group, tier), EXTRA, random));
		if (picked.size() < EXTRA) {
			var rest = new ArrayList<>(MonsterDraft.candidates(server, faction, group, null));
			rest.removeAll(picked);
			picked.addAll(MonsterDraft.pickWeighted(rest, EXTRA - picked.size(), random));
		}
		List<Identifier> extra = picked.stream().map(h -> h.key().identifier()).toList();
		return new Elite(group, extra, (EXTRA - extra.size()) * 2, state.gameId(),
				state.elapsedTicks() + state.monsterRules().eliteLifetimeTicks());
	}

	/** 정예를 만든다. 진영 뽑기가 꺼진 상황이거나 대상 몹이 아니면 null. */
	public static Mob spawn(ServerLevel level, BlockPos pos, Identifier group, EntityType<?> type) {
		MinecraftServer server = level.getServer();
		if (!MonsterDraft.active(server)) {
			return null;
		}
		Entity entity = type.create(level, EntitySpawnReason.EVENT);
		if (!(entity instanceof Mob mob) || !MonsterFactionApply.eligible(mob)) {
			if (entity != null) {
				entity.discard();
			}
			return null;
		}
		mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360F, 0F);
		mob.setAttached(ELITE, compose(server, group, level.getRandom()));
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.EVENT, null);
		mob.setPersistenceRequired();
		mob.setCustomName(Component.translatable("mayhem.elite.name", type.getDescription()).withStyle(ChatFormatting.RED));
		mob.setCustomNameVisible(true);
		MonsterFactionApply.sync(mob);
		mob.setHealth(mob.getMaxHealth());
		spawning = true;
		try {
			level.addFreshEntity(mob);
		} finally {
			spawning = false;
		}
		broadcast(server, Component.translatable("mayhem.elite.spawned", type.getDescription()).withStyle(ChatFormatting.RED));
		Mayhem.LOGGER.info("Elite {} ({}) spawned at {} with {}", type.builtInRegistryHolder().key().identifier(),
				group, pos, mob.getAttached(ELITE).extra());
		return mob;
	}

	/** 정예 전용 모디파이어(체력 배율·이동 속도 상한). MonsterFactionApply.sync가 부른다. */
	static void applyStats(Mob mob, MonsterRules rules) {
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && rules.eliteHealthMultiplier() != 1F) {
			health.addOrReplacePermanentModifier(new AttributeModifier(HEALTH_MODIFIER, rules.eliteHealthMultiplier() - 1F,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		capSpeed(mob);
	}

	static void removeStats(Mob mob) {
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.removeModifier(HEALTH_MODIFIER);
		}
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SPEED_CAP);
		}
	}

	/** 증강으로 빨라져도 기본 이동 속도 × 0.9를 넘지 않는다(플레이어가 도망칠 수 있게). */
	static void capSpeed(Mob mob) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		speed.removeModifier(SPEED_CAP);
		double cap = speed.getBaseValue() * SPEED_SCALE;
		double value = speed.getValue();
		if (value > cap) {
			speed.addTransientModifier(new AttributeModifier(SPEED_CAP, cap - value, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	/** 1초마다: 지난 게임·꺼진 상황이면 제거, 수명이 다하면 사라짐, 연출·추적 거리·보스바. */
	public static void update(MinecraftServer server) {
		GameState state = GameState.get(server);
		boolean active = MonsterDraft.active(server);
		Set<UUID> alive = new HashSet<>();
		for (Mob mob : loaded(server)) {
			Elite elite = mob.getAttached(ELITE);
			if (elite.gameId() != state.gameId() || !active) {
				mob.discard();
				continue;
			}
			if (state.elapsedTicks() >= elite.expireTick()) {
				broadcast(server, Component.translatable("mayhem.elite.vanished", mob.getType().getDescription())
						.withStyle(ChatFormatting.GRAY));
				((ServerLevel) mob.level()).sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + 1, mob.getZ(),
						30, 0.4, 0.8, 0.4, 0.02);
				mob.discard();
				continue;
			}
			alive.add(mob.getUUID());
			effects(mob);
			if (mob.getTarget() != null && mob.distanceTo(mob.getTarget()) > LEASH) {
				mob.setTarget(null);
			}
			capSpeed(mob);
			updateBar(mob, elite);
		}
		for (UUID id : new ArrayList<>(BARS.keySet())) {
			if (!alive.contains(id)) {
				dropBar(id);
			}
		}
	}

	/** 로드된 정예(서버 스레드에서만). 매초 모든 엔티티를 훑지 않도록 로드·언로드 이벤트로 관리한다. */
	private static final Set<Mob> TRACKED = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	/** spawn() 안에서 새로 만든 정예는 상한 검사를 이미 거쳤다. */
	private static boolean spawning;

	/**
	 * 정예가 월드에 들어올 때: 지난 게임이거나, 언로드된 동안 수명이 지났거나(뒤늦은 공지 없이),
	 * 디스크에서 다시 불려와 동시 상한을 넘으면 조용히 지운다.
	 */
	public static void onLoad(Mob mob) {
		MinecraftServer server = mob.level().getServer();
		GameState state = GameState.get(server);
		Elite elite = mob.getAttached(ELITE);
		TRACKED.removeIf(m -> m.isRemoved() || !m.isAlive());
		if (elite.gameId() != state.gameId() || state.elapsedTicks() >= elite.expireTick()
				|| !spawning && TRACKED.size() >= state.monsterRules().eliteMax()) {
			mob.discard();
			return;
		}
		TRACKED.add(mob);
	}

	private static List<Mob> loaded(MinecraftServer server) {
		TRACKED.removeIf(m -> m.isRemoved() || !m.isAlive() || !isElite(m));
		return new ArrayList<>(TRACKED);
	}

	private static void effects(Mob mob) {
		ServerLevel level = (ServerLevel) mob.level();
		for (int y = 0; y < BEAM_HEIGHT; y += 2) {
			level.sendParticles(BEAM, true, true, mob.getX(), mob.getY() + mob.getBbHeight() + y, mob.getZ(), 1, 0.05, 0.4, 0.05, 0);
		}
		level.sendParticles(ParticleTypes.FLAME, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 6,
				mob.getBbWidth() * 0.6, mob.getBbHeight() * 0.4, mob.getBbWidth() * 0.6, 0.01);
	}

	private static void updateBar(Mob mob, Elite elite) {
		ServerBossEvent bar = BARS.computeIfAbsent(mob.getUUID(), id -> new ServerBossEvent(UUID.randomUUID(),
				barName(mob, elite), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS));
		bar.setProgress(Math.clamp(mob.getHealth() / mob.getMaxHealth(), 0F, 1F));
		for (ServerPlayer player : new ArrayList<>(bar.getPlayers())) {
			if (player.level() != mob.level() || player.distanceTo(mob) > BAR_DROP || player.isRemoved()) {
				bar.removePlayer(player);
			}
		}
		for (ServerPlayer player : ((ServerLevel) mob.level()).players()) {
			if (!player.isSpectator() && player.distanceTo(mob) <= NOTICE && !bar.getPlayers().contains(player)) {
				bar.addPlayer(player);
				player.connection.send(new ClientboundSoundPacket(ModSounds.EVENT_ELITE, SoundSource.HOSTILE,
						player.getX(), player.getEyeY(), player.getZ(), 1F, 1F, player.getRandom().nextLong()));
			}
		}
	}

	private static Component barName(Mob mob, Elite elite) {
		MutableComponent name = Component.translatable("mayhem.elite.name", mob.getType().getDescription());
		for (Identifier id : elite.extra()) {
			name.append(Component.literal(" · ")).append(MonsterDraft.augmentName(id));
		}
		if (elite.forgeExtra() > 0) {
			name.append(Component.literal(" · ")).append(Component.translatable("mayhem.monster.forge", elite.forgeExtra()));
		}
		return name;
	}

	private static void dropBar(UUID id) {
		ServerBossEvent bar = BARS.remove(id);
		if (bar != null) {
			bar.removeAllPlayers();
		}
	}

	/** 1분마다 플레이어 주변에 정예를 만들지 판정한다. */
	static void trySpawn(MinecraftServer server) {
		GameState state = GameState.get(server);
		MonsterRules rules = state.monsterRules();
		if (!MonsterDraft.active(server) || MonsterFaction.get(server).rounds() < 1) {
			return;
		}
		int count = loaded(server).size();
		RandomSource random = server.overworld().getRandom();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (count >= rules.eliteMax()) {
				return;
			}
			if (player.isSpectator() || player.isCreative()) {
				continue;
			}
			double attract = player.getAttributeValue(ModAttributes.ELITE_ATTRACT);
			if (attract <= 0 && state.elapsedTicks() < rules.eliteGraceTicks()) {
				continue;
			}
			if (random.nextDouble() >= rules.eliteChance() * (1 + attract)) {
				continue;
			}
			ServerLevel level = (ServerLevel) player.level();
			BlockPos pos = findSpot(level, player, random);
			if (pos == null) {
				continue;
			}
			List<EntityType<?>> types = monsterTypes(level, pos).stream().filter(t -> fits(level, pos, t)).toList();
			if (types.isEmpty()) {
				continue;
			}
			EntityType<?> type = types.get(random.nextInt(types.size()));
			Identifier group = MonsterGroup.groupOf(server, type).orElse(MonsterGroup.ALL);
			if (spawn(level, pos, group, type) != null) {
				count++;
			}
		}
	}

	/** 그 자리 생물군계의 몬스터 스폰 목록 중 진영 대상(보스 제외). */
	static List<EntityType<?>> monsterTypes(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getGenerator()
				.getMobsAt(level, level.structureManager(), MobCategory.MONSTER, pos).unwrap().stream()
				.<EntityType<?>>map(w -> w.value().type())
				.filter(t -> t.getCategory() == MobCategory.MONSTER && !t.builtInRegistryHolder().is(MonsterAugments.EXCLUDED))
				.distinct().toList();
	}

	/** 플레이어에게서 24~48칸, 플레이어 높이 근처(동굴 포함)의 설 자리. 없으면 지표. 월드 스폰 64칸 안 제외. */
	static BlockPos findSpot(ServerLevel level, ServerPlayer player, RandomSource random) {
		for (int attempt = 0; attempt < 10; attempt++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double distance = MIN_DISTANCE + random.nextDouble() * (MAX_DISTANCE - MIN_DISTANCE);
			int x = (int) Math.floor(player.getX() + Math.cos(angle) * distance);
			int z = (int) Math.floor(player.getZ() + Math.sin(angle) * distance);
			BlockPos column = new BlockPos(x, player.getBlockY(), z);
			if (!level.isLoaded(column)) {
				continue;
			}
			if (level.dimension() == Level.OVERWORLD
					&& level.getRespawnData().pos().distSqr(column) < SPAWN_PROTECT * SPAWN_PROTECT) {
				continue;
			}
			BlockPos found = standable(level, x, z, player.getBlockY() + 8, player.getBlockY() - 16);
			if (found == null) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				found = standable(level, x, z, top, top - 1);
			}
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** 몸 크기만큼 비어 있고, 햇빛에 타는 몹이면 낮에 하늘이 보이는 자리가 아니다. */
	public static boolean fits(ServerLevel level, BlockPos pos, EntityType<?> type) {
		if (!level.noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) {
			return false;
		}
		return !(type.builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.BURN_IN_DAYLIGHT)
				&& level.isBrightOutside() && level.canSeeSky(pos));
	}

	private static BlockPos standable(ServerLevel level, int x, int z, int fromY, int toY) {
		for (int y = fromY; y >= toY; y--) {
			BlockPos pos = new BlockPos(x, y, z);
			if (level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
					&& level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
					&& level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
					&& level.getFluidState(pos).isEmpty()) {
				return pos;
			}
		}
		return null;
	}

	/** 처치: 플레이어 기여가 있으면 아직 획득하지 않은 추가 증강을 봉인하고 처치자에게 보상. 봉인한 id를 돌려준다. */
	public static List<Identifier> onDeath(Mob mob, DamageSource source) {
		dropBar(mob.getUUID());
		MinecraftServer server = mob.level().getServer();
		Elite elite = mob.getAttached(ELITE);
		GameState state = GameState.get(server);
		if (elite == null || elite.gameId() != state.gameId()) {
			return List.of();
		}
		ServerPlayer killer = com.mayhem.pet.TamerBonus.creditedPlayer(server, source.getEntity());
		if (killer == null && mob.getLastHurtByPlayer() instanceof ServerPlayer last) {
			killer = last;
		}
		if (killer == null) {
			return List.of();
		}
		MonsterFaction faction = MonsterFaction.get(server);
		List<Identifier> sealed = new ArrayList<>();
		for (Identifier id : elite.extra()) {
			if (!faction.owns(elite.group(), id) && !faction.sealed(elite.group()).contains(id)) {
				faction.seal(elite.group(), id);
				sealed.add(id);
			}
		}
		com.mayhem.augment.ModAdvancements.award(killer, com.mayhem.augment.ModAdvancements.ELITE_HUNTER);
		AugmentService.grantTokens(killer, 1);
		// 사냥꾼 4단계(야생): 정예 조각 × (1 + 값)
		AugmentService.addFragments(killer, (int) Math.round(state.monsterRules().eliteFragments()
				* (1 + com.mayhem.augment.ModAttributes.value(killer, com.mayhem.augment.ModAttributes.ELITE_FRAGMENT))));
		if (sealed.isEmpty()) {
			broadcast(server, Component.translatable("mayhem.elite.killed", killer.getDisplayName(),
					mob.getType().getDescription()).withStyle(ChatFormatting.GOLD));
		} else {
			MutableComponent names = Component.empty();
			for (int i = 0; i < sealed.size(); i++) {
				if (i > 0) {
					names.append(Component.literal(", "));
				}
				names.append(MonsterDraft.augmentName(sealed.get(i)));
			}
			broadcast(server, Component.translatable("mayhem.elite.sealed", killer.getDisplayName(),
					MonsterDraft.groupName(elite.group()), names).withStyle(ChatFormatting.GOLD));
		}
		Mayhem.LOGGER.info("{} killed elite of {}; sealed {}", killer.getPlainTextName(), elite.group(), sealed);
		return sealed;
	}

	private static void broadcast(MinecraftServer server, Component message) {
		server.getPlayerList().broadcastSystemMessage(message, false);
	}

}
