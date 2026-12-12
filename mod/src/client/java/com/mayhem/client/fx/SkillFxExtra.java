package com.mayhem.client.fx;

import com.mayhem.Mayhem;
import com.mayhem.skill.MoreSkills;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * 2026-12-13 새 스킬 월드 이펙트(SkillFx kind별). 텍스처 생성기: {@code mod/tools/gen_fx_textures_b.ps1}.
 * <ul>
 * <li>blizzard: 바닥 서리 + 둘레 얼음 고리 + 높이별로 도는 눈 소용돌이 띠 3개</li>
 * <li>frost_zone: 시전자를 따라가는 서리 원판이 0.6초에 반경까지 번지고 둘레 고리가 맥동</li>
 * <li>meteor: 하늘에서 떨어지는 불덩이(+꼬리), 착지 후 불 고리와 균열</li>
 * <li>sonic_blast: 시선 방향으로 퍼져 나가는 음파 고리 4겹(판정 원뿔과 같은 각)</li>
 * <li>heal_bell: 바닥·가슴 높이 금빛 고리가 반경까지 퍼짐</li>
 * <li>divine: 몸을 감싸는 금빛 육각 보호막</li>
 * <li>rewind: 되돌아간 자리에서 안쪽으로 모이는 보라 고리</li>
 * <li>grapple: 손에서 걸린 지점까지 뻗는 밧줄</li>
 * </ul>
 */
final class SkillFxExtra {
	private static final Identifier FROST_RING = tex("frost_ring");
	private static final Identifier FROST_GROUND = tex("frost_ground");
	private static final Identifier SNOW_SWIRL = tex("snow_swirl");
	private static final Identifier SONIC_RING = tex("sonic_ring");
	private static final Identifier GOLD_RING = tex("gold_ring");
	private static final Identifier REWIND_RING = tex("rewind_ring");
	private static final Identifier DIVINE_SHELL = tex("divine_shell");
	private static final Identifier METEOR_CORE = tex("meteor_core");
	private static final Identifier SHOCK_RING = tex("shock_ring");
	private static final Identifier GROUND_CRACK = tex("ground_crack");
	private static final Identifier ROPE = tex("grapple_rope");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final float TAU = (float) (Math.PI * 2);
	/** 음파 폭발 원뿔 반각(판정과 같게, MoreSkills.SONIC_COS = cos 30°). */
	private static final float SONIC_TAN = (float) Math.tan(Math.acos(MoreSkills.SONIC_COS));

	private SkillFxExtra() {
	}

	private static Identifier tex(String name) {
		return Mayhem.id("textures/fx/" + name + ".png");
	}

	private static RenderType additive(Identifier texture) {
		return RenderTypes.energySwirl(texture, 0F, 0F);
	}

	/**
	 * 바닥 고리·원판이 지형을 따라가게(2026-12-13): 평평한 원은 경사·계단에서 블록에 파묻히거나 떠서 깨져 보였다.
	 * 이펙트 위치 기준 (x, z) 칸의 지면 높이(충돌 상자 윗면, 눈 층은 모양 윗면)를 위 1.5칸 ~ 아래 3칸에서 찾는다.
	 * 칸마다 한 번만 찾고(프레임마다 새로 만든다), 못 찾으면 이펙트 높이 그대로.
	 */
	static final class Ground {
		private static final double UP = 1.5;
		private static final double DOWN = 3;
		private final ClientLevel level;
		private final double ox, oy, oz;
		private final Map<Long, Float> cache = new HashMap<>();
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		Ground(SkillFxRenderer.State s) {
			level = Minecraft.getInstance().level;
			ox = s.x;
			oy = s.y;
			oz = s.z;
		}

		/** 이펙트 기준 상대 좌표 (x, z)의 지면 높이(상대 y) + lift. */
		float y(float x, float z, float lift) {
			if (level == null) {
				return lift;
			}
			int bx = (int) Math.floor(ox + x);
			int bz = (int) Math.floor(oz + z);
			return cache.computeIfAbsent(BlockPos.asLong(bx, 0, bz), k -> surface(bx, bz)) + lift;
		}

		private float surface(int bx, int bz) {
			int top = (int) Math.floor(oy + UP);
			int bottom = (int) Math.floor(oy - DOWN);
			for (int by = top; by >= bottom; by--) {
				pos.set(bx, by, bz);
				BlockState state = level.getBlockState(pos);
				VoxelShape shape = state.getCollisionShape(level, pos);
				if (shape.isEmpty() && state.getBlock() instanceof SnowLayerBlock) {
					shape = state.getShape(level, pos);
				}
				if (!shape.isEmpty()) {
					return (float) Math.min(UP, by + shape.max(Direction.Axis.Y) - oy);
				}
			}
			return 0F;
		}
	}

	static void submit(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		switch (s.kind) {
			case "blizzard" -> {
				float fade = fadeInOut(s, 5F, 12F);
				Ground g = new Ground(s);
				// 밝은 지형(눈·모래) 위에서도 보이게 바닥 범위를 진하게, 눈 소용돌이는 6칸 높이까지
				collector.submitCustomGeometry(poseStack, additive(FROST_GROUND), (p, b) -> disc(p, b, g, s.radius, 0.06F, 0.5F * fade));
				collector.submitCustomGeometry(poseStack, additive(FROST_RING), (p, b) -> {
					ring(p, b, g, s.radius - 1.1F, s.radius + 0.1F, 0.08F, 0.95F * fade);
					ring(p, b, g, s.radius - 0.35F, s.radius + 0.05F, 0.1F, 0.8F * fade);
				});
				collector.submitCustomGeometry(poseStack, additive(SNOW_SWIRL), (p, b) -> {
					float spin = s.time * 0.32F;
					cylinder(p, b, s.radius * 0.97F, 0.1F, 6.5F, spin * 0.6F, 0.35F * fade);
					cylinder(p, b, s.radius * 0.7F, 0.3F, 5.5F, -spin * 0.8F + 1F, 0.25F * fade);
					band(p, b, s.radius * 0.85F, 1.3F, 0.6F, spin, TAU * 0.8F, 0.45F * fade);
					band(p, b, s.radius * 0.55F, 1.0F, 1.7F, spin * 1.3F + 2F, TAU * 0.7F, 0.4F * fade);
					band(p, b, s.radius * 0.95F, 0.9F, 2.9F, spin * 0.8F + 4F, TAU * 0.6F, 0.38F * fade);
					band(p, b, s.radius * 0.7F, 1.1F, 4.1F, spin * 1.15F + 1F, TAU * 0.65F, 0.34F * fade);
					band(p, b, s.radius * 0.9F, 1.0F, 5.3F, spin * 0.9F + 3F, TAU * 0.55F, 0.3F * fade);
				});
			}
			case "aim_ring" -> {
				// 조준 범위(SkillAimClient, 클라이언트 전용): 블리자드 바닥 테두리 고리만 그대로
				float pulse = 0.85F + 0.15F * (float) Math.sin(s.time * 0.25F);
				Ground g = new Ground(s);
				collector.submitCustomGeometry(poseStack, additive(FROST_RING), (p, b) -> {
					ring(p, b, g, s.radius - 1.1F, s.radius + 0.1F, 0.08F, 0.95F * pulse);
					ring(p, b, g, s.radius - 0.35F, s.radius + 0.05F, 0.1F, 0.8F * pulse);
				});
			}
			case "frost_zone" -> {
				float fade = fadeInOut(s, 4F, 20F);
				float grow = easeOut(s.time / 12F);
				float r = s.radius * grow;
				float pulse = 0.8F + 0.2F * (float) Math.sin(s.time * 0.3F);
				Ground g = new Ground(s);
				// 가장자리 선만(2026-12-13 요청)
				collector.submitCustomGeometry(poseStack, additive(FROST_RING),
						(p, b) -> ring(p, b, g, Math.max(0F, r - 0.3F), r + 0.05F, 0.09F, 0.85F * fade * pulse));
			}
			case "meteor" -> meteor(s, poseStack, collector, camera);
			case "sonic_blast" -> {
				if (s.hasMouth) {
					collector.submitCustomGeometry(poseStack, additive(SONIC_RING), (p, b) -> sonic(s, p, b));
				}
			}
			case "heal_bell" -> {
				Ground g = new Ground(s);
				collector.submitCustomGeometry(poseStack, additive(GOLD_RING), (p, b) -> {
				for (int i = 0; i < 2; i++) {
					float t = (s.time - i * 2F) / 9F;
					if (t <= 0F) {
						continue;
					}
					float r = s.radius * easeOut(t);
					float bright = (t < 1F ? 0.75F : Math.max(0F, 0.75F - (s.time - i * 2F - 9F) / 10F)) * (i == 0 ? 1F : 0.6F);
					ring(p, b, i == 0 ? g : null, Math.max(0F, r - 1.4F), r + 0.1F, i == 0 ? 0.1F : 1.0F, bright);
				}
				});
			}
			case "divine" -> {
				float fade = fadeInOut(s, 2F, 6F);
				float pulse = 0.85F + 0.15F * (float) Math.sin(s.time * 0.8F);
				collector.submitCustomGeometry(poseStack, additive(DIVINE_SHELL),
						(p, b) -> sphere(p, b, 1.15F, 0.95F, s.time * 0.05F, 0.45F * fade * pulse));
			}
			case "rewind" -> {
				Ground g = new Ground(s);
				collector.submitCustomGeometry(poseStack, additive(REWIND_RING), (p, b) -> {
					float t = Math.clamp(s.time / s.lifetime, 0F, 1F);
					float r = 1.6F * (1F - easeOut(t)) + 0.3F;
					float bright = 0.7F * (1F - t);
					ring(p, b, g, Math.max(0F, r - 0.6F), r + 0.05F, 0.1F, bright);
					ring(p, b, null, Math.max(0F, r - 0.6F), r + 0.05F, 1.0F, bright * 0.7F);
					ring(p, b, null, Math.max(0F, r - 0.6F), r + 0.05F, 1.9F, bright * 0.5F);
				});
			}
			case "grapple" -> {
				if (s.hasMouth) {
					Vec3 start = s.mouth;
					Vec3 end = start.lerp(Vec3.ZERO, Math.min(1F, s.time / 2F));
					collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(ROPE),
							(p, b) -> rope(p, b, start, end, camera.pos.subtract(s.x, s.y, s.z)));
				}
			}
			default -> {
				if (s.kind.startsWith("icon:") && s.hasMouth) {
					headIcon(s, poseStack, collector, camera);
				}
			}
		}
	}

	/** kind "icon:<증강 아이콘 이름>": 따라가는 대상 머리 위에 증강 아이콘(textures/item/augment_icon)을 띄운다(전쟁의 북 적용 중 표시). */
	private static void headIcon(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		Identifier texture = Mayhem.id("textures/item/augment_icon/" + s.kind.substring(5) + ".png");
		float bob = (float) Math.sin(s.time * 0.15F) * 0.05F;
		poseStack.pushPose();
		poseStack.translate(0, s.ownerHeight + 0.75F + bob, 0);
		poseStack.rotate(camera.orientation);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture), (p, b) -> {
			Vec3 n = new Vec3(0, 0, 1);
			float h = 0.3F;
			solid(p, b, new Vec3(-h, -h, 0), 0, 1, n);
			solid(p, b, new Vec3(h, -h, 0), 1, 1, n);
			solid(p, b, new Vec3(h, h, 0), 1, 0, n);
			solid(p, b, new Vec3(-h, h, 0), 0, 0, n);
		});
		poseStack.popPose();
	}

	// ---------------------------------------------------------------- 메테오

	private static void meteor(SkillFxRenderer.State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 offset = MoreSkills.METEOR_OFFSET;
		float fall = (float) Math.ceil(offset.length() / MoreSkills.METEOR_SPEED);
		if (s.time < fall) {
			float k = 1F - s.time / fall;
			Vec3 at = offset.scale(k);
			Vec3 back = offset.normalize();
			poseStack.pushPose();
			poseStack.translate(at.x, at.y, at.z);
			// 카메라를 향한 판
			poseStack.rotate(camera.orientation);
			collector.submitCustomGeometry(poseStack, additive(METEOR_CORE), (p, b) -> billboard(p, b, 0, 0, 1.5F, 1F));
			poseStack.popPose();
			for (int i = 1; i <= 5; i++) {
				Vec3 trail = at.add(back.scale(i * 1.1));
				float size = 1.3F - i * 0.18F;
				float bright = 0.7F - i * 0.12F;
				poseStack.pushPose();
				poseStack.translate(trail.x, trail.y, trail.z);
				poseStack.rotate(camera.orientation);
				collector.submitCustomGeometry(poseStack, additive(METEOR_CORE), (p, b) -> billboard(p, b, 0, 0, size, bright));
				poseStack.popPose();
			}
			return;
		}
		float te = s.time - fall;
		float ringT = easeOut(te / 5F);
		float ringFade = te < 8F ? 1F : Math.max(0F, 1F - (te - 8F) / 12F);
		float r = s.radius * ringT;
		Ground g = new Ground(s);
		collector.submitCustomGeometry(poseStack, additive(SHOCK_RING),
				(p, b) -> ring(p, b, g, Math.max(0F, r - 1.4F), r + 0.15F, 0.08F, 0.7F * ringFade));
		float crack = Math.max(0F, 1F - te / 24F);
		collector.submitCustomGeometry(poseStack, additive(GROUND_CRACK), (p, b) -> disc(p, b, g, s.radius, 0.05F, 0.8F * crack));
	}

	// ---------------------------------------------------------------- 음파 폭발

	private static void sonic(SkillFxRenderer.State s, PoseStack.Pose pose, VertexConsumer buffer) {
		Vec3 axis = s.look.normalize();
		Vec3 helper = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 u = axis.cross(helper).normalize();
		Vec3 v = axis.cross(u).normalize();
		for (int k = 0; k < 4; k++) {
			float local = s.time - k * 1.5F;
			if (local <= 0F) {
				continue;
			}
			float d = 0.8F + local * 1.4F;
			float range = (float) MoreSkills.SONIC_RANGE;
			if (d > range) {
				continue;
			}
			float radius = Math.max(0.3F, d * SONIC_TAN);
			float bright = 0.75F * (1F - d / range);
			Vec3 center = s.mouth.add(axis.scale(d));
			float inner = Math.max(0F, radius - 0.6F);
			float outer = radius + 0.12F;
			int segments = 64;
			for (int i = 0; i < segments; i++) {
				float a0 = i * TAU / segments;
				float a1 = (i + 1) * TAU / segments;
				Vec3 i0 = center.add(u.scale(Math.cos(a0) * inner)).add(v.scale(Math.sin(a0) * inner));
				Vec3 i1 = center.add(u.scale(Math.cos(a1) * inner)).add(v.scale(Math.sin(a1) * inner));
				Vec3 o1 = center.add(u.scale(Math.cos(a1) * outer)).add(v.scale(Math.sin(a1) * outer));
				Vec3 o0 = center.add(u.scale(Math.cos(a0) * outer)).add(v.scale(Math.sin(a0) * outer));
				float f0 = i / (float) segments;
				float f1 = (i + 1) / (float) segments;
				Vec3 back = axis.scale(-1);
				vertex(pose, buffer, i0, f0, 0, bright, axis);
				vertex(pose, buffer, i1, f1, 0, bright, axis);
				vertex(pose, buffer, o1, f1, 1, bright, axis);
				vertex(pose, buffer, o0, f0, 1, bright, axis);
				vertex(pose, buffer, o0, f0, 1, bright, back);
				vertex(pose, buffer, o1, f1, 1, bright, back);
				vertex(pose, buffer, i1, f1, 0, bright, back);
				vertex(pose, buffer, i0, f0, 0, bright, back);
			}
		}
	}

	// ---------------------------------------------------------------- 공용 도형

	private static float easeOut(float x) {
		float k = 1F - Math.clamp(x, 0F, 1F);
		return 1F - k * k * k;
	}

	private static float fadeInOut(SkillFxRenderer.State s, float in, float out) {
		return Math.min(Math.min(1F, s.time / in), Math.max(0F, (s.lifetime - s.time) / out));
	}

	/** 지형을 따르면 지면 + y, 아니면(g == null) 이펙트 기준 y. */
	private static float yAt(Ground g, float x, float z, float y) {
		return g == null ? y : g.y(x, z, y);
	}

	/** 수평 고리(양면). v: 0 안쪽 → 1 바깥. g가 있으면 지형을 따라간다(y = 지면 위 높이). */
	private static void ring(PoseStack.Pose pose, VertexConsumer buffer, Ground g, float inner, float outer, float y, float bright) {
		if (bright <= 0.01F || outer <= 0.01F) {
			return;
		}
		int segments = 112;
		for (int i = 0; i < segments; i++) {
			float a0 = i * TAU / segments;
			float a1 = (i + 1) * TAU / segments;
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			float yi0 = yAt(g, c0 * inner, s0 * inner, y), yi1 = yAt(g, c1 * inner, s1 * inner, y);
			float yo0 = yAt(g, c0 * outer, s0 * outer, y), yo1 = yAt(g, c1 * outer, s1 * outer, y);
			vertex(pose, buffer, c0 * inner, yi0, s0 * inner, f0, 0, bright, 0, 1, 0);
			vertex(pose, buffer, c1 * inner, yi1, s1 * inner, f1, 0, bright, 0, 1, 0);
			vertex(pose, buffer, c1 * outer, yo1, s1 * outer, f1, 1, bright, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, yo0, s0 * outer, f0, 1, bright, 0, 1, 0);
			vertex(pose, buffer, c0 * outer, yo0, s0 * outer, f0, 1, bright, 0, -1, 0);
			vertex(pose, buffer, c1 * outer, yo1, s1 * outer, f1, 1, bright, 0, -1, 0);
			vertex(pose, buffer, c1 * inner, yi1, s1 * inner, f1, 0, bright, 0, -1, 0);
			vertex(pose, buffer, c0 * inner, yi0, s0 * inner, f0, 0, bright, 0, -1, 0);
		}
	}

	/** 수평 원판(양면), 평면 uv로 텍스처를 그대로 깐다. g가 있으면 지형을 따라간다. */
	private static void disc(PoseStack.Pose pose, VertexConsumer buffer, Ground g, float radius, float y, float bright) {
		if (bright <= 0.01F || radius <= 0.01F) {
			return;
		}
		int segments = 96;
		int rings = 6;
		for (int j = 0; j < rings; j++) {
			float r0 = radius * j / rings;
			float r1 = radius * (j + 1) / rings;
			for (int i = 0; i < segments; i++) {
				float a0 = i * TAU / segments;
				float a1 = (i + 1) * TAU / segments;
				float[][] pts = {{r0, a0}, {r0, a1}, {r1, a1}, {r1, a0}};
				for (int side = 0; side < 2; side++) {
					for (int q = 0; q < 4; q++) {
						float[] pt = pts[side == 0 ? q : 3 - q];
						float x = (float) Math.cos(pt[1]) * pt[0];
						float z = (float) Math.sin(pt[1]) * pt[0];
						vertex(pose, buffer, x, yAt(g, x, z, y), z, 0.5F + x / (2 * radius), 0.5F + z / (2 * radius), bright, 0, side == 0 ? 1 : -1, 0);
					}
				}
			}
		}
	}

	/** 수평 원호 띠(양면): head에서 거꾸로 arc만큼, 머리가 밝고 꼬리로 사라진다. */
	private static void band(PoseStack.Pose pose, VertexConsumer buffer, float radius, float width, float y, float head, float arc,
			float bright) {
		if (bright <= 0.01F) {
			return;
		}
		int segments = 72;
		float inner = Math.max(0.05F, radius - width / 2);
		float outer = radius + width / 2;
		for (int i = 0; i < segments; i++) {
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float a0 = head - arc * f0;
			float a1 = head - arc * f1;
			float b0 = bright * (1F - f0) * (1F - f0) * Math.min(1F, f0 * 10F + 0.3F);
			float b1 = bright * (1F - f1) * (1F - f1) * Math.min(1F, f1 * 10F + 0.3F);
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

	/** 세로 원통 벽(양면): y0~y1, 텍스처 세로 = 높이(가운데가 밝은 띠 텍스처라 위아래가 흐려진다). */
	private static void cylinder(PoseStack.Pose pose, VertexConsumer buffer, float radius, float y0, float y1, float spin, float bright) {
		if (bright <= 0.01F) {
			return;
		}
		int segments = 96;
		for (int i = 0; i < segments; i++) {
			float a0 = i * TAU / segments + spin;
			float a1 = (i + 1) * TAU / segments + spin;
			float u0 = i / (float) segments;
			float u1 = (i + 1) / (float) segments;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			vertex(pose, buffer, c0 * radius, y0, s0 * radius, u0, 0, bright, c0, 0, s0);
			vertex(pose, buffer, c1 * radius, y0, s1 * radius, u1, 0, bright, c1, 0, s1);
			vertex(pose, buffer, c1 * radius, y1, s1 * radius, u1, 1, bright, c1, 0, s1);
			vertex(pose, buffer, c0 * radius, y1, s0 * radius, u0, 1, bright, c0, 0, s0);
			vertex(pose, buffer, c0 * radius, y1, s0 * radius, u0, 1, bright, -c0, 0, -s0);
			vertex(pose, buffer, c1 * radius, y1, s1 * radius, u1, 1, bright, -c1, 0, -s1);
			vertex(pose, buffer, c1 * radius, y0, s1 * radius, u1, 0, bright, -c1, 0, -s1);
			vertex(pose, buffer, c0 * radius, y0, s0 * radius, u0, 0, bright, -c0, 0, -s0);
		}
	}

	/** 구(바깥면만): 중심 높이 cy, 둘레 방향 회전 spin. */
	private static void sphere(PoseStack.Pose pose, VertexConsumer buffer, float radius, float cy, float spin, float bright) {
		if (bright <= 0.01F) {
			return;
		}
		int around = 32;
		int rows = 16;
		for (int j = 0; j < rows; j++) {
			float p0 = (float) Math.PI * j / rows;
			float p1 = (float) Math.PI * (j + 1) / rows;
			for (int i = 0; i < around; i++) {
				float a0 = i * TAU / around + spin;
				float a1 = (i + 1) * TAU / around + spin;
				float u0 = i / (float) around;
				float u1 = (i + 1) / (float) around;
				spherePoint(pose, buffer, radius, cy, p0, a0, u0, j / (float) rows, bright);
				spherePoint(pose, buffer, radius, cy, p0, a1, u1, j / (float) rows, bright);
				spherePoint(pose, buffer, radius, cy, p1, a1, u1, (j + 1) / (float) rows, bright);
				spherePoint(pose, buffer, radius, cy, p1, a0, u0, (j + 1) / (float) rows, bright);
			}
		}
	}

	private static void spherePoint(PoseStack.Pose pose, VertexConsumer buffer, float radius, float cy, float polar, float angle,
			float u, float v, float bright) {
		float sin = (float) Math.sin(polar);
		float nx = (float) Math.cos(angle) * sin;
		float ny = (float) Math.cos(polar);
		float nz = (float) Math.sin(angle) * sin;
		vertex(pose, buffer, nx * radius, cy + ny * radius, nz * radius, u, v, bright, nx, ny, nz);
	}

	/** 카메라 평면(XY) 사각형(양면 아님: 카메라를 향함). */
	private static void billboard(PoseStack.Pose pose, VertexConsumer buffer, float cx, float cy, float half, float bright) {
		vertex(pose, buffer, cx - half, cy - half, 0, 0, 1, bright, 0, 0, 1);
		vertex(pose, buffer, cx + half, cy - half, 0, 1, 1, bright, 0, 0, 1);
		vertex(pose, buffer, cx + half, cy + half, 0, 1, 0, bright, 0, 0, 1);
		vertex(pose, buffer, cx - half, cy + half, 0, 0, 0, bright, 0, 0, 1);
	}

	/** 카메라를 향해 눕힌 밧줄 띠(불투명 컷아웃). */
	private static void rope(PoseStack.Pose pose, VertexConsumer buffer, Vec3 start, Vec3 end, Vec3 camera) {
		Vec3 dir = end.subtract(start);
		double length = dir.length();
		if (length < 0.05) {
			return;
		}
		Vec3 mid = start.add(end).scale(0.5);
		Vec3 side = dir.cross(camera.subtract(mid));
		if (side.lengthSqr() < 1e-6) {
			return;
		}
		side = side.normalize().scale(0.06);
		float v = (float) (length * 2);
		Vec3 n = camera.subtract(mid).normalize();
		solid(pose, buffer, start.subtract(side), 0, 0, n);
		solid(pose, buffer, start.add(side), 1, 0, n);
		solid(pose, buffer, end.add(side), 1, v, n);
		solid(pose, buffer, end.subtract(side), 0, v, n);
		solid(pose, buffer, end.subtract(side), 0, v, n.scale(-1));
		solid(pose, buffer, end.add(side), 1, v, n.scale(-1));
		solid(pose, buffer, start.add(side), 1, 0, n.scale(-1));
		solid(pose, buffer, start.subtract(side), 0, 0, n.scale(-1));
	}

	private static void solid(PoseStack.Pose pose, VertexConsumer buffer, Vec3 p, float u, float v, Vec3 n) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(255, 255, 255, 255).setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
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
