package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GamePhase;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 이 플레이어가 보는 클리어 목표와 진행도(협동이면 공동, 개인전이면 본인). 설명은 서버가 만든다. */
public record ClearProgressPayload(GamePhase phase, ClearSettings.Mode mode, List<Entry> entries, List<String> winners)
		implements CustomPacketPayload {
	public static final Type<ClearProgressPayload> TYPE = new Type<>(Mayhem.id("clear_progress"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ClearProgressPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> GamePhase.values()[i], GamePhase::ordinal), ClearProgressPayload::phase,
			ByteBufCodecs.VAR_INT.map(i -> ClearSettings.Mode.values()[i], ClearSettings.Mode::ordinal),
			ClearProgressPayload::mode,
			Entry.CODEC.apply(ByteBufCodecs.collection(ArrayList::new, 16)), ClearProgressPayload::entries,
			ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.collection(ArrayList::new, 256)),
			ClearProgressPayload::winners,
			ClearProgressPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public record Entry(Component label, int progress, int goal) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, Entry::label,
				ByteBufCodecs.VAR_INT, Entry::progress,
				ByteBufCodecs.VAR_INT, Entry::goal,
				Entry::new);
	}
}
