package com.mayhem.game;

import com.mojang.serialization.Codec;
import java.util.Locale;

/** 게임 진행 단계. 설정 변경은 LOBBY에서만 허용된다. */
public enum GamePhase {
	LOBBY,
	RUNNING,
	ENDED;

	public static final Codec<GamePhase> CODEC = Codec.STRING.xmap(
			name -> GamePhase.valueOf(name.toUpperCase(Locale.ROOT)),
			phase -> phase.name().toLowerCase(Locale.ROOT));

	public String translationKey() {
		return "mayhem.phase." + name().toLowerCase(Locale.ROOT);
	}
}
