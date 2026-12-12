package com.mayhem.client;

import com.mayhem.network.SkillAimConfirmPayload;
import com.mayhem.network.SkillAimPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 지점 지정 스킬 조준(서버 skill/Targeting): 조준 중에는 시선이 닿는 곳에 범위 원을 그리고(tick 기즈모),
 * 좌클릭하면 확정 패킷을 보낸다(공격·채굴하지 않음). 액티브 키를 다시 누르면 서버가 취소한다.
 */
public final class SkillAimClient {
	private static final int STROKE = 0xFFB8E8FF;
	private static final int FILL = 0x3364B4FF;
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
			return;
		}
		if (--ticksLeft <= 0 || !minecraft.player.isAlive()) {
			active = false;
			return;
		}
		Vec3 eye = minecraft.player.getEyePosition();
		HitResult hit = minecraft.player.pick(range, 1F, false);
		Vec3 at = hit.getType() == HitResult.Type.MISS ? eye.add(minecraft.player.getLookAngle().scale(range)) : hit.getLocation();
		try (var collection = minecraft.collectPerTickGizmos()) {
			Gizmos.circle(at.add(0, 0.05, 0), radius, GizmoStyle.strokeAndFill(STROKE, 2.0F, FILL));
			Gizmos.circle(at.add(0, 0.05, 0), radius * 0.5F, GizmoStyle.stroke(STROKE, 1.0F));
		}
	}
}