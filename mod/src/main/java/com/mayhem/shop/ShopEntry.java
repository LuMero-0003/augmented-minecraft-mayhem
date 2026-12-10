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
 */
public record ShopEntry(int cost, Reward reward, int sort) {
	public static final Codec<ShopEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 100_000).fieldOf("cost").forGetter(ShopEntry::cost),
			Reward.CODEC.fieldOf("reward").forGetter(ShopEntry::reward),
			Codec.INT.optionalFieldOf("sort", 0).forGetter(ShopEntry::sort)
	).apply(instance, ShopEntry::new));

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
		ITEM;

		public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}
}
