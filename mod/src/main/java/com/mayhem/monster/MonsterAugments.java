package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.AttributeEffect;
import com.mayhem.augment.effect.AugmentEffect;
import com.mayhem.game.GameState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 몬스터 강화: 진행 시간에 따른 위협도로 스폰 시점에 강화를 굴려 붙인다(서버 전용).
 * 이미 스폰된 몹은 바뀌지 않으며, 청크 재로딩 때는 다시 굴리지 않는다(Mob.finalizeSpawn 시점에만).
 */
public final class MonsterAugments {
	public static final ResourceKey<Registry<MonsterAugmentDefinition>> KEY =
			ResourceKey.createRegistryKey(Mayhem.id("monster_augment"));
	/** 보스 등 강화 제외 대상. */
	public static final TagKey<EntityType<?>> EXCLUDED =
			TagKey.create(Registries.ENTITY_TYPE, Mayhem.id("monster_augment_excluded"));

	/** 몹에 붙은 강화 id 목록(영구 저장). 처치 보상·표시에 쓴다. */
	public static final AttachmentType<List<Identifier>> APPLIED = AttachmentRegistry.<List<Identifier>>builder()
			.persistent(Identifier.CODEC.listOf())
			.buildAndRegister(Mayhem.id("monster_augments"));

	private MonsterAugments() {
	}

	public static void register() {
		DynamicRegistries.registerReloadable(KEY, MonsterAugmentDefinition.CODEC);
		DynamicRegistries.registerReloadable(MonsterGroup.KEY, MonsterGroup.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> GameState.get(server).tickRunning());
	}

	public static HolderLookup.RegistryLookup<MonsterAugmentDefinition> lookup(MinecraftServer server) {
		return server.reloadableRegistries().lookup().lookupOrThrow(KEY);
	}

	/** 위협도 = 시간 위협도 + 증강 보정(M1). */
	public static int threat(MinecraftServer server) {
		return timeThreat(server) + augmentThreat(server);
	}

	/** 진행 시간만으로 정한 위협도(관리자 메뉴·명령어로 직접 지정하는 값). */
	public static int timeThreat(MinecraftServer server) {
		GameState state = GameState.get(server);
		return (int) (state.elapsedTicks() / state.monsterRules().ticksPerThreat());
	}

	/** 이번 게임 접속자(관전 제외)의 평균 보유 증강 수(중첩 포함) × threat_per_augment, 내림. */
	public static int augmentThreat(MinecraftServer server) {
		GameState state = GameState.get(server);
		return augmentThreat(server.getPlayerList().getPlayers().stream().filter(p -> !p.isSpectator())
				.map(com.mayhem.augment.AugmentService::data).toList(), state.gameId(), state.monsterRules().threatPerAugment());
	}

	/** 다른 게임 데이터(game_id 불일치)는 빼고 평균을 낸다. */
	public static int augmentThreat(List<com.mayhem.augment.PlayerAugmentData> players, int gameId, float threatPerAugment) {
		double average = players.stream().filter(data -> data.gameId() == gameId)
				.mapToInt(data -> data.owned().values().stream().mapToInt(Integer::intValue).sum())
				.average().orElse(0);
		return (int) Math.floor(average * threatPerAugment);
	}

	public static List<Identifier> applied(Mob mob) {
		return mob.getAttachedOrElse(APPLIED, List.of());
	}

	/** 치트 3단계 등: 이 반경 안 플레이어의 mayhem:threat_bonus 중 가장 큰 값을 그 자리에서 생성되는 몹의 위협도에 더한다. */
	public static final double THREAT_BONUS_RADIUS = 48;
	public static final Holder<net.minecraft.world.entity.ai.attributes.Attribute> THREAT_BONUS =
			net.minecraft.core.Registry.registerForHolder(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE,
					Mayhem.id("threat_bonus"), new net.minecraft.world.entity.ai.attributes.RangedAttribute(
							"attribute.name.mayhem.threat_bonus", 0.0, 0.0, 10.0));

	public static int nearbyThreatBonus(Mob mob) {
		double best = 0;
		for (var player : mob.level().players()) {
			if (!player.isSpectator() && player.distanceToSqr(mob) <= THREAT_BONUS_RADIUS * THREAT_BONUS_RADIUS) {
				var attr = player.getAttribute(THREAT_BONUS);
				best = Math.max(best, attr == null ? 0 : attr.getValue());
			}
		}
		return (int) Math.floor(best);
	}

	/** Mob.finalizeSpawn 직후 호출(믹스인). 조건이 맞으면 강화를 굴려 적용한다. */
	public static void onSpawn(Mob mob) {
		MinecraftServer server = mob.level().getServer();
		if (server == null || !(mob instanceof Enemy) || mob.hasAttached(APPLIED)
				|| mob.getType().builtInRegistryHolder().is(EXCLUDED)) {
			return;
		}
		GameState state = GameState.get(server);
		MonsterRules rules = state.monsterRules();
		// M7: 평화로움에서는 강화하지 않는다(다른 난이도는 같은 규칙, 수치는 관리자 메뉴로 조정)
		if (!state.isPlaying() || state.battleRoyale() || !rules.enabled()
				|| mob.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
			return;
		}
		List<Identifier> rolled = roll(server, mob.getType(), threat(server) + nearbyThreatBonus(mob), rules, mob.getRandom());
		if (!rolled.isEmpty()) {
			apply(mob, rolled);
		}
	}

	/** 서로 다른 강화를 가중치 추첨으로 최대 min(위협도, 상한)개 고른다. */
	public static List<Identifier> roll(MinecraftServer server, EntityType<?> type, int threat, MonsterRules rules,
			RandomSource random) {
		List<Holder.Reference<MonsterAugmentDefinition>> pool = new ArrayList<>(lookup(server).listElements()
				.filter(h -> h.value().group().equals(MonsterGroup.ALL)
						|| MonsterGroup.groupOf(server, type).filter(h.value().group()::equals).isPresent()).toList());
		List<Identifier> picked = new ArrayList<>();
		int rolls = Math.min(threat, rules.maxAugments());
		for (int i = 0; i < rolls && !pool.isEmpty(); i++) {
			if (random.nextFloat() >= rules.chancePerRoll()) {
				continue;
			}
			int total = pool.stream().mapToInt(h -> h.value().weight()).sum();
			int r = random.nextInt(total);
			for (int j = 0; j < pool.size(); j++) {
				r -= pool.get(j).value().weight();
				if (r < 0) {
					picked.add(pool.remove(j).key().identifier());
					break;
				}
			}
		}
		return picked;
	}

	/** 강화 효과를 영구 모디파이어로 붙이고 표시 이름을 단다. */
	public static void apply(Mob mob, List<Identifier> augments) {
		MinecraftServer server = mob.level().getServer();
		for (Identifier id : augments) {
			Optional<MonsterAugmentDefinition> def = lookup(server).get(ResourceKey.create(KEY, id)).map(Holder::value);
			if (def.isEmpty()) {
				continue;
			}
			List<AugmentEffect> effects = def.get().effects();
			for (int i = 0; i < effects.size(); i++) {
				if (effects.get(i) instanceof AttributeEffect attribute) {
					AttributeInstance instance = mob.getAttribute(attribute.attribute());
					Identifier modifierId = Mayhem.id("monster/" + id.getNamespace() + "/" + id.getPath() + "/" + i);
					if (instance != null && !instance.hasModifier(modifierId)) {
						instance.addPermanentModifier(
								new AttributeModifier(modifierId, attribute.amount(), attribute.operation()));
					}
				}
			}
		}
		mob.setAttached(APPLIED, List.copyOf(augments));
		mob.setHealth(mob.getMaxHealth());
		if (!mob.hasCustomName()) {
			mob.setCustomName(eliteName(mob.getType(), augments.size()));
		}
	}

	/** 임시 표시: 강화 수만큼 ★ + 몹 이름, 강화 수에 따라 색. */
	public static Component eliteName(EntityType<?> type, int count) {
		ChatFormatting color = count >= 3 ? ChatFormatting.RED : count == 2 ? ChatFormatting.GOLD : ChatFormatting.YELLOW;
		return Component.literal("★".repeat(count) + " ").append(type.getDescription()).withStyle(color);
	}
}
