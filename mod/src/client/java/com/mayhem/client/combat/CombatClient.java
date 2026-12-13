package com.mayhem.client.combat;

import com.mayhem.combat.AxeThrow;
import com.mayhem.network.AirSweepPayload;
import com.mayhem.race.Races;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.phys.HitResult;

/**
 * 전투·종족 클라이언트 처리.
 * <ul>
 * <li>던진 도끼({@code mayhem:thrown_axe}) 렌더러: 회전하며 날아가는 {@link ThrownAxeRenderer}.</li>
 * <li>검객 4단계 공중 베기: 검을 들고 허공(블록·엔티티 아님)을 휘두르면 C2S {@code mayhem:air_sweep}(서버가 속성·충전 검사).
 * {@code mixin/MinecraftAttackMixin}이 {@link #onMissSwing}를 부른다.</li>
 * <li>골렘의 신체: 로컬 플레이어가 물에서 가라앉는다({@link Races#sink}).</li>
 * </ul>
 */
public final class CombatClient {
	private CombatClient() {
	}

	public static void init() {
		ResourceKey<EntityRendererProvider<?>> key = ResourceKey.create(
				net.minecraft.client.core.registries.ClientRegistries.ENTITY_RENDERER, AxeThrow.KEY.identifier());
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, key,
				(EntityRendererProvider<com.mayhem.combat.ThrownAxe>) ThrownAxeRenderer::new);
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, ResourceKey.create(
				net.minecraft.client.core.registries.ClientRegistries.ENTITY_RENDERER, com.mayhem.engineer.Turret.KEY.identifier()),
				(EntityRendererProvider<com.mayhem.engineer.Turret>) TurretRenderer::new);
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, ResourceKey.create(
				net.minecraft.client.core.registries.ClientRegistries.ENTITY_RENDERER, com.mayhem.engineer.Drone.KEY.identifier()),
				(EntityRendererProvider<com.mayhem.engineer.Drone>) DroneRenderer::new);
		// 스킬 월드 이펙트
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, ResourceKey.create(
				net.minecraft.client.core.registries.ClientRegistries.ENTITY_RENDERER, com.mayhem.fx.SkillFx.KEY.identifier()),
				(EntityRendererProvider<com.mayhem.fx.SkillFx>) com.mayhem.client.fx.SkillFxRenderer::new);
		// 불사조 알: 금 간 불꽃 알 전용 렌더러(서버 개체는 MagmaCube 상속 그대로)
		ResourceKey<EntityRendererProvider<?>> egg = ResourceKey.create(
				net.minecraft.client.core.registries.ClientRegistries.ENTITY_RENDERER, com.mayhem.combat.Phoenix.KEY.identifier());
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, egg,
				(EntityRendererProvider<com.mayhem.combat.PhoenixEgg>) PhoenixEggRenderer::new);
	}

	public static void tick(Minecraft client) {
		if (client.player != null && !client.isPaused()) {
			Races.sink(client.player);
		}
	}

	/** 붐박스를 든 채 웅크리고 좌클릭하면 C2S 이전 음반. @return 처리했으면 true(바닐라 공격 취소) */
	public static boolean onBoomboxClick(Minecraft client) {
		if (client.player == null || !client.player.isShiftKeyDown()
				|| !client.player.getMainHandItem().is(com.mayhem.item.ModItems.BOOMBOX)
				|| !ClientPlayNetworking.canSend(com.mayhem.music.BoomboxPayload.TYPE)) {
			return false;
		}
		ClientPlayNetworking.send(com.mayhem.music.BoomboxPayload.INSTANCE);
		client.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	public static void onMissSwing(Minecraft client) {
		if (client.player == null || client.hitResult == null || client.hitResult.getType() != HitResult.Type.MISS) {
			return;
		}
		if (client.player.getMainHandItem().is(ItemTags.SWORDS) && client.player.getAttackStrengthScale(0.5F) >= 0.9F
				&& ClientPlayNetworking.canSend(AirSweepPayload.TYPE)) {
			ClientPlayNetworking.send(AirSweepPayload.INSTANCE);
		}
	}

}
