package com.mayhem.client.combat;

import com.mayhem.engineer.Turret;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 휴대용 포탑: 발사기 블록(아이템 모델)을 바닥에 세워 대상 쪽으로 돌린다(서버가 yRot을 보냄). 전용 모델은 추후. */
public class TurretRenderer extends EntityRenderer<Turret, TurretRenderer.State> {
	private static final float SCALE = 1.8F;

	public static class State extends ThrownItemRenderState {
		float yaw;
	}

	private final ItemModelResolver itemModelResolver;
	/** 처음 그릴 때 만든다. 렌더러는 리소스 로드 중(아이템 컴포넌트 바인딩 전)에 만들어지므로 그때 ItemStack을 만들면 로드가 실패한다. */
	private ItemStack dispenser;

	public TurretRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModelResolver = context.getItemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Turret entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		if (dispenser == null) {
			dispenser = new ItemStack(Items.DISPENSER);
		}
		itemModelResolver.updateForNonLiving(state.item, dispenser, ItemDisplayContext.FIXED, entity);
		state.yaw = entity.getYRot(partialTick);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.translate(0, 0.45, 0);
		poseStack.rotate(Axis.YP.rotationDegrees(180F - state.yaw));
		poseStack.scale(SCALE, SCALE, SCALE);
		state.item.submit(poseStack, collector, state.lightCoords, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
				state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}