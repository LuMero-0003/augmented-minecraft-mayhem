package com.mayhem.client.combat;

import com.mayhem.Mayhem;
import com.mayhem.engineer.Drone;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 드론: 아이템 모델 {@code mayhem:drone}(textures/item/drone.png)을 수평으로 눕혀 진행 방향으로 돌리고 살짝 흔든다. */
public class DroneRenderer extends EntityRenderer<Drone, DroneRenderer.State> {
	private static final float SCALE = 0.9F;

	public static class State extends ThrownItemRenderState {
		float yaw;
		float age;
	}

	private final ItemModelResolver itemModelResolver;
	/** 처음 그릴 때 만든다(TurretRenderer와 같은 이유) */
	private ItemStack model;

	public DroneRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModelResolver = context.getItemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Drone entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		if (model == null) {
			model = new ItemStack(Items.PAPER);
			model.set(DataComponents.ITEM_MODEL, Mayhem.id("drone"));
		}
		itemModelResolver.updateForNonLiving(state.item, model, ItemDisplayContext.GROUND, entity);
		state.yaw = entity.getYRot(partialTick);
		state.age = entity.tickCount + partialTick;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.translate(0, 0.15, 0);
		poseStack.rotate(Axis.YP.rotationDegrees(180F - state.yaw));
		poseStack.rotate(Axis.ZP.rotationDegrees((float) Math.sin(state.age * 0.2) * 6F));
		poseStack.rotate(Axis.XP.rotationDegrees(90F));
		poseStack.scale(SCALE, SCALE, SCALE);
		state.item.submit(poseStack, collector, state.lightCoords, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
				state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
