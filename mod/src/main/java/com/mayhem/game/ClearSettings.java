package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;

/**
 * 야생 클리어형 규칙(대기실에서만 변경). 조건이 비어 있으면 "클리어 없음(무한 야생)".
 *
 * @param mode             협동(서버 공동 진행도) / 개인전(플레이어별 진행도, 먼저 모두 달성한 사람이 승자)
 * @param endOnFirstWinner 개인전에서 1등이 나오면 게임 종료(기본 true)
 * @param pvp              야생 모드 PVP 허용(기본 false). 배틀로얄에는 적용하지 않는다.
 */
public record ClearSettings(Mode mode, boolean endOnFirstWinner, boolean pvp, List<ClearCondition> conditions) {
	public static final int MAX_CONDITIONS = 16;
	public static final ClearSettings DEFAULT = new ClearSettings(Mode.COOP, true, false, List.of());

	public static final Codec<ClearSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Mode.CODEC.optionalFieldOf("mode", Mode.COOP).forGetter(ClearSettings::mode),
			Codec.BOOL.optionalFieldOf("end_on_first_winner", true).forGetter(ClearSettings::endOnFirstWinner),
			Codec.BOOL.optionalFieldOf("pvp", false).forGetter(ClearSettings::pvp),
			ClearCondition.CODEC.listOf(0, MAX_CONDITIONS).optionalFieldOf("conditions", List.of())
					.forGetter(ClearSettings::conditions)
	).apply(instance, ClearSettings::new));

	public ClearSettings {
		conditions = List.copyOf(conditions);
	}

	public enum Mode implements StringRepresentable {
		COOP,
		SOLO;

		public static final Codec<Mode> CODEC = StringRepresentable.fromEnum(Mode::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public String translationKey() {
			return "mayhem.clear.mode." + getSerializedName();
		}
	}

	public boolean isValid(MinecraftServer server) {
		return conditions.size() <= MAX_CONDITIONS && conditions.stream().allMatch(c -> c.isValid(server));
	}
}
