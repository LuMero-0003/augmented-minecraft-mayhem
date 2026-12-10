package com.mayhem.stealth;

import com.mayhem.Mayhem;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * 잠입: 속성 {@code mayhem:silent_sneak}가 0보다 크면 그 플레이어가 낸 진동(게임 이벤트)을 막는다(서버 전용).
 * 웅크린 동안은 모든 진동, 상자(컨테이너) 열기·닫기는 항상. 스컬크 감지기·슈리커·워든은 진동으로만 소리를 듣는다.
 * 소리 자체(다른 플레이어가 듣는 효과음)는 그대로다. 적용 위치: mixin/ServerLevelGameEventMixin.
 */
public final class SilentSneak {
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("silent_sneak"), new RangedAttribute("attribute.name.mayhem.silent_sneak", 0.0, 0.0, 1.0));

	private SilentSneak() {
	}

	public static void register() {
	}

	public static boolean suppresses(Entity source, Holder<GameEvent> event) {
		if (!(source instanceof ServerPlayer player)) {
			return false;
		}
		AttributeInstance instance = player.getAttribute(ATTRIBUTE);
		if (instance == null || instance.getValue() <= 0) {
			return false;
		}
		return player.isShiftKeyDown() || event.value() == GameEvent.CONTAINER_OPEN.value()
				|| event.value() == GameEvent.CONTAINER_CLOSE.value();
	}
}
