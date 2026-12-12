package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 지점 지정 스킬 조준 중 좌클릭(시전 확정). 서버가 조준 상태·쿨다운을 다시 검사한다. */
public record SkillAimConfirmPayload() implements CustomPacketPayload {
	public static final SkillAimConfirmPayload INSTANCE = new SkillAimConfirmPayload();
	public static final Type<SkillAimConfirmPayload> TYPE = new Type<>(Mayhem.id("skill_aim_confirm"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkillAimConfirmPayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}