package com.mayhem.game;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * A12: 배틀로얄 진행 중 다른 플레이어 증강 현황 공개 범위(관리자 설정). 야생은 항상 전체 공개, 자기 자신은 항상 전부 보인다.
 * FULL 전체 / NAMES 보유 증강 이름·등급만(중첩·레벨·경험치·시너지 숨김) / HIDDEN 비공개.
 */
public enum RosterVisibility implements StringRepresentable {
	FULL, NAMES, HIDDEN;

	public static final Codec<RosterVisibility> CODEC = StringRepresentable.fromEnum(RosterVisibility::values);
	public static final StreamCodec<ByteBuf, RosterVisibility> STREAM_CODEC =
			ByteBufCodecs.idMapper(i -> values()[i], RosterVisibility::ordinal);

	@Override
	public String getSerializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public RosterVisibility next() {
		return values()[(ordinal() + 1) % values().length];
	}
}
