package com.mayhem.shop;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

/**
 * 데이터팩으로 정의되는 상점 품목. 경로: data/&lt;ns&gt;/mayhem/shop/&lt;id&gt;.json
 * 이름은 번역 키 shop.&lt;ns&gt;.&lt;path&gt;. 가격 단위는 증강 조각.
 *
 * @param sort 목록 정렬(작을수록 위, 같으면 id 순)
 * @param requires 선택: 이 속성이 0보다 큰 플레이어에게만 보이고 살 수 있다(예: 상인 4단계 mayhem:merchant_special)
 */
public record ShopEntry(int cost, Reward reward, int sort, Optional<Sell> sell, Optional<Identifier> requires, int priceStep,
		int limit) {
	public static final Codec<ShopEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 100_000).fieldOf("cost").forGetter(ShopEntry::cost),
			Reward.CODEC.fieldOf("reward").forGetter(ShopEntry::reward),
			Codec.INT.optionalFieldOf("sort", 0).forGetter(ShopEntry::sort),
			Sell.CODEC.optionalFieldOf("sell").forGetter(ShopEntry::sell),
			Identifier.CODEC.optionalFieldOf("requires").forGetter(ShopEntry::requires),
			// 살 때마다 이번 게임의 이 플레이어 가격이 이만큼 오른다(2026-12-13, 증강 선택권 +2)
			Codec.intRange(0, 10_000).optionalFieldOf("price_step", 0).forGetter(ShopEntry::priceStep),
			// 게임당 이 플레이어가 살 수 있는 수(0 = 제한 없음). 다 사면 목록에서 빠진다.
			Codec.intRange(0, 10_000).optionalFieldOf("limit", 0).forGetter(ShopEntry::limit)
	).apply(instance, ShopEntry::new));

	/**
	 * 판매 품목: 인벤토리에서 item(또는 등급 potion_grade 이상인 물약) count개를 내고 reward를 받는다(cost는 쓰지 않음).
	 * requires 속성이 0보다 큰 플레이어에게만 보이고 팔 수 있다.
	 *
	 * @param potionGrade 0이면 item으로 판정, 1 = 효과 있는 물약, 2 = 강화·연장 물약(alchemy/Alchemy.grade)
	 */
	public record Sell(Optional<Identifier> item, int potionGrade, int count, Identifier requires) {
		public static final Codec<Sell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Identifier.CODEC.optionalFieldOf("item").forGetter(Sell::item),
				Codec.intRange(0, 2).optionalFieldOf("potion_grade", 0).forGetter(Sell::potionGrade),
				Codec.intRange(1, 10_000).fieldOf("count").forGetter(Sell::count),
				Identifier.CODEC.fieldOf("requires").forGetter(Sell::requires)
		).apply(instance, Sell::new));
	}

	/**
	 * 구매 보상. 새 종류는 Type에 추가하고 ShopService.give·describe를 함께 고친다.
	 *
	 * @param amount 선택권 수 / 경험치 / 아이템 개수
	 * @param item   type이 item일 때 아이템 id
	 */
	public record Reward(Type type, int amount, Optional<Identifier> item) {
		public static final Codec<Reward> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Type.CODEC.fieldOf("type").forGetter(Reward::type),
				Codec.intRange(1, 10_000).optionalFieldOf("amount", 1).forGetter(Reward::amount),
				Identifier.CODEC.optionalFieldOf("item").forGetter(Reward::item)
		).apply(instance, Reward::new));
	}

	public enum Type implements StringRepresentable {
		/** 증강 선택권 */
		TOKEN,
		/** 증강 경험치(레벨업 시 선택권) */
		XP,
		/** 리롤권 */
		REROLL,
		/** 바닐라 아이템 */
		ITEM,
		/** 증강 조각(판매 품목 보상) */
		FRAGMENT,
		/** 묘지(이번 게임에 제시됐지만 고르지 않은 증강) 중 하나를 골라 얻기: Graveyard.grant */
		GRAVEYARD;

		public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}
}
