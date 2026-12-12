package com.mayhem.client;

import com.mayhem.fx.SkillFx;
import com.mayhem.network.SkillAimConfirmPayload;
import com.mayhem.network.SkillAimPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 지점 지정 스킬 조준(서버 skill/Targeting): 조준 중에는 시선이 닿는 곳에 범위 고리를 그리고
 * (클라이언트 전용 SkillFx {@code aim_ring} = 블리자드 바닥 테두리, 2026-12-13: tick 기즈모 원은 잘 안 보였다),
 * 좌클릭하면 확정 패킷을 보낸다(공격·채굴하지 않음). 액티브 키를 다시 누르면 서버가 취소한다.
 */
public final class SkillAimClient {
	/** 클라이언트에만 있는 미리보기 엔티티 id(서버 id와 겹치지 않게 음수). */
	private static final int PREVIEW_ID = -0x4D41;
	private static SkillFx preview;
	private static boolean active;
	private static float radius;
	private static float range;
	private static int ticksLeft;

	private SkillAimClient() {
	}

	public static void apply(SkillAimPayload payload) {
		active = payload.active();
		radius = payload.radius();
		range = payload.range();
		ticksLeft = payload.ticks();
		Minecraft minecraft = Minecraft.getInstance();
		if (active && minecraft.player != null) {
			minecraft.player.sendOverlayMessage(Component.translatable("mayhem.skill.aim_hint"));
		}
	}

	public static void reset() {
		active = false;
		preview = null;
	}

	public static boolean active() {
		return active;
	}

	/** MinecraftAttackMixin: 조준 중 좌클릭 = 확정. @return true면 공격을 막는다 */
	public static boolean onAttack() {
		if (!active) {
			return false;
		}
		active = false;
		ClientPlayNetworking.send(SkillAimConfirmPayload.INSTANCE);
		return true;
	}

	public static void tick(Minecraft minecraft) {
		if (!active || minecraft.player == null || minecraft.level == null) {
			removePreview(minecraft);
			return;
		}
		if (--ticksLeft <= 0 || !minecraft.player.isAlive()) {
			active = false;
			removePreview(minecraft);
			return;
		}
		Vec3 eye = minecraft.player.getEyePosition();
		HitResult hit = minecraft.player.pick(range, 1F, false);
		Vec3 at = hit.getType() == HitResult.Type.MISS ? eye.add(minecraft.player.getLookAngle().scale(range)) : hit.getLocation();
		if (preview == null || preview.level() != minecraft.level || preview.isRemoved()) {
			preview = SkillFx.preview(minecraft.level, "aim_ring", radius);
			preview.setId(PREVIEW_ID);
			preview.snapTo(at);
			preview.setOldPosAndRot();
			minecraft.level.addEntity(preview);
		}
		preview.setRadius(radius);
		preview.setPos(at.x, at.y, at.z);
	}

	private static void removePreview(Minecraft minecraft) {
		if (preview != null && minecraft.level != null && preview.level() == minecraft.level) {
			minecraft.level.removeEntity(PREVIEW_ID, Entity.RemovalReason.DISCARDED);
		}
		preview = null;
	}
}
