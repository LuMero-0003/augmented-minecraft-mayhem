package com.mayhem.augment;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 증강 등급. NETHERITE·EMERALD는 특수 등급으로 일반 추첨에 포함되지 않는다(EMERALD = 히든 증강, 조건 달성 시 제시). */
public enum AugmentTier implements StringRepresentable {
	IRON(true),
	GOLD(true),
	DIAMOND(true),
	NETHERITE(false),
	EMERALD(false);

	public static final Codec<AugmentTier> CODEC = StringRepresentable.fromEnum(AugmentTier::values);

	private final boolean rollable;

	AugmentTier(boolean rollable) {
		this.rollable = rollable;
	}

	/** 일반 추첨(등급 확률표)에 포함되는지 여부. */
	public boolean rollable() {
		return rollable;
	}

	@Override
	public String getSerializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String translationKey() {
		return "mayhem.tier." + getSerializedName();
	}
}
