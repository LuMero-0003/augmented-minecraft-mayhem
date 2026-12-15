package com.mayhem.client.item;

import com.mayhem.Mayhem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import org.joml.Vector3fc;

/**
 * 엑스칼리버 아이템 모델({@code "type": "mayhem:excalibur"}): Blender 로우폴리 메시를 그대로 그린다.
 * 메시 원점(손잡이 가운데)을 아이템 공간 가운데(0.5)에 둔다. 손·GUI 자세는 models/item/excalibur.json의 display.
 */
public record ExcaliburRenderer(ObjMesh mesh) implements NoDataSpecialModelRenderer {
	private static final Identifier MESH = Mayhem.id("meshes/excalibur.obj");
	private static final Identifier TEXTURE = Mayhem.id("textures/entity/excalibur.png");
	private static final float CENTER = 0.5F;

	public static void register() {
		Registry.register(BuiltInClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, Mayhem.id("excalibur"), Unbaked.CODEC);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
		poseStack.pushPose();
		poseStack.translate(CENTER, CENTER, CENTER);
		if (foil) {
			collector.submitCustomGeometry(poseStack, RenderTypes.entitySolidGlint(TEXTURE),
					(pose, buffer) -> this.mesh.render(pose, buffer, light, overlay));
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(TEXTURE),
				(pose, buffer) -> this.mesh.render(pose, buffer, light, overlay));
		poseStack.popPose();
	}

	@Override
	public void getExtents(Consumer<Vector3fc> output) {
		this.mesh.extents(CENTER, output);
	}

	public record Unbaked() implements NoDataSpecialModelRenderer.Unbaked {
		static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

		@Override
		public MapCodec<Unbaked> type() {
			return CODEC;
		}

		@Override
		public ExcaliburRenderer bake(SpecialModelRenderer.BakingContext context) {
			return new ExcaliburRenderer(ObjMesh.load(Minecraft.getInstance().getResourceManager(), MESH));
		}
	}
}
