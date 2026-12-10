package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;

/** 서버가 플레이어에게 제시한 증강 후보. 3장 모두 같은 등급이다. */
public record AugmentOffer(AugmentTier tier, List<Slot> slots) {
	public static final Codec<AugmentOffer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			AugmentTier.CODEC.fieldOf("tier").forGetter(AugmentOffer::tier),
			Slot.CODEC.listOf().fieldOf("slots").forGetter(AugmentOffer::slots)
	).apply(instance, AugmentOffer::new));

	public AugmentOffer {
		slots = List.copyOf(slots);
	}

	public boolean contains(Identifier augment) {
		return slots.stream().anyMatch(slot -> slot.augment().equals(augment));
	}

	public AugmentOffer withSlot(int index, Slot slot) {
		List<Slot> copy = new ArrayList<>(slots);
		copy.set(index, slot);
		return new AugmentOffer(tier, copy);
	}

	/** 후보 1칸. rerolled가 true면 이 칸은 더 이상 리롤할 수 없다. */
	public record Slot(Identifier augment, boolean rerolled) {
		public static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Identifier.CODEC.fieldOf("augment").forGetter(Slot::augment),
				Codec.BOOL.optionalFieldOf("rerolled", false).forGetter(Slot::rerolled)
		).apply(instance, Slot::new));
	}
}
