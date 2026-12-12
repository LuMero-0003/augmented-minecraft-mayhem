package com.mayhem.client.combat;

import com.mayhem.combat.ThrownAxe;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * 던진 도끼: 바닐라 던진 아이템(항상 화면을 보는 평면) 대신 날아가는 방향으로 세운 도끼가 앞으로 빙글빙글 돈다.
 * 크기는 손에 든 도끼보다 크게(아이템 액자 표시 × {@link #SCALE}).
 */
public class ThrownAxeRenderer extends EntityRenderer<ThrownAxe, ThrownAxeRenderer.State> {
	private static final float SCALE = 1.4F;
	/** 1 tick에 도는 각도 */
	private static final float SPIN_PER_TICK = 50F;

	public static class State extends ThrownItemRenderState {
		float yaw;
		boolean spinning;
	}

	private final ItemModelResolver itemModelResolver;

	public ThrownAxeRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModelResolver = context.getItemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ThrownAxe entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		itemModelResolver.updateForNonLiving(state.item, entity.getItem(), ItemDisplayContext.FIXED, entity);
		state.yaw = entity.getYRot(partialTick);
		state.spinning = entity.getDeltaMovement().lengthSqr() > 1.0E-4;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.translate(0, 0.25, 0);
		// 바닐라 화살 렌더러와 같은 기준: yRot - 90 회전 뒤 진행 방향이 +X. 아이템(XY 평면)이 진행 방향·위쪽 평면에 서고
		// 진행 방향에 수직인 Z축으로 앞구르기한다
		poseStack.rotate(Axis.YP.rotationDegrees(state.yaw - 90F));
		if (state.spinning) {
			poseStack.rotate(Axis.ZP.rotationDegrees(-state.ageInTicks * SPIN_PER_TICK));
		}
		poseStack.scale(SCALE, SCALE, SCALE);
		state.item.submit(poseStack, collector, state.lightCoords, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
				state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
