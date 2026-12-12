package com.mayhem.client.combat;

import com.mayhem.Mayhem;
import com.mayhem.combat.Phoenix;
import com.mayhem.combat.PhoenixEgg;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * 불사조 알: 금 간 불꽃 알. 둘레를 도는 회전체 메시에 껍질 텍스처를 입히고, 그 위에 같은 균열 모양의 빛 층(가산 혼합)을 겹친다.
 * 균열 빛은 부화가 가까워질수록(2초) 밝아지며 맥동하고, 맞으면 흔들린다. 둘레의 불씨 입자는 서버 {@link Phoenix}가 뿌린다.
 * 텍스처 생성기: {@code mod/tools/gen_phoenix_egg.py}.
 */
public class PhoenixEggRenderer extends EntityRenderer<PhoenixEgg, PhoenixEggRenderer.State> {
	private static final Identifier SHELL = Mayhem.id("textures/entity/phoenix_egg.png");
	private static final Identifier CRACKS = Mayhem.id("textures/entity/phoenix_egg_cracks.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int AROUND = 24;
	private static final int ROWS = 16;
	private static final float HEIGHT = 1.3F;
	private static final float RADIUS = 0.52F;

	public static class State extends EntityRenderState {
		float progress;
		float time;
		int hurtTime;
	}

	public PhoenixEggRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.5F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(PhoenixEgg entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.time = entity.tickCount + partialTick;
		state.progress = Math.clamp(state.time / Phoenix.HATCH_TICKS, 0F, 1F);
		state.hurtTime = entity.hurtTime;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		// 맞으면 좌우로 흔들림, 부화 직전에는 잘게 떨림
		float wobble = state.hurtTime > 0 ? Mth.sin(state.time * 2.2F) * state.hurtTime * 1.2F : 0F;
		wobble += state.progress > 0.7F ? Mth.sin(state.time * 3.1F) * (state.progress - 0.7F) * 10F : 0F;
		poseStack.rotate(Axis.ZP.rotationDegrees(wobble));
		poseStack.rotate(Axis.YP.rotationDegrees(state.time * 1.5F));
		int light = state.lightCoords;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(SHELL),
				(pose, buffer) -> egg(pose, buffer, 1F, light, 255, false));
		float pulse = 0.85F + 0.15F * Mth.sin(state.time * 0.6F);
		int glow = (int) (255 * Math.clamp((0.3F + 0.7F * state.progress) * pulse, 0F, 1F));
		collector.submitCustomGeometry(poseStack, RenderTypes.energySwirl(CRACKS, 0F, 0F),
				(pose, buffer) -> egg(pose, buffer, 1.012F, FULL_BRIGHT, glow, true));
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	/** 알 단면 반지름(t: 위 끝 0 → 아래 끝 1). 아래쪽이 더 통통하다. */
	private static float radius(float t) {
		float s = 2 * t - 1;
		return RADIUS * (float) Math.sqrt(Math.max(0, 1 - s * s)) * (1 + 0.14F * s);
	}

	private static void egg(PoseStack.Pose pose, VertexConsumer buffer, float scale, int light, int alpha, boolean additive) {
		for (int row = 0; row < ROWS; row++) {
			float t0 = (float) row / ROWS;
			float t1 = (float) (row + 1) / ROWS;
			float y0 = HEIGHT * (1 - t0) * scale;
			float y1 = HEIGHT * (1 - t1) * scale;
			float r0 = radius(t0) * scale;
			float r1 = radius(t1) * scale;
			for (int i = 0; i < AROUND; i++) {
				float a0 = (float) (i * Math.PI * 2 / AROUND);
				float a1 = (float) ((i + 1) * Math.PI * 2 / AROUND);
				float u0 = (float) i / AROUND;
				float u1 = (float) (i + 1) / AROUND;
				// 바깥에서 볼 때 반시계 순서(앞면)
				vertex(pose, buffer, a0, r0, y0, u0, t0, light, alpha, additive);
				vertex(pose, buffer, a1, r0, y0, u1, t0, light, alpha, additive);
				vertex(pose, buffer, a1, r1, y1, u1, t1, light, alpha, additive);
				vertex(pose, buffer, a0, r1, y1, u0, t1, light, alpha, additive);
			}
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float angle, float r, float y, float u, float v,
			int light, int alpha, boolean additive) {
		float cos = Mth.cos(angle);
		float sin = Mth.sin(angle);
		int c = additive ? alpha : 255;
		buffer.addVertex(pose, cos * r, y, sin * r).setColor(c, c, c, additive ? alpha : 255).setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, cos, 0.2F, sin);
	}
}
