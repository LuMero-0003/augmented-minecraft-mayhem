package com.mayhem.client.fx;

import com.mayhem.Mayhem;
import com.mayhem.skill.ExtraSkills;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * 2026-12-13 월드 이펙트 3차(텍스처 생성기 {@code mod/tools/gen_fx_textures_c.py}).
 * <ul>
 * <li>gravity_well: 0.5초 동안 범위를 감싸며 커지는 우주(성운·별) 구 2겹 → 가운데 검은 블랙홀 + 광자 고리 + 기울어진 강착 원반 2장,
 * 끌어당기는 동안 별빛 줄기가 블랙홀로 빨려 든다. 끝나기 직전 블랙홀이 쪼그라들며 닫힌다.</li>
 * <li>sandevistan_ghost: 연한 반투명 청록 입체 사람 형상(머리·몸·팔·다리 상자, 몸 방향·팔다리 흔들림은 엔티티 yRot·xRot, 크기 = 플레이어 키), 수명 동안 옅어진다.</li>
 * <li>water_prison: 머리를 감싼 물방울(반투명 물 + 흐르는 물결 빛). 본인 1인칭에서는 그리지 않는다(후처리가 대신한다).</li>
 * <li>cleave: 대상 둘레를 한 바퀴 도는 붉은 휘두름 궤적 + 반경까지 퍼지는 충격 고리.</li>
 * </ul>
 */
final class SkillFxCosmic {
	private static final Identifier COSMOS = tex("cosmos");
	private static final Identifier COSMOS_DARK = tex("cosmos_dark");
	private static final Identifier ACCRETION = tex("accretion");
	private static final Identifier HOLE_CORE = tex("hole_core");
	private static final Identifier HOLE_GLOW = tex("hole_glow");
	private static final Identifier STAR_STREAK = tex("star_streak");
	private static final Identifier GHOST_FACE = tex("sandevistan_ghost_face");
	private static final Identifier WATER_ORB = tex("water_orb");
	private static final Identifier CLEAVE_ARC = tex("cleave_arc");
	private static final Identifier SHOCK_RING = tex("shock_ring");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final float TAU = (float) (Math.PI * 2);
	private static final float HOLE = (float) ExtraSkills.GRAVITY_HOLE;
	private static final int STREAKS = 56;
	private static final float GHOST_DELAY = 4F;
	private static final int OUTER = 1;
	private static final int INNER = 2;

	private SkillFxCosmic() {
	}

	private static Identifier tex(String name) {
		return Mayhem.id("textures/fx/" + name + ".png");
	}

	private static RenderType additive(Identifier texture) {
		return RenderTypes.energySwirl(texture, 0F, 0F);
	}

	/** @return 이 kind를 그렸으면 true */
	static boolean submit(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		switch (s.kind) {
			case "gravity_well" -> gravityWell(s, poseStack, collector, camera);
			case "sandevistan_ghost" -> ghost(s, poseStack, collector, camera);
			case "cleave" -> cleave(s, poseStack, collector);
			case "water_prison" -> waterPrison(s, poseStack, collector);
			default -> {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- 중력장

	private static void gravityWell(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		float form = easeOut(s.time / ExtraSkills.GRAVITY_FORM_TICKS);
		float fade = Math.min(1F, Math.max(0F, (s.lifetime - s.time) / 8F));
		// 끝나기 6 tick 전부터 블랙홀이 닫힌다
		float collapse = Math.clamp((s.lifetime - s.time) / 6F, 0F, 1F);
		float coreRadius = HOLE * form * (0.35F + 0.65F * collapse);
		float r = s.radius * form;

		// 범위를 감싸는 우주: 안에서도 보이게 양면, 두 겹이 반대로 돈다
		// 바깥 겹은 반투명으로 배경을 어둡게 덮어 낮에도 우주처럼, 안쪽 겹은 옅은 가산 성운·별
		// 반투명 겹은 카메라 쪽 한 면만(바깥에서는 바깥면, 안에서는 안쪽면): 앞뒤 두 면이 겹치면 블랙홀 빛까지 너무 어두워진다
		boolean inside = camera.pos.distanceToSqr(s.x, s.y, s.z) < r * r;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(COSMOS_DARK),
				(p, b) -> sphere(p, b, r, s.time * 0.006F, 0.7F * fade, inside ? INNER : OUTER, true));
		collector.submitCustomGeometry(poseStack, additive(COSMOS),
				(p, b) -> sphere(p, b, r * 0.82F, -s.time * 0.01F + 1.3F, 0.22F * fade, OUTER | INNER, false));
		// 빨려 드는 별빛 줄기(끌어당기는 동안)
		if (s.time >= ExtraSkills.GRAVITY_FORM_TICKS) {
			Vec3 toCamera = camera.pos.subtract(s.x, s.y, s.z);
			float pullFade = Math.min(1F, (s.time - ExtraSkills.GRAVITY_FORM_TICKS) / 4F) * fade;
			collector.submitCustomGeometry(poseStack, additive(STAR_STREAK), (p, b) -> streaks(s, p, b, toCamera, pullFade));
		}
		// 강착 원반 두 장(서로 다르게 기울어져 돈다)
		poseStack.pushPose();
		poseStack.rotate(new Quaternionf().rotateZ(0.35F).rotateY(s.time * 0.22F));
		collector.submitCustomGeometry(poseStack, additive(ACCRETION),
				(p, b) -> ring(p, b, coreRadius * 1.05F, coreRadius * 3.6F, 0.9F * fade));
		poseStack.popPose();
		poseStack.pushPose();
		poseStack.rotate(new Quaternionf().rotateX(-0.5F).rotateY(-s.time * 0.17F + 2F));
		collector.submitCustomGeometry(poseStack, additive(ACCRETION),
				(p, b) -> ring(p, b, coreRadius * 1.1F, coreRadius * 2.8F, 0.55F * fade));
		poseStack.popPose();
		// 검은 핵(불투명)
		if (coreRadius > 0.02F) {
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(HOLE_CORE), (p, b) -> solidSphere(p, b, coreRadius));
		}
		// 광자 고리·빛 번짐(카메라를 향한 판, 가운데는 비어 있어 핵이 검게 보인다)
		poseStack.pushPose();
		poseStack.rotate(camera.orientation);
		float pulse = 0.9F + 0.1F * (float) Math.sin(s.time * 0.6F);
		collector.submitCustomGeometry(poseStack, additive(HOLE_GLOW),
				(p, b) -> billboard(p, b, coreRadius / 0.33F, 0.95F * pulse * Math.max(fade, 0.3F) * form));
		poseStack.popPose();
	}

	private static void streaks(SkillFxRenderer.State s, PoseStack.Pose pose, VertexConsumer buffer, Vec3 toCamera, float bright) {
		if (bright <= 0.01F) {
			return;
		}
		float golden = (float) (Math.PI * (3 - Math.sqrt(5)));
		for (int i = 0; i < STREAKS; i++) {
			// 피보나치 구 위의 방향
			float y = 1F - 2F * (i + 0.5F) / STREAKS;
			float rr = (float) Math.sqrt(1 - y * y);
			float a = i * golden;
			Vec3 dir = new Vec3(Math.cos(a) * rr, y * 0.7, Math.sin(a) * rr).normalize();
			float phase = frac(s.time / 12F + i * 0.618F);
			float dist = HOLE + (s.radius - HOLE) * (float) Math.pow(1 - phase, 1.4);
			float length = 0.6F + 2.2F * (1 - phase);
			Vec3 head = dir.scale(dist);
			Vec3 tail = dir.scale(Math.min(s.radius, dist + length));
			Vec3 side = dir.cross(toCamera.subtract(head));
			if (side.lengthSqr() < 1e-6) {
				continue;
			}
			side = side.normalize().scale(0.05 + 0.05 * phase);
			float b = bright * Math.min(1F, phase * 4F) * 0.9F;
			Vec3 n = toCamera.subtract(head).normalize();
			vertex(pose, buffer, tail.subtract(side), 0, 0, b, n);
			vertex(pose, buffer, tail.add(side), 0, 1, b, n);
			vertex(pose, buffer, head.add(side), 1, 1, b, n);
			vertex(pose, buffer, head.subtract(side), 1, 0, b, n);
			vertex(pose, buffer, head.subtract(side), 1, 0, b, n.scale(-1));
			vertex(pose, buffer, head.add(side), 1, 1, b, n.scale(-1));
			vertex(pose, buffer, tail.add(side), 0, 1, b, n.scale(-1));
			vertex(pose, buffer, tail.subtract(side), 0, 0, b, n.scale(-1));
		}
	}

	// ---------------------------------------------------------------- 산데비스탄 잔상

	private static void ghost(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		// 생긴 뒤 0.2초(GHOST_DELAY tick)는 숨긴다: 그동안 본인이 앞으로 지나가 1인칭 화면을 뚫고 나오는 잔상이 줄어든다(2026-12-13)
		if (s.time < GHOST_DELAY) {
			return;
		}
		float t = Math.clamp((s.time - GHOST_DELAY) / Math.max(1F, s.lifetime - GHOST_DELAY), 0F, 1F);
		float bright = 0.28F * (float) Math.pow(1 - t, 1.5);
		if (bright <= 0.01F) {
			return;
		}
		// 마인크래프트 사람 모델 비율(픽셀: 키 32 = 1.8칸) × 플레이어 크기(radius = 키 / 1.8)
		float unit = 1.8F / 32F * Math.max(0.2F, s.radius);
		float swing = (float) Math.toRadians(s.swing);
		poseStack.pushPose();
		poseStack.rotate(new Quaternionf().rotateY((float) Math.toRadians(-s.bodyYaw)));
		poseStack.scale(unit, unit, unit);
		collector.submitCustomGeometry(poseStack, additive(GHOST_FACE), (p, b) -> {
			cuboid(p, b, -4, 24, -4, 4, 32, 4, bright);   // 머리
			cuboid(p, b, -4, 12, -2, 4, 24, 2, bright);   // 몸
		});
		limb(poseStack, collector, -6, 22, swing * -0.7F, 2, -10, bright);  // 오른팔(어깨 축, 다리와 반대로)
		limb(poseStack, collector, 6, 22, swing * 0.7F, 2, -10, bright);    // 왼팔
		limb(poseStack, collector, -2, 12, swing, 0, -12, bright);          // 오른다리(엉덩이 축)
		limb(poseStack, collector, 2, 12, -swing, 0, -12, bright);          // 왼다리
		poseStack.popPose();
	}

	/** 축(px, py)에서 X축으로 angle만큼 흔든 4×12×4 팔다리. top·bottom은 축 기준 세로 범위. */
	private static void limb(PoseStack poseStack, SubmitNodeCollector collector, float px, float py, float angle, float top, float bottom,
			float bright) {
		poseStack.pushPose();
		poseStack.translate(px, py, 0);
		poseStack.rotate(new Quaternionf().rotateX(angle));
		collector.submitCustomGeometry(poseStack, additive(GHOST_FACE), (p, b) -> cuboid(p, b, -2, bottom, -2, 2, top, 2, bright));
		poseStack.popPose();
	}

	/** 면 6장짜리 상자(바깥에서 반시계 방향). 각 면에 GHOST_FACE 한 장. */
	private static void cuboid(PoseStack.Pose p, VertexConsumer b, float x0, float y0, float z0, float x1, float y1, float z1, float bright) {
		// 앞(+Z)·뒤(-Z)
		vertex(p, b, x0, y0, z1, 0, 1, bright, 0, 0, 1);
		vertex(p, b, x1, y0, z1, 1, 1, bright, 0, 0, 1);
		vertex(p, b, x1, y1, z1, 1, 0, bright, 0, 0, 1);
		vertex(p, b, x0, y1, z1, 0, 0, bright, 0, 0, 1);
		vertex(p, b, x1, y0, z0, 0, 1, bright, 0, 0, -1);
		vertex(p, b, x0, y0, z0, 1, 1, bright, 0, 0, -1);
		vertex(p, b, x0, y1, z0, 1, 0, bright, 0, 0, -1);
		vertex(p, b, x1, y1, z0, 0, 0, bright, 0, 0, -1);
		// 오른쪽(+X)·왼쪽(-X)
		vertex(p, b, x1, y0, z1, 0, 1, bright, 1, 0, 0);
		vertex(p, b, x1, y0, z0, 1, 1, bright, 1, 0, 0);
		vertex(p, b, x1, y1, z0, 1, 0, bright, 1, 0, 0);
		vertex(p, b, x1, y1, z1, 0, 0, bright, 1, 0, 0);
		vertex(p, b, x0, y0, z0, 0, 1, bright, -1, 0, 0);
		vertex(p, b, x0, y0, z1, 1, 1, bright, -1, 0, 0);
		vertex(p, b, x0, y1, z1, 1, 0, bright, -1, 0, 0);
		vertex(p, b, x0, y1, z0, 0, 0, bright, -1, 0, 0);
		// 위·아래
		vertex(p, b, x0, y1, z1, 0, 1, bright, 0, 1, 0);
		vertex(p, b, x1, y1, z1, 1, 1, bright, 0, 1, 0);
		vertex(p, b, x1, y1, z0, 1, 0, bright, 0, 1, 0);
		vertex(p, b, x0, y1, z0, 0, 0, bright, 0, 1, 0);
		vertex(p, b, x0, y0, z0, 0, 1, bright, 0, -1, 0);
		vertex(p, b, x1, y0, z0, 1, 1, bright, 0, -1, 0);
		vertex(p, b, x1, y0, z1, 1, 0, bright, 0, -1, 0);
		vertex(p, b, x0, y0, z1, 0, 0, bright, 0, -1, 0);
	}
	// ---------------------------------------------------------------- 물 감옥

	private static void waterPrison(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		if (!s.hasMouth || s.ownView) {
			return;
		}
		float grow = easeOut(s.time / 5F);
		float r = s.radius * grow;
		poseStack.pushPose();
		poseStack.translate(s.head.x, s.head.y, s.head.z);
		// 물이 출렁이는 모양: 가로·세로가 번갈아 조금씩 늘어난다
		float wave = 0.045F * (float) Math.sin(s.time * 0.35F);
		poseStack.scale(1F + wave, 1F - wave, 1F + wave);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WATER_ORB),
				(p, b) -> sphere(p, b, r, s.time * 0.03F, 0.85F, OUTER, true));
		poseStack.popPose();
	}

	// ---------------------------------------------------------------- 광역 강타

	private static void cleave(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector) {
		float sweep = easeOut(s.time / 5F);
		float fade = Math.clamp((s.lifetime - s.time) / 4F, 0F, 1F);
		float start = (s.seed % 360) * TAU / 360F;
		collector.submitCustomGeometry(poseStack, additive(CLEAVE_ARC), (p, b) -> band(p, b, s.radius * 0.8F, 0.9F, 0F,
				start + TAU * sweep, TAU * (0.25F + 0.55F * sweep), 0.9F * fade));
		float ring = s.radius * easeOut(s.time / 5F);
		collector.submitCustomGeometry(poseStack, additive(SHOCK_RING),
				(p, b) -> ring(p, b, Math.max(0F, ring - 0.5F), ring, 0.6F * fade));
	}

	// ---------------------------------------------------------------- 도형

	private static float easeOut(float x) {
		float k = 1F - Math.clamp(x, 0F, 1F);
		return 1F - k * k * k;
	}

	private static float frac(float x) {
		return x - (float) Math.floor(x);
	}

	/** 수평 고리(양면), 원점 높이. v: 0 안쪽 → 1 바깥. */
	private static void ring(PoseStack.Pose pose, VertexConsumer buffer, float inner, float outer, float bright) {
		if (bright <= 0.01F || outer <= 0.01F) {
			return;
		}
		int segments = 96;
		for (int i = 0; i < segments; i++) {
			float a0 = i * TAU / segments;
			float a1 = (i + 1) * TAU / segments;
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			vertex(pose, buffer, c0 * inner, 0, s0 * inner, f0, 0, bright, 0, 1, 0);
			vertex(pose, buffer, c1 * inner, 0, s1 * inner, f1, 0, bright, 0, 1, 0);
			vertex(pose, buffer, c1 * outer, 0, s1 * outer, f1, 1, bright, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, 0, s0 * outer, f0, 1, bright, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, 0, s0 * outer, f0, 1, bright, 0, -1, 0);
			vertex(pose, buffer, c1 * outer, 0, s1 * outer, f1, 1, bright, 0, -1, 0);
			vertex(pose, buffer, c1 * inner, 0, s1 * inner, f1, 0, bright, 0, -1, 0);
			vertex(pose, buffer, c0 * inner, 0, s0 * inner, f0, 0, bright, 0, -1, 0);
		}
	}

	/** 수평 원호 띠(양면): head에서 거꾸로 arc만큼. 텍스처 가로 0 = 머리. */
	private static void band(PoseStack.Pose pose, VertexConsumer buffer, float radius, float width, float y, float head, float arc,
			float bright) {
		if (bright <= 0.01F) {
			return;
		}
		int segments = 64;
		float inner = Math.max(0.05F, radius - width / 2);
		float outer = radius + width / 2;
		for (int i = 0; i < segments; i++) {
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float a0 = head - arc * f0;
			float a1 = head - arc * f1;
			float b0 = bright * (1F - f0) * (1F - f0);
			float b1 = bright * (1F - f1) * (1F - f1);
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			vertex(pose, buffer, c0 * inner, y, s0 * inner, f0, 0, b0, 0, 1, 0);
			vertex(pose, buffer, c1 * inner, y, s1 * inner, f1, 0, b1, 0, 1, 0);
			vertex(pose, buffer, c1 * outer, y, s1 * outer, f1, 1, b1, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, y, s0 * outer, f0, 1, b0, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, y, s0 * outer, f0, 1, b0, 0, -1, 0);
			vertex(pose, buffer, c1 * outer, y, s1 * outer, f1, 1, b1, 0, -1, 0);
			vertex(pose, buffer, c1 * inner, y, s1 * inner, f1, 0, b1, 0, -1, 0);
			vertex(pose, buffer, c0 * inner, y, s0 * inner, f0, 0, b0, 0, -1, 0);
		}
	}

	/**
	 * 원점 중심 구. sides = OUTER(바깥면)·INNER(안쪽면, 범위 안에 선 사람에게도 보이게. 둘 다 그릴 때 겹친 면이 깊이 싸움으로 바둑판처럼 깨지지 않게 조금 안쪽).
	 * translucent면 색은 흰색·알파 = bright(반투명 혼합), 아니면 가산 혼합.
	 */
	private static void sphere(PoseStack.Pose pose, VertexConsumer buffer, float radius, float spin, float bright, int sides,
			boolean translucent) {
		if (bright <= 0.01F || radius <= 0.01F) {
			return;
		}
		int around = 64;
		int rows = 32;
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
				Vec3 q00 = point(p0, a0), q01 = point(p0, a1), q11 = point(p1, a1), q10 = point(p1, a0);
				float in = (sides & OUTER) != 0 ? radius * 0.985F : radius;
				if ((sides & OUTER) != 0) {
					shade(pose, buffer, q00.scale(radius), u0, v0, bright, q00, translucent);
					shade(pose, buffer, q01.scale(radius), u1, v0, bright, q01, translucent);
					shade(pose, buffer, q11.scale(radius), u1, v1, bright, q11, translucent);
					shade(pose, buffer, q10.scale(radius), u0, v1, bright, q10, translucent);
				}
				if ((sides & INNER) != 0) {
					shade(pose, buffer, q10.scale(in), u0, v1, bright, q10.scale(-1), translucent);
					shade(pose, buffer, q11.scale(in), u1, v1, bright, q11.scale(-1), translucent);
					shade(pose, buffer, q01.scale(in), u1, v0, bright, q01.scale(-1), translucent);
					shade(pose, buffer, q00.scale(in), u0, v0, bright, q00.scale(-1), translucent);
				}
			}
		}
	}

	private static void shade(PoseStack.Pose pose, VertexConsumer buffer, Vec3 p, float u, float v, float bright, Vec3 n,
			boolean translucent) {
		if (!translucent) {
			vertex(pose, buffer, p, u, v, bright, n);
			return;
		}
		int a = (int) (255 * Math.clamp(bright, 0F, 1F));
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(255, 255, 255, a).setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}

	private static Vec3 point(float polar, float angle) {
		double sin = Math.sin(polar);
		return new Vec3(Math.cos(angle) * sin, Math.cos(polar), Math.sin(angle) * sin);
	}

	/** 불투명 검은 구(바깥면). */
	private static void solidSphere(PoseStack.Pose pose, VertexConsumer buffer, float radius) {
		int around = 24;
		int rows = 12;
		for (int j = 0; j < rows; j++) {
			float p0 = (float) Math.PI * j / rows;
			float p1 = (float) Math.PI * (j + 1) / rows;
			for (int i = 0; i < around; i++) {
				float a0 = i * TAU / around;
				float a1 = (i + 1) * TAU / around;
				Vec3[] q = {point(p0, a0), point(p0, a1), point(p1, a1), point(p1, a0)};
				for (Vec3 n : q) {
					Vec3 v = n.scale(radius);
					buffer.addVertex(pose, (float) v.x, (float) v.y, (float) v.z).setColor(255, 255, 255, 255).setUv(0.5F, 0.5F)
							.setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
				}
			}
		}
	}

	/** 카메라 평면(XY) 정사각형. */
	private static void billboard(PoseStack.Pose pose, VertexConsumer buffer, float half, float bright) {
		vertex(pose, buffer, -half, -half, 0, 0, 1, bright, 0, 0, 1);
		vertex(pose, buffer, half, -half, 0, 1, 1, bright, 0, 0, 1);
		vertex(pose, buffer, half, half, 0, 1, 0, bright, 0, 0, 1);
		vertex(pose, buffer, -half, half, 0, 0, 0, bright, 0, 0, 1);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Vec3 p, float u, float v, float bright, Vec3 n) {
		vertex(pose, buffer, (float) p.x, (float) p.y, (float) p.z, u, v, bright, (float) n.x, (float) n.y, (float) n.z);
	}

	/** 가산 혼합: 색·알파 모두 밝기. */
	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, float bright,
			float nx, float ny, float nz) {
		int c = (int) (255 * Math.clamp(bright, 0F, 1F));
		buffer.addVertex(pose, x, y, z).setColor(c, c, c, c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(pose, nx, ny, nz);
	}
}
