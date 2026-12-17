package com.mayhem.client.fx;

import com.mayhem.Mayhem;
import com.mayhem.fx.SkillFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 스킬 월드 이펙트({@link SkillFx}) 렌더러. 종류(kind)마다 빛나는 띠·고리·원뿔을 그린다.
 * 가산 혼합({@link #additive}, 최대 밝기)은 색·알파 모두 밝기로, 반투명({@code entityTranslucentEmissive})은 색 그대로·알파로 흐리게.
 * 텍스처는 tools/gen_fx_textures.ps1이 만든다. 텍스처 반복(wrap)은 가정하지 않는다(u·v는 0~1 안에서만 쓴다).
 */
public class SkillFxRenderer extends EntityRenderer<SkillFx, SkillFxRenderer.State> {
	private static final Identifier SWIRL = tex("slash_swirl");
	private static final Identifier SHOCK_RING = tex("shock_ring");
	private static final Identifier GROUND_CRACK = tex("ground_crack");
	private static final Identifier DUST_WALL = tex("dust_wall");
	private static final Identifier BREATH_FLAME = tex("breath_flame");
	private static final Identifier BREATH_CORE = tex("breath_core");
	private static final Identifier GLOW = tex("fx_glow");
	private static final Identifier CRIT_STAR = tex("crit_star");
	private static final Identifier CRIT_SLASH = tex("crit_slash");
	private static final Identifier CRIT_RING = tex("crit_ring");
	private static final int FULL_BRIGHT = 0xF000F0;
	/** 회전 베기 전체 밝기(가산 혼합으로 바꾼 뒤 눈부시지 않게, 2026-12-12). */
	private static final float SPIN_BRIGHTNESS = 0.6F;
	private static final float TAU = (float) (Math.PI * 2);
	/** 드래곤 브레스 원뿔 반각(판정과 같음, Pyromancer). */
	private static final float BREATH_TAN = (float) Math.tan(Math.toRadians(30));

	/**
	 * 진짜 가산 혼합(배경을 어둡게 하지 않음). 26.4 `RenderTypes.eyes`는 반투명(TRANSLUCENT) 혼합이라 옅어질 때 배경을 가린다.
	 * 가산 혼합 엔티티 렌더 타입은 `energySwirl`(BlendFunction.ADDITIVE)뿐이다. 오프셋 0 = 텍스처 그대로.
	 */
	private static RenderType additive(Identifier texture) {
		return RenderTypes.energySwirl(texture, 0F, 0F);
	}

	private static Identifier tex(String name) {
		return Mayhem.id("textures/fx/" + name + ".png");
	}

	public static class State extends EntityRenderState {
		String kind = "";
		float radius;
		float time;
		int lifetime;
		/** 브레스: 입 위치(엔티티 렌더 위치 기준)와 시선 방향. 따라가는 대상이 없으면 false. */
		boolean hasMouth;
		Vec3 mouth = Vec3.ZERO;
		Vec3 look = new Vec3(0, 0, 1);
		/** 내 화면 1인칭에서 내 브레스: 시야를 덜 가리게 흐리게·조금 앞에서 시작. */
		boolean ownView;
		/** 따라가는 대상의 키(머리 위 아이콘 높이). */
		float ownerHeight;
		/** 따라가는 대상의 머리 중심(렌더 위치 기준, 물 감옥). */
		Vec3 head = Vec3.ZERO;
		/** 엔티티마다 다른 각도(치명타 별·불똥 방향). */
		int seed;
		/** 산데비스탄 잔상: 몸 방향(도)·팔다리 흔들림(도). 엔티티 yRot·xRot으로 온다. */
		float bodyYaw;
		float swing;
	}

	public SkillFxRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SkillFx entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.kind = entity.kind();
		state.radius = entity.radius();
		state.time = entity.tickCount + partialTick;
		state.lifetime = Math.max(1, entity.lifetime());
		state.seed = entity.getId();
		state.bodyYaw = entity.getYRot();
		state.swing = entity.getXRot();
		Entity owner = entity.followed();
		state.hasMouth = owner != null;
		if (owner != null && !"grapple".equals(state.kind)) {
			// 따라가는 이펙트는 대상의 보간 위치에 그린다: 서버 위치 동기화와 클라이언트 tick 이동이 엇갈려 떨리던 문제(2026-12-13)
			Vec3 at = owner.getPosition(partialTick);
			state.x = at.x;
			state.y = at.y;
			state.z = at.z;
		}
		if (owner != null) {
			Vec3 look = owner.getViewVector(partialTick);
			Vec3 eye = owner.getEyePosition(partialTick);
			state.look = look;
			state.ownerHeight = owner.getBbHeight();
			state.head = eye.subtract(state.x, state.y, state.z);
			if (owner.getBbHeight() < owner.getBbWidth() * 1.8F) {
				// 네발 동물은 머리가 몸통 앞에 있다
				Vec3 front = new Vec3(look.x, 0, look.z).normalize().scale(owner.getBbWidth() * 0.6);
				state.head = state.head.add(front);
			}
			state.mouth = eye.add(look.scale(0.5)).add(0, -0.2, 0).subtract(state.x, state.y, state.z);
			Minecraft minecraft = Minecraft.getInstance();
			state.ownView = owner == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
		}
	}

	@Override
	protected AABB getBoundingBoxForCulling(SkillFx entity, float partialTick) {
		float r = entity.radius() + 1.5F;
		return entity.getBoundingBox().inflate(r, Math.max(2F, r), r);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		switch (state.kind) {
			case "spin_slash" -> collector.submitCustomGeometry(poseStack, additive(SWIRL),
					(pose, buffer) -> spinSlash(state, pose, buffer));
			case "shockwave" -> {
				collector.submitCustomGeometry(poseStack, additive(GROUND_CRACK),
						(pose, buffer) -> shockCracks(state, pose, buffer));
				collector.submitCustomGeometry(poseStack, additive(SHOCK_RING),
						(pose, buffer) -> shockRing(state, pose, buffer));
				collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(DUST_WALL),
						(pose, buffer) -> shockDust(state, pose, buffer));
			}
			case "dragon_breath" -> {
				if (state.hasMouth) {
					collector.submitCustomGeometry(poseStack, additive(BREATH_FLAME),
							(pose, buffer) -> breathFlames(state, pose, buffer));
					collector.submitCustomGeometry(poseStack, additive(BREATH_CORE),
							(pose, buffer) -> breathCore(state, pose, buffer));
					collector.submitCustomGeometry(poseStack, additive(GLOW),
							(pose, buffer) -> breathGlow(state, pose, buffer));
				}
			}
			case "crit" -> {
				// 카메라를 향한 평면(XY)에 그린다. 대상 몸에 묻히지 않게 카메라 쪽으로 조금 당긴다
				poseStack.pushPose();
				Vec3 toCamera = camera.pos.subtract(state.x, state.y, state.z);
				double distance = toCamera.length();
				if (distance > 0.01) {
					Vec3 pull = toCamera.scale(Math.min(0.6, distance * 0.4) / distance);
					poseStack.translate(pull.x, pull.y, pull.z);
				}
				poseStack.rotate(camera.orientation);
				collector.submitCustomGeometry(poseStack, additive(CRIT_RING),
						(pose, buffer) -> critRing(state, pose, buffer));
				collector.submitCustomGeometry(poseStack, additive(CRIT_SLASH),
						(pose, buffer) -> critSlashes(state, pose, buffer));
				collector.submitCustomGeometry(poseStack, additive(CRIT_STAR),
						(pose, buffer) -> critStar(state, pose, buffer));
				poseStack.popPose();
			}
			default -> SkillFxExtra.submit(state, poseStack, collector, camera);
		}
		super.submit(state, poseStack, collector, camera);
	}

	// ---------------------------------------------------------------- 치명타

	private static float easeOut(float x) {
		float k = 1F - Math.clamp(x, 0F, 1F);
		return 1F - k * k * k;
	}

	/** 8갈래 별 불꽃: 0.1초 만에 터지고 수명 끝 무렵 꺼진다. 크기 = radius(대상 크기 비례). */
	private static void critStar(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float brightness = s.time < 1.5F ? 1F : Math.max(0F, 1F - (s.time - 1.5F) / (s.lifetime - 3.5F));
		if (brightness <= 0.01F) {
			return;
		}
		float size = s.radius * (0.35F + 0.75F * easeOut(s.time / 2F));
		float angle = (s.seed % 8) * 0.12F - 0.42F;
		billboard(pose, buffer, 0, 0, angle, size, size, brightness);
	}

	/** X자 베기 두 줄(빠르게 그어진 뒤 흐려짐) + 바깥으로 튀는 불똥 줄기 10개. */
	private static void critSlashes(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float t = Math.clamp(s.time / s.lifetime, 0F, 1F);
		float slash = s.time < 2F ? 1F : Math.max(0F, 1F - (s.time - 2F) / (s.lifetime - 3F));
		if (slash > 0.01F) {
			float length = s.radius * 1.25F * easeOut(s.time / 1.5F);
			float width = s.radius * 0.2F;
			float tilt = ((s.seed * 37) % 11) * 0.03F;
			billboard(pose, buffer, 0, 0, (float) Math.PI / 4 + tilt, length, width, slash);
			billboard(pose, buffer, 0, 0, -(float) Math.PI / 4 + tilt, length * 0.9F, width * 0.9F, slash * 0.9F);
		}
		float spark = (float) Math.pow(1F - t, 1.2);
		if (spark <= 0.01F) {
			return;
		}
		int sparks = 10;
		float out = s.radius * (0.3F + 1.2F * easeOut(t * 1.4F));
		for (int i = 0; i < sparks; i++) {
			float a = (float) (i * TAU / sparks + Math.floorMod(s.seed * 31 + i * 17, 13) * 0.04F);
			float r = out * (0.75F + 0.25F * Math.floorMod(s.seed + i * 7, 5) / 4F);
			float length = s.radius * 0.28F * (1F - t * 0.6F);
			billboard(pose, buffer, (float) Math.cos(a) * r, (float) Math.sin(a) * r, a, length, s.radius * 0.05F, spark);
		}
	}

	/** 빠르게 퍼지며 옅어지는 가는 고리. */
	private static void critRing(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float t = Math.clamp(s.time / s.lifetime, 0F, 1F);
		float brightness = (1F - t) * (1F - t) * 0.8F;
		if (brightness <= 0.01F) {
			return;
		}
		float r = s.radius * (0.3F + 0.95F * easeOut(t * 1.3F));
		billboard(pose, buffer, 0, 0, 0, r, r, brightness);
	}

	/** 카메라 평면(XY)의 회전된 사각형. 중심 (cx, cy), 반폭 halfU(u 방향 = angle), 반높이 halfV. */
	private static void billboard(PoseStack.Pose pose, VertexConsumer buffer, float cx, float cy, float angle, float halfU,
			float halfV, float brightness) {
		Vec3 c = new Vec3(cx, cy, 0);
		Vec3 u = new Vec3(Math.cos(angle) * halfU, Math.sin(angle) * halfU, 0);
		Vec3 v = new Vec3(-Math.sin(angle) * halfV, Math.cos(angle) * halfV, 0);
		quad(pose, buffer, c.subtract(u).subtract(v), c.add(u).subtract(v), c.add(u).add(v), c.subtract(u).add(v),
				new Vec3(0, 0, 1), brightness);
	}

	// ---------------------------------------------------------------- 회전 베기

	/**
	 * 회전 베기: 판정 반경 위 허리 높이 소용돌이(굵은 띠 + 안쪽 띠 + 바깥 가는 띠 + 조금 위 칼날 궤적).
	 * 빠르게 한 바퀴 넘게 돌며 조금 퍼지고, 후반에 사라진다.
	 */
	private static void spinSlash(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float t = Math.clamp(s.time / s.lifetime, 0F, 1F);
		float ease = 1F - (1F - t) * (1F - t);
		float fade = (t < 0.6F ? 1F : Math.max(0F, 1F - (t - 0.6F) / 0.4F)) * SPIN_BRIGHTNESS;
		float spread = 0.82F + 0.22F * ease;
		float r = s.radius * spread;
		float spin = -ease * TAU;
		float grow = Math.min(1F, 0.25F + t * 5F);
		// 허리 높이(0.75~1.2칸)에 겹쳐 그린다
		band(pose, buffer, r, 1.9F, 0.85F, spin, TAU * 0.9F * grow, fade);
		band(pose, buffer, r * 0.58F, 1.1F, 0.95F, spin * 1.25F + (float) Math.PI, TAU * 0.75F * grow, fade * 0.85F);
		band(pose, buffer, r + 1.05F, 0.35F, 0.75F, spin * 0.9F + 1.2F, TAU * 0.55F * grow, fade * 0.95F);
		band(pose, buffer, r * 0.82F, 0.75F, 1.2F, spin * 1.1F + 2.4F, TAU * 0.5F * grow, fade * 0.8F);
	}

	/**
	 * 수평 원호 띠. head = 머리 각도, arc = 길이(라디안, 머리에서 거꾸로), brightness = 전체 밝기(가산 혼합이라 어둡게 = 투명하게).
	 * 위·아래 양면을 모두 그린다.
	 */
	private static void band(PoseStack.Pose pose, VertexConsumer buffer, float radius, float width, float y, float head,
			float arc, float brightness) {
		if (brightness <= 0.01F || arc <= 0.01F) {
			return;
		}
		int segments = Math.max(16, Math.round(128 * arc / TAU));
		float inner = Math.max(0.05F, radius - width / 2);
		float outer = radius + width / 2;
		for (int i = 0; i < segments; i++) {
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float a0 = head - arc * f0;
			float a1 = head - arc * f1;
			// 머리 쪽이 가장 밝고 꼬리로 갈수록 사라진다(머리 바로 앞은 살짝 부드럽게)
			float b0 = brightness * falloff(f0);
			float b1 = brightness * falloff(f1);
			flatQuad(pose, buffer, a0, a1, inner, outer, y, f0, f1, b0, b1, true);
		}
	}

	private static float falloff(float f) {
		float tail = (1F - f) * (1F - f);
		float tip = Math.min(1F, f * 12F + 0.35F);
		return tail * tip;
	}

	// ---------------------------------------------------------------- 충격파

	/** 충격파 링이 최대 반경까지 퍼지는 시간(tick)과 머무는 시간. 나머지는 사라진다. */
	private static final float SHOCK_EXPAND = 5F;
	private static final float SHOCK_HOLD = 6F;

	private static float shockRadius(State s) {
		float e = Math.min(1F, s.time / SHOCK_EXPAND);
		return s.radius * (1F - (1F - e) * (1F - e) * (1F - e));
	}

	/** 바닥을 따라 퍼지는 링: 앞쪽 테두리가 밝고 안쪽으로 흐려진다. 0.25초 만에 판정 반경, 0.3초 머문 뒤 사라짐. */
	private static void shockRing(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float fadeStart = SHOCK_EXPAND + SHOCK_HOLD;
		float fade = s.time < fadeStart ? 1F : Math.max(0F, 1F - (s.time - fadeStart) / 7F);
		if (fade <= 0.01F) {
			return;
		}
		float r = shockRadius(s);
		float width = 1.6F;
		float inner = Math.max(0F, r - width * 0.88F);
		float outer = r + width * 0.12F;
		int segments = 128;
		for (int i = 0; i < segments; i++) {
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			flatQuad(pose, buffer, f0 * TAU, f1 * TAU, inner, outer, 0.08F, f0, f1, fade * 0.7F, fade * 0.7F, true);
			// 링 안쪽을 채우는 옅은 물결(가운데 0 → 링 쪽 밝게, 텍스처 꼬리 구간만 쓴다): 링 안이 비어 보이지 않게
			float a0 = f0 * TAU;
			float a1 = f1 * TAU;
			float fill = fade * 0.22F;
			for (int j = 0; j < 4; j++) {
				float r0 = inner * j / 4;
				float r1 = inner * (j + 1) / 4;
				float v0 = 0.78F * j / 4;
				float v1 = 0.78F * (j + 1) / 4;
				fillVertex(pose, buffer, a0, r0, 0.06F, f0, v0, fill);
				fillVertex(pose, buffer, a1, r0, 0.06F, f1, v0, fill);
				fillVertex(pose, buffer, a1, r1, 0.06F, f1, v1, fill);
				fillVertex(pose, buffer, a0, r1, 0.06F, f0, v1, fill);
			}
		}
	}

	private static void fillVertex(PoseStack.Pose pose, VertexConsumer buffer, float angle, float radius, float y, float u,
			float v, float brightness) {
		vertex(pose, buffer, (float) Math.cos(angle) * radius, y, (float) Math.sin(angle) * radius, u, v, brightness, 0, 1, 0,
				true);
	}

	/**
	 * 바닥 균열: 링이 지나간 자리(반경 r 안)에만 드러나는 방사형 금. 틈의 주황빛이 약 1초에 걸쳐 꺼진다.
	 * 원판을 극좌표 격자로 그리고 uv는 평면 좌표에서 계산해 텍스처를 그대로 깐다.
	 */
	private static void shockCracks(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float glow = 0.65F * (s.time < 2F ? s.time / 2F : (float) Math.pow(Math.max(0F, 1F - (s.time - 2F) / (s.lifetime - 2F)), 1.3));
		if (glow <= 0.01F) {
			return;
		}
		float r = shockRadius(s);
		float full = s.radius;
		int around = 96;
		int rings = 12;
		for (int i = 0; i < around; i++) {
			float a0 = TAU * i / around;
			float a1 = TAU * (i + 1) / around;
			for (int j = 0; j < rings; j++) {
				float r0 = r * j / rings;
				float r1 = r * (j + 1) / rings;
				crackVertex(pose, buffer, a0, r0, full, glow);
				crackVertex(pose, buffer, a1, r0, full, glow);
				crackVertex(pose, buffer, a1, r1, full, glow);
				crackVertex(pose, buffer, a0, r1, full, glow);
			}
		}
	}

	private static void crackVertex(PoseStack.Pose pose, VertexConsumer buffer, float angle, float radius, float full,
			float brightness) {
		float x = (float) Math.cos(angle) * radius;
		float z = (float) Math.sin(angle) * radius;
		vertex(pose, buffer, x, 0.04F, z, 0.5F + x / full * 0.5F, 0.5F + z / full * 0.5F, brightness, 0, 1, 0, true);
	}

	/** 링 테두리를 따라 솟았다 흩어지는 낮은 먼지 벽(반투명). */
	private static void shockDust(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		float rise = Math.min(1F, s.time / 6F);
		float fade = s.time < 6F ? 1F : Math.max(0F, 1F - (s.time - 6F) / 14F);
		if (fade <= 0.01F) {
			return;
		}
		float r = shockRadius(s) * 0.97F;
		float height = 1.8F * (1F - (1F - rise) * (1F - rise));
		int segments = 96;
		for (int i = 0; i < segments; i++) {
			float f0 = i / (float) segments;
			float f1 = (i + 1) / (float) segments;
			float c0 = (float) Math.cos(f0 * TAU);
			float s0 = (float) Math.sin(f0 * TAU);
			float c1 = (float) Math.cos(f1 * TAU);
			float s1 = (float) Math.sin(f1 * TAU);
			// 바깥면
			vertex(pose, buffer, c0 * r, 0, s0 * r, f0, 1, fade, c0, 0, s0, false);
			vertex(pose, buffer, c1 * r, 0, s1 * r, f1, 1, fade, c1, 0, s1, false);
			vertex(pose, buffer, c1 * r, height, s1 * r, f1, 0, fade, c1, 0, s1, false);
			vertex(pose, buffer, c0 * r, height, s0 * r, f0, 0, fade, c0, 0, s0, false);
			// 안쪽면
			vertex(pose, buffer, c0 * r, height, s0 * r, f0, 0, fade, -c0, 0, -s0, false);
			vertex(pose, buffer, c1 * r, height, s1 * r, f1, 0, fade, -c1, 0, -s1, false);
			vertex(pose, buffer, c1 * r, 0, s1 * r, f1, 1, fade, -c1, 0, -s1, false);
			vertex(pose, buffer, c0 * r, 0, s0 * r, f0, 1, fade, -c0, 0, -s0, false);
		}
	}

	// ---------------------------------------------------------------- 드래곤 브레스

	/** 브레스 공통 진행: 앞으로 뻗는 길이 비율, 입에서 떨어지는 시작 거리, 전체 밝기. */
	private record BreathPhase(float length, float start, float fade) {
	}

	private static BreathPhase breathPhase(State s) {
		float length = s.radius * Math.min(1F, s.time / 4F);
		float tail = s.lifetime - s.time;
		// 끝날 때: 입에서 떨어져 앞으로 날아가며 사라진다
		float start = s.radius * Math.clamp(1F - tail / 6F, 0F, 1F);
		float fade = Math.clamp(tail / 6F, 0F, 1F) * (s.ownView ? 0.45F : 1F);
		if (s.ownView) {
			start = Math.max(start, 1.2F);
		}
		return new BreathPhase(length, start, fade);
	}

	/**
	 * 바깥 원뿔(판정과 같은 8칸·반각 30°): 불꽃 덩어리 여러 개가 입에서 앞으로 계속 흘러간다. 덩어리마다 텍스처 전체를 쓰므로
	 * 텍스처 반복 없이 흐름을 만든다. 덩어리는 서로 다른 각도로 돌아 있어 무늬가 겹쳐 보이지 않는다.
	 */
	private static void breathFlames(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		BreathPhase phase = breathPhase(s);
		if (phase.fade() <= 0.01F) {
			return;
		}
		Vec3 axis = s.look.normalize();
		Vec3[] basis = basis(axis);
		// 원뿔 전체를 덮는 바깥 껍질(천천히 돈다): 덩어리 사이 빈 곳을 메운다
		float shellFrom = Math.max(phase.start(), 0.15F);
		if (phase.length() - shellFrom > 0.05F) {
			cone(pose, buffer, s.mouth, axis, basis, shellFrom, phase.length(), 0, s.radius, s.time * -0.08F, 32, 10,
					d -> Math.max(0.12F, d * BREATH_TAN * 0.95F), 0.12F * phase.fade());
		}
		int puffs = 8;
		float period = 12F;
		float span = s.radius * 0.3F;
		for (int k = 0; k < puffs; k++) {
			float progress = (s.time / period + k / (float) puffs) % 1F;
			float center = progress * s.radius * 1.15F;
			float from = Math.max(Math.max(phase.start(), center - span), 0.15F);
			float to = Math.min(phase.length(), center + span);
			if (to - from < 0.05F) {
				continue;
			}
			float brightness = (float) Math.pow(Math.sin(Math.PI * progress), 0.7) * 0.28F * phase.fade();
			float spin = k * 2.39996F;
			float widen = 0.85F + 0.15F * progress;
			cone(pose, buffer, s.mouth, axis, basis, from, to, center - span, center + span, spin, 28, 6,
					d -> Math.max(0.12F, d * BREATH_TAN * widen), brightness);
		}
	}

	/** 안쪽 심지: 더 가늘고 밝은 원뿔, 입 근처일수록 진하다(입 근처 밀도 보충). */
	private static void breathCore(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		BreathPhase phase = breathPhase(s);
		float end = Math.min(phase.length(), s.radius * 0.65F);
		float from = Math.max(phase.start(), 0.1F);
		if (phase.fade() <= 0.01F || end - from < 0.05F) {
			return;
		}
		Vec3 axis = s.look.normalize();
		cone(pose, buffer, s.mouth, axis, basis(axis), from, end, 0, s.radius * 0.65F, s.time * 0.15F, 20, 10,
				d -> 0.1F + d * 0.18F, 0.45F * phase.fade());
	}

	/** 입 앞 둥근 빛: 세 방향으로 교차한 사각형이라 어느 쪽에서 봐도 공처럼 보인다. 입에서 떨어지면 꺼진다. */
	private static void breathGlow(State s, PoseStack.Pose pose, VertexConsumer buffer) {
		BreathPhase phase = breathPhase(s);
		if (phase.fade() <= 0.01F || phase.start() > 0.3F || s.ownView) {
			return;
		}
		float brightness = (0.45F + 0.15F * (float) Math.sin(s.time * 1.7F)) * phase.fade();
		float size = 0.45F;
		Vec3 axis = s.look.normalize();
		Vec3[] b = basis(axis);
		Vec3 c = s.mouth.add(axis.scale(0.15));
		Vec3[][] planes = { { b[0], b[1] }, { axis, b[1] }, { axis, b[0] } };
		for (Vec3[] plane : planes) {
			Vec3 p = plane[0].scale(size);
			Vec3 q = plane[1].scale(size);
			Vec3 n = p.cross(q).normalize();
			quad(pose, buffer, c.subtract(p).subtract(q), c.add(p).subtract(q), c.add(p).add(q), c.subtract(p).add(q), n,
					brightness);
		}
	}

	private interface RadiusAt {
		float at(float distance);
	}

	/**
	 * 축(axis)을 따라 거리 from~to 구간의 원뿔 껍질. v는 [vFrom, vTo] 구간에서의 위치(0~1), u는 둘레(0~1).
	 * 안팎 양면을 그린다.
	 */
	private static void cone(PoseStack.Pose pose, VertexConsumer buffer, Vec3 origin, Vec3 axis, Vec3[] basis, float from,
			float to, float vFrom, float vTo, float spin, int around, int along, RadiusAt radiusAt, float brightness) {
		float vSpan = Math.max(0.001F, vTo - vFrom);
		for (int j = 0; j < along; j++) {
			float d0 = from + (to - from) * j / along;
			float d1 = from + (to - from) * (j + 1) / along;
			float v0 = Math.clamp((d0 - vFrom) / vSpan, 0F, 1F);
			float v1 = Math.clamp((d1 - vFrom) / vSpan, 0F, 1F);
			float r0 = radiusAt.at(d0);
			float r1 = radiusAt.at(d1);
			for (int i = 0; i < around; i++) {
				float u0 = i / (float) around;
				float u1 = (i + 1) / (float) around;
				Vec3 n0 = ring(basis, spin + u0 * TAU);
				Vec3 n1 = ring(basis, spin + u1 * TAU);
				Vec3 a = origin.add(axis.scale(d0)).add(n0.scale(r0));
				Vec3 b = origin.add(axis.scale(d0)).add(n1.scale(r0));
				Vec3 c = origin.add(axis.scale(d1)).add(n1.scale(r1));
				Vec3 d = origin.add(axis.scale(d1)).add(n0.scale(r1));
				Vec3 n = n0.add(n1).normalize();
				vertex(pose, buffer, a, u0, v0, brightness, n);
				vertex(pose, buffer, b, u1, v0, brightness, n);
				vertex(pose, buffer, c, u1, v1, brightness, n);
				vertex(pose, buffer, d, u0, v1, brightness, n);
				Vec3 in = n.scale(-1);
				vertex(pose, buffer, d, u0, v1, brightness, in);
				vertex(pose, buffer, c, u1, v1, brightness, in);
				vertex(pose, buffer, b, u1, v0, brightness, in);
				vertex(pose, buffer, a, u0, v0, brightness, in);
			}
		}
	}

	/** 축에 수직인 두 단위 벡터. */
	private static Vec3[] basis(Vec3 axis) {
		Vec3 helper = Math.abs(axis.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 side = axis.cross(helper).normalize();
		Vec3 up = side.cross(axis).normalize();
		return new Vec3[] { side, up };
	}

	private static Vec3 ring(Vec3[] basis, float angle) {
		return basis[0].scale(Math.cos(angle)).add(basis[1].scale(Math.sin(angle)));
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 n,
			float brightness) {
		vertex(pose, buffer, a, 0, 0, brightness, n);
		vertex(pose, buffer, b, 1, 0, brightness, n);
		vertex(pose, buffer, c, 1, 1, brightness, n);
		vertex(pose, buffer, d, 0, 1, brightness, n);
		Vec3 back = n.scale(-1);
		vertex(pose, buffer, d, 0, 1, brightness, back);
		vertex(pose, buffer, c, 1, 1, brightness, back);
		vertex(pose, buffer, b, 1, 0, brightness, back);
		vertex(pose, buffer, a, 0, 0, brightness, back);
	}

	// ---------------------------------------------------------------- 공용

	/** 수평 고리 조각(각도 a0~a1, 반경 inner~outer). u = 둘레 위치, v = 0 안쪽 → 1 바깥. 위·아래 양면. */
	private static void flatQuad(PoseStack.Pose pose, VertexConsumer buffer, float a0, float a1, float inner, float outer,
			float y, float u0, float u1, float b0, float b1, boolean additive) {
		float c0 = (float) Math.cos(a0);
		float s0 = (float) Math.sin(a0);
		float c1 = (float) Math.cos(a1);
		float s1 = (float) Math.sin(a1);
		vertex(pose, buffer, c0 * inner, y, s0 * inner, u0, 0, b0, 0, 1, 0, additive);
		vertex(pose, buffer, c1 * inner, y, s1 * inner, u1, 0, b1, 0, 1, 0, additive);
		vertex(pose, buffer, c1 * outer, y, s1 * outer, u1, 1, b1, 0, 1, 0, additive);
		vertex(pose, buffer, c0 * outer, y, s0 * outer, u0, 1, b0, 0, 1, 0, additive);
		vertex(pose, buffer, c0 * outer, y, s0 * outer, u0, 1, b0, 0, -1, 0, additive);
		vertex(pose, buffer, c1 * outer, y, s1 * outer, u1, 1, b1, 0, -1, 0, additive);
		vertex(pose, buffer, c1 * inner, y, s1 * inner, u1, 0, b1, 0, -1, 0, additive);
		vertex(pose, buffer, c0 * inner, y, s0 * inner, u0, 0, b0, 0, -1, 0, additive);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Vec3 p, float u, float v, float brightness,
			Vec3 n) {
		vertex(pose, buffer, (float) p.x, (float) p.y, (float) p.z, u, v, brightness, (float) n.x, (float) n.y, (float) n.z,
				true);
	}

	/**
	 * additive: 가산 혼합 = 어둡게가 곧 투명하게라 색·알파 모두 밝기(텍스처도 세기를 미리 곱해 둠).
	 * 아니면 반투명: 색은 텍스처 그대로, 밝기는 알파로.
	 */
	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v,
			float brightness, float nx, float ny, float nz, boolean additive) {
		int a = Math.clamp(Math.round(brightness * 255F), 0, 255);
		int c = additive ? a : 255;
		buffer.addVertex(pose, x, y, z).setColor(c, c, c, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
	}
}
