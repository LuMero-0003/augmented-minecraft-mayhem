package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentTier;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C: 몬스터 진영 그룹 하나의 뽑기 결과(연출용, 전원에게). cards·tiers는 제시된 카드(단련이면 비움),
 * chosen = 확정 카드 칸, forge면 단련 forgeLevel 중첩이 됐다.
 */
public record MonsterDraftPayload(Identifier group, List<Identifier> cards, List<AugmentTier> tiers, int chosen,
		boolean forge, int forgeLevel) implements CustomPacketPayload {
	public static final Type<MonsterDraftPayload> TYPE = new Type<>(Mayhem.id("monster_draft"));

	private static final StreamCodec<ByteBuf, AugmentTier> TIER = ByteBufCodecs.idMapper(i -> AugmentTier.values()[i],
			AugmentTier::ordinal);

	public static final StreamCodec<ByteBuf, MonsterDraftPayload> CODEC = StreamCodec.composite(
			Identifier.STREAM_CODEC, MonsterDraftPayload::group,
			Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(8)), MonsterDraftPayload::cards,
			TIER.apply(ByteBufCodecs.list(8)), MonsterDraftPayload::tiers,
			ByteBufCodecs.VAR_INT, MonsterDraftPayload::chosen,
			ByteBufCodecs.BOOL, MonsterDraftPayload::forge,
			ByteBufCodecs.VAR_INT, MonsterDraftPayload::forgeLevel,
			MonsterDraftPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
