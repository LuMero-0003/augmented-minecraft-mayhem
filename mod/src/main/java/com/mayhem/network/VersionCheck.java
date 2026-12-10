package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * 접속 시 모드 버전 확인(CLAUDE.md §5): 설정 단계에서 서버가 버전을 보내고 클라이언트가 자기 버전을 답한다.
 * MAJOR.MINOR가 다르거나 모드가 없으면(채널 미등록) 월드에 들어오기 전에 끊는다. 판정은 서버만 한다.
 */
public final class VersionCheck {
	private VersionCheck() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundConfiguration().register(VersionCheckPayload.TYPE, VersionCheckPayload.CODEC);
		PayloadTypeRegistry.serverboundConfiguration().register(VersionReplyPayload.TYPE, VersionReplyPayload.CODEC);
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
			if (ServerConfigurationNetworking.canSend(handler, VersionCheckPayload.TYPE)) {
				handler.addTask(new Task(current()));
			} else {
				Mayhem.LOGGER.info("Rejected {}: Mayhem mod missing on client", name(handler));
				handler.disconnect(Component.translatableWithFallback("mayhem.version.missing",
						"This server requires the Augmented Minecraft: Mayhem mod %s. Install it with the Mayhem launcher.",
						current()));
			}
		});
		ServerConfigurationNetworking.registerGlobalReceiver(VersionReplyPayload.TYPE, (payload, context) -> {
			var handler = context.packetListener();
			String server = current();
			if (compatible(server, payload.version())) {
				Mayhem.LOGGER.info("{} joined with Mayhem {} (server {})", name(handler), payload.version(), server);
				handler.completeTask(Task.TYPE);
			} else {
				Mayhem.LOGGER.info("Rejected {}: Mayhem {} is incompatible with server {}", name(handler),
						payload.version(), server);
				handler.disconnect(Component.translatableWithFallback("mayhem.version.mismatch",
						"Mayhem version mismatch: server %s, yours %s. Update the mod with the Mayhem launcher.",
						server, payload.version()));
			}
		});
	}

	/** 클라이언트 GameTest 전용: null이 아니면 클라이언트가 이 값을 자기 버전으로 답한다(불일치 거부 검증용). */
	public static volatile String testClientVersion;

	/** 클라이언트가 답할 버전 */
	public static String clientVersion() {
		String override = testClientVersion;
		return override != null ? override : current();
	}

	/** 이 모드의 버전(fabric.mod.json, gradle.properties의 version). */
	public static String current() {
		return FabricLoader.getInstance().getModContainer(Mayhem.MOD_ID)
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("0.0.0");
	}

	/** MAJOR.MINOR가 같으면 호환(PATCH 차이는 허용). 형식이 틀리면 비호환. */
	public static boolean compatible(String a, String b) {
		String[] x = a.split("[.+-]");
		String[] y = b.split("[.+-]");
		return x.length >= 2 && y.length >= 2 && x[0].equals(y[0]) && x[1].equals(y[1])
				&& x[0].matches("\\d+") && x[1].matches("\\d+");
	}

	private static String name(ServerConfigurationPacketListenerImpl handler) {
		return handler.getOwner().name();
	}

	private record Task(String version) implements ConfigurationTask {
		static final Type TYPE = new Type(Mayhem.id("version_check").toString());

		@Override
		public void start(Consumer<Packet<?>> sender) {
			sender.accept(ServerConfigurationNetworking.createClientboundPacket(new VersionCheckPayload(version)));
		}

		@Override
		public Type type() {
			return TYPE;
		}
	}
}
