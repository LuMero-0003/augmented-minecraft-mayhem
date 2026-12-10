package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;

/**
 * 서버가 플레이어에게 제시한 증강 후보. 모두 같은 등급이다.
 * bonusRerolls: 카드별 무료 리롤과 별개로 이 후보에서 어느 카드에나 쓸 수 있는 남은 무료 리롤(도박꾼 등).
 */
public record AugmentOffer(AugmentTier tier, List<Slot> slots, int bonusRerolls) {
	public static final Codec<AugmentOffer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			AugmentTier.CODEC.fieldOf("tier").forGetter(AugmentOffer::tier),
			Slot.CODEC.listOf().fieldOf("slots").forGetter(AugmentOffer::slots),
			Codec.intRange(0, 100).optionalFieldOf("bonus_rerolls", 0).forGetter(AugmentOffer::bonusRerolls)
	).apply(instance, AugmentOffer::new));

	public AugmentOffer {
		slots = List.copyOf(slots);
	}

	public AugmentOffer(AugmentTier tier, List<Slot> slots) {
		this(tier, slots, 0);
	}

	public AugmentOffer withBonusRerolls(int bonusRerolls) {
		return new AugmentOffer(tier, slots, bonusRerolls);
	}

	public boolean contains(Identifier augment) {
		return slots.stream().anyMatch(slot -> slot.augment().equals(augment));
	}

	public AugmentOffer withSlot(int index, Slot slot) {
		List<Slot> copy = new ArrayList<>(slots);
		copy.set(index, slot);
		return new AugmentOffer(tier, copy, bonusRerolls);
	}

	/** 후보 1칸. rerolled가 true면 이 칸은 더 이상 리롤할 수 없다. */
	/** @param hidden 치트 시너지 2단계: 클라이언트에는 내용을 보내지 않는 카드(리롤해도 가려진 채로 남는다) */
	public record Slot(Identifier augment, boolean rerolled, boolean hidden) {
		public static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Identifier.CODEC.fieldOf("augment").forGetter(Slot::augment),
				Codec.BOOL.optionalFieldOf("rerolled", false).forGetter(Slot::rerolled),
				Codec.BOOL.optionalFieldOf("hidden", false).forGetter(Slot::hidden)
		).apply(instance, Slot::new));

		public Slot(Identifier augment, boolean rerolled) {
			this(augment, rerolled, false);
		}
	}
}
