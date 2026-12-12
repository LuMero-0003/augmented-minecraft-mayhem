package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 에메랄드(히든) 증강의 획득 조건 1개. 증강 JSON {@code "unlock": {"type", "target", "count"}}.
 * 처치·제작·통계는 이번 게임에서 늘어난 양(바닐라 통계 - 게임 중 처음 확인한 값), 보유는 지금 인벤토리,
 * 발전과제는 달성 여부(이전 게임에서 달성했어도 인정)로 판정한다. 새 종류는 Type·{@link #value}·{@link #isValid}·{@link #describe}에 추가.
 *
 * @param target 엔티티·아이템·발전과제·바닐라 사용자 통계(minecraft:custom, 예: minecraft:walk_one_cm) id
 */
public record UnlockCondition(Type type, Identifier target, int count, java.util.List<Identifier> also) {
	public static final int MAX_COUNT = 10_000_000;

	public static final Codec<UnlockCondition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Type.CODEC.fieldOf("type").forGetter(UnlockCondition::type),
			Identifier.CODEC.fieldOf("target").forGetter(UnlockCondition::target),
			Codec.intRange(1, MAX_COUNT).optionalFieldOf("count", 1).forGetter(UnlockCondition::count),
			// synergy: target과 함께 켜져 있어야 하는 다른 시너지들
			Identifier.CODEC.listOf().optionalFieldOf("also", java.util.List.of()).forGetter(UnlockCondition::also)
	).apply(instance, UnlockCondition::new));

	public enum Type implements StringRepresentable {
		/** 대상 엔티티를 이번 게임에 count번 처치 */
		KILL_ENTITY,
		/** 대상 아이템을 이번 게임에 count개 제작 */
		CRAFT_ITEM,
		/** 대상 아이템을 count개 이상 동시에 보유 */
		COLLECT_ITEM,
		/** 대상 발전과제 달성 */
		ADVANCEMENT,
		/** 바닐라 사용자 통계(minecraft:custom)가 이번 게임에 count만큼 증가 */
		STAT,
		/** 시너지 target(과 also의 시너지들)의 첫 단계가 모두 켜짐(2026-12-13, 얼음과 불의 춤) */
		SYNERGY;

		public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** 게임 시작 이후 증가량으로 판정하는 종류(기준값 필요). */
		public boolean counted() {
			return this == KILL_ENTITY || this == CRAFT_ITEM || this == STAT;
		}
	}

	/** 게임별 기준값을 저장할 키. */
	public String statKey() {
		return type.getSerializedName() + ":" + target;
	}

	/** 현재 값(누적 통계, 보유 수, 발전과제 0/1). 대상이 없으면 0. */
	public int value(ServerPlayer player) {
		return switch (type) {
			case KILL_ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(target)
					.map(t -> player.getStats().getValue(Stats.ENTITY_KILLED, t)).orElse(0);
			case CRAFT_ITEM -> item().map(i -> player.getStats().getValue(Stats.ITEM_CRAFTED, i)).orElse(0);
			case STAT -> BuiltInRegistries.CUSTOM_STAT.getOptional(target)
					.map(id -> player.getStats().getValue(Stats.CUSTOM, id)).orElse(0);
			case COLLECT_ITEM -> item().map(i -> {
				int total = 0;
				for (ItemStack stack : player.getInventory()) {
					if (stack.is(i)) {
						total += stack.getCount();
					}
				}
				return total;
			}).orElse(0);
			case ADVANCEMENT -> {
				AdvancementHolder holder = player.level().getServer().getAdvancements().get(target);
				yield holder != null && player.getAdvancements().getOrStartProgress(holder).isDone() ? 1 : 0;
			}
			case SYNERGY -> synergiesActive(player) ? 1 : 0;
		};
	}

	private java.util.List<Identifier> synergies() {
		java.util.List<Identifier> all = new java.util.ArrayList<>();
		all.add(target);
		all.addAll(also);
		return all;
	}

	private boolean synergiesActive(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		java.util.Map<String, Integer> counts = AugmentService.tagCounts(server, AugmentService.data(player));
		boolean battleRoyale = com.mayhem.game.GameState.get(server).battleRoyale();
		var registry = AugmentRegistry.synergies(server);
		for (Identifier id : synergies()) {
			var synergy = registry.get(net.minecraft.resources.ResourceKey.create(registry.key(), id));
			if (synergy.isEmpty() || synergy.get().value().levels().isEmpty()
					|| !synergy.get().value().isActive(0, counts.getOrDefault(id.getPath(), 0), battleRoyale)) {
				return false;
			}
		}
		return true;
	}

	public int goal() {
		return type == Type.ADVANCEMENT || type == Type.SYNERGY ? 1 : count;
	}

	private Optional<Item> item() {
		return BuiltInRegistries.ITEM.getOptional(target).filter(i -> i != Items.AIR);
	}

	public boolean isValid(MinecraftServer server) {
		return switch (type) {
			case KILL_ENTITY -> BuiltInRegistries.ENTITY_TYPE.containsKey(target);
			case CRAFT_ITEM, COLLECT_ITEM -> item().isPresent();
			case STAT -> BuiltInRegistries.CUSTOM_STAT.containsKey(target);
			case ADVANCEMENT -> server.getAdvancements().get(target) != null;
			case SYNERGY -> true;
		};
	}

	/** 공지용 설명(서버에서 만든다). */
	public Component describe(MinecraftServer server) {
		String key = "mayhem.unlock." + type.getSerializedName();
		return switch (type) {
			case KILL_ENTITY -> Component.translatable(key, BuiltInRegistries.ENTITY_TYPE.getOptional(target)
					.map(t -> t.getDescription()).orElse(Component.literal(target.toString())), count);
			case CRAFT_ITEM, COLLECT_ITEM -> Component.translatable(key, item()
					.map(i -> (Component) Component.translatable(i.getDescriptionId()))
					.orElse(Component.literal(target.toString())), count);
			case STAT -> Component.translatable(key, Component.translatable(
					"stat." + target.toString().replace(':', '.')), count);
			case ADVANCEMENT -> Component.translatable(key, Optional.ofNullable(server.getAdvancements().get(target))
					.map(AdvancementHolder::value).flatMap(adv -> adv.name())
					.orElse(Component.literal(target.toString())));
			case SYNERGY -> {
				net.minecraft.network.chat.MutableComponent names = Component.empty();
				java.util.List<Identifier> list = synergies();
				for (int i = 0; i < list.size(); i++) {
					if (i > 0) {
						names.append(", ");
					}
					names.append(Component.translatable("synergy." + list.get(i).getNamespace() + "." + list.get(i).getPath()));
				}
				yield Component.translatable(key, names);
			}
		};
	}
}
