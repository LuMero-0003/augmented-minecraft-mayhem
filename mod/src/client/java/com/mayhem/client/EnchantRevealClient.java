package com.mayhem.client;

import com.mayhem.network.EnchantRevealPayload;
import java.util.List;
import net.minecraft.network.chat.Component;

/** 마법 해킹: 서버가 보낸 칸별 인챈트 전체 문구. 마법 부여대 단서 대신 표시한다(mixin/EnchantmentScreenMixin). */
public final class EnchantRevealClient {
	private static List<Component> slots = List.of();

	private EnchantRevealClient() {
	}

	public static void apply(EnchantRevealPayload payload) {
		slots = payload.slots();
	}

	public static void reset() {
		slots = List.of();
	}

	/** 표시할 문구, 없으면 null. */
	public static Component get(int slot) {
		if (slot < 0 || slot >= slots.size() || slots.get(slot).getString().isEmpty()) {
			return null;
		}
		return slots.get(slot);
	}
}
