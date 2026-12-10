package com.mayhem.augment;

import com.mayhem.Mayhem;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;

public final class ModAttachments {
	/** 플레이어 증강 상태. 영구 저장 + 사망 시 복사. */
	public static final AttachmentType<PlayerAugmentData> PLAYER_AUGMENTS = AttachmentRegistry.<PlayerAugmentData>builder()
			.persistent(PlayerAugmentData.CODEC)
			.copyOnDeath()
			.initializer(() -> PlayerAugmentData.EMPTY)
			.buildAndRegister(Mayhem.id("player_augments"));

	private ModAttachments() {
	}

	/** 클래스 로딩으로 등록을 보장한다. */
	public static void init() {
	}
}
