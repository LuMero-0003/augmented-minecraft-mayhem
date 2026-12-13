package com.mayhem.client.pet;

import com.mayhem.Mayhem;
import com.mayhem.pet.Companion;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * 소환수 고유 텍스처(2026-12-14): 울프라이더 늑대·늑구·흉포한 북극곰. 텍스처는 바닐라 모델 UV를 그대로 쓴다
 * ({@code textures/entity/companion/}). 소환수 표식 {@link Companion}은 모든 클라이언트에 동기화된다.
 */
public final class CompanionTextures {
	private static final Identifier WOLF_RIDER = tex("wolf_rider");
	private static final Identifier WOLF_RIDER_ANGRY = tex("wolf_rider_angry");
	private static final Identifier SWIFT_WOLF = tex("swift_wolf");
	private static final Identifier SWIFT_WOLF_ANGRY = tex("swift_wolf_angry");
	private static final Identifier FIERCE_POLAR_BEAR = tex("fierce_polar_bear");

	private CompanionTextures() {
	}

	private static Identifier tex(String name) {
		return Mayhem.id("textures/entity/companion/" + name + ".png");
	}

	private static @Nullable String kind(Entity entity) {
		Companion companion = Companion.of(entity);
		return companion == null ? null : companion.kind();
	}

	public static @Nullable Identifier wolf(Entity wolf, boolean angry) {
		String kind = kind(wolf);
		if ("wolf".equals(kind)) {
			return angry ? WOLF_RIDER_ANGRY : WOLF_RIDER;
		}
		if ("swift_wolf".equals(kind)) {
			return angry ? SWIFT_WOLF_ANGRY : SWIFT_WOLF;
		}
		return null;
	}

	public static @Nullable Identifier polarBear(Entity bear) {
		return "polar_bear".equals(kind(bear)) ? FIERCE_POLAR_BEAR : null;
	}

	/** 렌더 상태에 붙이는 텍스처 칸(북극곰 렌더러는 상태에 텍스처 필드가 없다) */
	public interface State {
		@Nullable Identifier mayhem$companionTexture();

		void mayhem$setCompanionTexture(@Nullable Identifier texture);
	}
}
