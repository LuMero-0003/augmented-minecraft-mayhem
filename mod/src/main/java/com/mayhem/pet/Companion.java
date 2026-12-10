package com.mayhem.pet;

import com.mayhem.Mayhem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;

/**
 * 증강이 소환한 개체 표식(엔티티 첨부 {@code mayhem:companion}, 영구·모든 클라이언트에 동기화).
 * kind: {@code wolf}·{@code polar_bear}(소환수, owner = 주인), {@code admin}(밴 웨이브, owner = 쫓는 대상).
 * 관리 중이 아닌 표식 개체가 로드되면(서버 비정상 종료 등) 지운다.
 */
public record Companion(UUID owner, String kind) {
	public static final Codec<Companion> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Companion::owner),
			Codec.STRING.fieldOf("kind").forGetter(Companion::kind)
	).apply(instance, Companion::new));
	public static final StreamCodec<RegistryFriendlyByteBuf, Companion> STREAM_CODEC = StreamCodec.composite(
			UUIDUtil.STREAM_CODEC, Companion::owner,
			ByteBufCodecs.STRING_UTF8, Companion::kind,
			Companion::new);
	public static final AttachmentType<Companion> ATTACHMENT = AttachmentRegistry.<Companion>builder()
			.persistent(CODEC)
			.syncWith(STREAM_CODEC, AttachmentSyncPredicate.all())
			.buildAndRegister(Mayhem.id("companion"));

	public static Companion of(Entity entity) {
		return entity.getAttached(ATTACHMENT);
	}

	public static boolean is(Entity entity, String kind) {
		Companion companion = of(entity);
		return companion != null && companion.kind().equals(kind);
	}

	public static void init() {
	}
}
