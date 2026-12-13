package com.mayhem.client.fx;

import com.mayhem.Mayhem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * 2026-12-14 월드 이펙트 4차(텍스처 생성기 {@code mod/tools/gen_fx_textures_d.py}). 모두 가산 혼합.
 * <ul>
 * <li>earthquake: 시선 방향(bodyYaw)으로 0.3초에 걸쳐 뻗어 나가는 용암빛 균열 띠(길이 = radius, 판정 폭 3칸).</li>
 * <li>tidal_wave: 시선 방향으로 밀려가는 휘어진 물벽(폭 4칸, 끝에서 낮아지며 사라짐) + 바닥 물결 띠.</li>
 * <li>time_stop: 시전자를 따라가는 시계 격자 돔(반경 = radius) + 바닥 시계 눈금 고리.</li>
 * <li>blood_ring: 반경까지 퍼지는 핏빛 파문 고리 2겹.</li>
 * </ul>
 */
final class SkillFxBatch {
	private static final Identifier QUAKE = tex("quake_crack");
	private static final Identifier WAVE = tex("wave_wall");
	private static final Identifier DOME = tex("time_dome");
	private static final Identifier CLOCK = tex("time_ring");
	private static final Identifier BLOOD = tex("blood_ring");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final float TAU = (float) (Math.PI * 2);

	private SkillFxBatch() {
	}

	private static Identifier tex(String name) {
		return Mayhem.id("textures/fx/" + name + ".png");
	}

	private static RenderType additive(Identifier texture) {
		return RenderTypes.energySwirl(texture, 0F, 0F);
	}

	/** @return 이 kind를 그렸으면 true */
	static boolean submit(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		switch (s.kind) {
			case "earthquake" -> earthquake(s, poseStack, collector);
			case "tidal_wave" -> tidalWave(s, poseStack, collector);
			case "time_stop" -> timeStop(s, poseStack, collector);
			case "blood_ring" -> bloodRing(s, poseStack, collector);
			default -> {
				return false;
			}
		}
		return true;
	}

	private static float fadeInOut(SkillFxRenderer.State s, float in, float out) {
		return Math.min(Math.min(1F, s.time / in), Math.max(0F, (s.lifetime - s.time) / out));
	}

	private static float easeOut(float t) {
		float c = Math.clamp(t, 0F, 1F);
		return 1F - (1F - c) * (1F - c) * (1F - c);
	}

	private static void earthquake(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		float reach = s.radius * easeOut(s.time / 6F);
		float fade = Math.max(0F, Math.min(1F, (s.lifetime - s.time) / 10F));
		poseStack.pushPose();
		poseStack.rotate(Axis.YP.rotationDegrees(-s.bodyYaw));
		collector.submitCustomGeometry(poseStack, additive(QUAKE), (p, b) -> {
			strip(p, b, 0.6F, reach, s.radius, 3.2F, 0.05F, 0.9F * fade);
			strip(p, b, 0.6F, reach, s.radius, 1.2F, 0.08F, 0.6F * fade);
		});
		poseStack.popPose();
	}

	/** 바닥에 누운 띠: z 0~reach(텍스처 v = z / full), 폭 width */
	private static void strip(PoseStack.Pose pose, VertexConsumer buffer, float start, float reach, float full, float width, float y,
			float bright) {
		if (bright <= 0.01F || reach <= start) {
			return;
		}
		int segments = 48;
		float half = width / 2;
		for (int i = 0; i < segments; i++) {
			float z0 = start + (reach - start) * i / segments;
			float z1 = start + (reach - start) * (i + 1) / segments;
			float v0 = z0 / full;
			float v1 = z1 / full;
			vertex(pose, buffer, -half, y, z0, 0, v0, bright, 0, 1, 0);
			vertex(pose, buffer, half, y, z0, 1, v0, bright, 0, 1, 0);
			vertex(pose, buffer, half, y, z1, 1, v1, bright, 0, 1, 0);
			vertex(pose, buffer, -half, y, z1, 0, v1, bright, 0, 1, 0);
			vertex(pose, buffer, -half, y, z1, 0, v1, bright, 0, -1, 0);
			vertex(pose, buffer, half, y, z1, 1, v1, bright, 0, -1, 0);
			vertex(pose, buffer, half, y, z0, 1, v0, bright, 0, -1, 0);
			vertex(pose, buffer, -half, y, z0, 0, v0, bright, 0, -1, 0);
		}
	}

	private static void tidalWave(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		float t = Math.clamp(s.time / (s.lifetime - 4F), 0F, 1F);
		float distance = 0.8F + (s.radius - 0.8F) * easeOut(t);
		float height = 2.6F * (1F - t * 0.7F);
		float fade = fadeInOut(s, 2F, 6F);
		poseStack.pushPose();
		poseStack.rotate(Axis.YP.rotationDegrees(-s.bodyYaw));
		collector.submitCustomGeometry(poseStack, additive(WAVE), (p, b) -> {
			wall(p, b, distance, 2.4F, height, 0.75F * fade);
			wall(p, b, distance - 0.7F, 2.1F, height * 0.7F, 0.35F * fade);
		});
		poseStack.popPose();
	}

	/** 앞으로 볼록한 세로 물벽: 가운데가 distance, 양 끝은 조금 뒤 */
	private static void wall(PoseStack.Pose pose, VertexConsumer buffer, float distance, float half, float height, float bright) {
		if (bright <= 0.01F || height <= 0.05F) {
			return;
		}
		int segments = 32;
		for (int i = 0; i < segments; i++) {
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float x0 = -half + 2 * half * f0;
			float x1 = -half + 2 * half * f1;
			float z0 = distance - 0.6F * (x0 / half) * (x0 / half);
			float z1 = distance - 0.6F * (x1 / half) * (x1 / half);
			vertex(pose, buffer, x0, 0, z0, f0, 0, bright, 0, 0, 1);
			vertex(pose, buffer, x1, 0, z1, f1, 0, bright, 0, 0, 1);
			vertex(pose, buffer, x1, height, z1 + 0.3F, f1, 1, bright, 0, 0, 1);
			vertex(pose, buffer, x0, height, z0 + 0.3F, f0, 1, bright, 0, 0, 1);
			vertex(pose, buffer, x0, height, z0 + 0.3F, f0, 1, bright, 0, 0, -1);
			vertex(pose, buffer, x1, height, z1 + 0.3F, f1, 1, bright, 0, 0, -1);
			vertex(pose, buffer, x1, 0, z1, f1, 0, bright, 0, 0, -1);
			vertex(pose, buffer, x0, 0, z0, f0, 0, bright, 0, 0, -1);
		}
	}

	private static void timeStop(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		float grow = easeOut(s.time / 5F);
		float fade = fadeInOut(s, 2F, 8F);
		float r = s.radius * grow;
		collector.submitCustomGeometry(poseStack, additive(DOME), (p, b) -> sphere(p, b, r, 0F, s.time * 0.01F, 0.32F * fade));
		collector.submitCustomGeometry(poseStack, additive(CLOCK), (p, b) -> {
			ring(p, b, Math.max(0F, r - 1.6F), r, 0.06F, s.time * -0.03F, 0.9F * fade);
		});
	}

	private static void bloodRing(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		collector.submitCustomGeometry(poseStack, additive(BLOOD), (p, b) -> {
			for (int i = 0; i < 2; i++) {
				float t = (s.time - i * 3F) / 10F;
				if (t <= 0F) {
					continue;
				}
				float r = s.radius * easeOut(t);
				float bright = (t < 1F ? 0.85F : Math.max(0F, 0.85F - (s.time - i * 3F - 10F) / 6F)) * (i == 0 ? 1F : 0.6F);
				ring(p, b, Math.max(0F, r - 1.8F), r + 0.1F, 0.08F + i * 0.4F, 0F, bright);
			}
		});
	}

	/** 수평 고리(양면). u = 둘레(spin만큼 돎), v: 0 안쪽 → 1 바깥 */
	private static void ring(PoseStack.Pose pose, VertexConsumer buffer, float inner, float outer, float y, float spin, float bright) {
		if (bright <= 0.01F || outer <= 0.01F) {
			return;
		}
		int segments = 112;
		for (int i = 0; i < segments; i++) {
			float a0 = i * TAU / segments + spin;
			float a1 = (i + 1) * TAU / segments + spin;
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			vertex(pose, buffer, c0 * inner, y, s0 * inner, f0, 0, bright, 0, 1, 0);
			vertex(pose, buffer, c1 * inner, y, s1 * inner, f1, 0, bright, 0, 1, 0);
			vertex(pose, buffer, c1 * outer, y, s1 * outer, f1, 1, bright, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, y, s0 * outer, f0, 1, bright, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, y, s0 * outer, f0, 1, bright, 0, -1, 0);
			vertex(pose, buffer, c1 * outer, y, s1 * outer, f1, 1, bright, 0, -1, 0);
			vertex(pose, buffer, c1 * inner, y, s1 * inner, f1, 0, bright, 0, -1, 0);
			vertex(pose, buffer, c0 * inner, y, s0 * inner, f0, 0, bright, 0, -1, 0);
		}
	}

	/** 구(안팎 양면: 돔 안에 선 시전자에게도 보이게) */
	private static void sphere(PoseStack.Pose pose, VertexConsumer buffer, float radius, float cy, float spin, float bright) {
		if (bright <= 0.01F || radius <= 0.05F) {
			return;
		}
		int around = 48;
		int rows = 24;
		for (int j = 0; j < rows; j++) {
			float p0 = (float) Math.PI * j / rows;
			float p1 = (float) Math.PI * (j + 1) / rows;
			for (int i = 0; i < around; i++) {
				float a0 = i * TAU / around + spin;
				float a1 = (i + 1) * TAU / around + spin;
				float u0 = i / (float) around;
				float u1 = (i + 1) / (float) around;
				float v0 = j / (float) rows;
				float v1 = (j + 1) / (float) rows;
				for (int side = 0; side < 2; side++) {
					float n = side == 0 ? 1F : -1F;
					if (side == 0) {
						point(pose, buffer, radius, cy, p0, a0, u0, v0, bright, n);
						point(pose, buffer, radius, cy, p0, a1, u1, v0, bright, n);
						point(pose, buffer, radius, cy, p1, a1, u1, v1, bright, n);
						point(pose, buffer, radius, cy, p1, a0, u0, v1, bright, n);
					} else {
						point(pose, buffer, radius, cy, p1, a0, u0, v1, bright, n);
						point(pose, buffer, radius, cy, p1, a1, u1, v1, bright, n);
						point(pose, buffer, radius, cy, p0, a1, u1, v0, bright, n);
						point(pose, buffer, radius, cy, p0, a0, u0, v0, bright, n);
					}
				}
			}
		}
	}

	private static void point(PoseStack.Pose pose, VertexConsumer buffer, float radius, float cy, float polar, float angle, float u,
			float v, float bright, float side) {
		float sin = (float) Math.sin(polar);
		float nx = (float) Math.cos(angle) * sin;
		float ny = (float) Math.cos(polar);
		float nz = (float) Math.sin(angle) * sin;
		vertex(pose, buffer, nx * radius, cy + ny * radius, nz * radius, u, v, bright, nx * side, ny * side, nz * side);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, float bright,
			float nx, float ny, float nz) {
		int c = (int) (255 * Math.clamp(bright, 0F, 1F));
		buffer.addVertex(pose, x, y, z).setColor(c, c, c, c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(pose, nx, ny, nz);
	}
}
