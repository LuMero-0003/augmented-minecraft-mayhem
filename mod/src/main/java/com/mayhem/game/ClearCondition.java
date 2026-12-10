package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Items;

/**
 * 클리어 조건 1개(관리자가 대기실에서 설정). 여러 개를 넣으면 모두 달성해야 클리어.
 * 새 종류는 Type에 값을 추가하고 ClearService의 판정·validate·describe를 함께 고친다.
 *
 * @param target 종류별 대상 id(엔티티·아이템·발전과제). augment_level은 쓰지 않는다.
 * @param count  목표 수량(처치 수, 보유 개수, 증강 레벨). advancement는 항상 1.
 */
public record ClearCondition(Type type, Identifier target, int count) {
	public static final int MAX_COUNT = 10_000;

	public static final Codec<ClearCondition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Type.CODEC.fieldOf("type").forGetter(ClearCondition::type),
			Identifier.CODEC.optionalFieldOf("target", Identifier.withDefaultNamespace("air")).forGetter(ClearCondition::target),
			Codec.intRange(1, MAX_COUNT).optionalFieldOf("count", 1).forGetter(ClearCondition::count)
	).apply(instance, ClearCondition::new));

	public enum Type implements StringRepresentable {
		/** 대상 엔티티를 count번 처치(협동이면 누구든, 개인전이면 본인). */
		KILL_ENTITY,
		/** 대상 아이템을 count개 보유한 적이 있음(협동이면 접속자 합계). 한 번 달성하면 유지. */
		COLLECT_ITEM,
		/** 대상 발전과제 달성(협동이면 누구든). */
		ADVANCEMENT,
		/** 증강 레벨 count 도달(협동이면 가장 높은 플레이어 기준). */
		AUGMENT_LEVEL;

		public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public boolean usesTarget() {
			return this != AUGMENT_LEVEL;
		}
	}

	public int goal() {
		return type == Type.ADVANCEMENT ? 1 : count;
	}

	/** 대상이 실제로 존재하고 수량이 범위 안인지. */
	public boolean isValid(MinecraftServer server) {
		if (count < 1 || count > MAX_COUNT) {
			return false;
		}
		return switch (type) {
			case KILL_ENTITY -> BuiltInRegistries.ENTITY_TYPE.containsKey(target);
			case COLLECT_ITEM -> BuiltInRegistries.ITEM.getOptional(target).filter(item -> item != Items.AIR).isPresent();
			case ADVANCEMENT -> server.getAdvancements().get(target) != null;
			case AUGMENT_LEVEL -> true;
		};
	}

	/** HUD·메뉴 표시용 설명(서버에서 만들어 보낸다). */
	public Component describe(MinecraftServer server) {
		String key = "mayhem.clear.condition." + type.getSerializedName();
		return switch (type) {
			case KILL_ENTITY -> Component.translatable(key, BuiltInRegistries.ENTITY_TYPE.getOptional(target)
					.map(t -> t.getDescription()).orElse(Component.literal(target.toString())));
			case COLLECT_ITEM -> Component.translatable(key, BuiltInRegistries.ITEM.getOptional(target)
					.map(item -> (Component) Component.translatable(item.getDescriptionId()))
					.orElse(Component.literal(target.toString())));
			case ADVANCEMENT -> Component.translatable(key, java.util.Optional.ofNullable(server.getAdvancements().get(target))
					.map(AdvancementHolder::value).flatMap(adv -> adv.name())
					.orElse(Component.literal(target.toString())));
			case AUGMENT_LEVEL -> Component.translatable(key);
		};
	}
}
