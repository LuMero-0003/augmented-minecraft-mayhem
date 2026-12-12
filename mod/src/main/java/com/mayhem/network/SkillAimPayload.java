package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C: 지점 지정 스킬(눈보라 등) 조준 시작/종료(skill/Targeting). 조준 중이면 클라이언트가 시선 지점에 반경 radius 원을 그리고,
 * 좌클릭하면 {@link SkillAimConfirmPayload}를 보낸다. 지점은 서버가 확정 시점의 시선으로 다시 계산한다.
 */
public record SkillAimPayload(boolean active, float radius, float range, int ticks) implements CustomPacketPayload {
	public static final Type<SkillAimPayload> TYPE = new Type<>(Mayhem.id("skill_aim"));
	public static final SkillAimPayload STOP = new SkillAimPayload(false, 0, 0, 0);

	public static final StreamCodec<RegistryFriendlyByteBuf, SkillAimPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, SkillAimPayload::active,
			ByteBufCodecs.FLOAT, SkillAimPayload::radius,
			ByteBufCodecs.FLOAT, SkillAimPayload::range,
			ByteBufCodecs.VAR_INT, SkillAimPayload::ticks,
			SkillAimPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}