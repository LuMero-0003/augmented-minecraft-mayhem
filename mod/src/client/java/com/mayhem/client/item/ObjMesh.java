package com.mayhem.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Wavefront OBJ 메시(v·vt·vn·f만 읽음, 면은 삼각형·사각형, 꼭짓점은 v/vt/vn). 바닐라 아이템 모델은 상자만 조합할 수 있어
 * Blender로 만든 모델을 그대로 그릴 때 쓴다. 삼각형은 마지막 꼭짓점을 겹쳐 사각형으로 보낸다.
 */
public final class ObjMesh {
	/** 꼭짓점마다 x y z u v nx ny nz, 면마다 4개 */
	private static final int STRIDE = 8;
	private final float[] data;

	private ObjMesh(float[] data) {
		this.data = data;
	}

	public static ObjMesh load(ResourceManager resources, Identifier id) {
		try (BufferedReader reader = resources.openAsReader(id)) {
			return parse(reader);
		} catch (IOException | RuntimeException e) {
			throw new IllegalStateException("Cannot load mesh " + id, e);
		}
	}

	private static ObjMesh parse(BufferedReader reader) throws IOException {
		List<float[]> positions = new ArrayList<>();
		List<float[]> uvs = new ArrayList<>();
		List<float[]> normals = new ArrayList<>();
		List<float[]> corners = new ArrayList<>();
		for (String line = reader.readLine(); line != null; line = reader.readLine()) {
			String[] p = line.trim().split("\\s+");
			switch (p[0]) {
				case "v" -> positions.add(floats(p, 3));
				case "vt" -> uvs.add(floats(p, 2));
				case "vn" -> normals.add(floats(p, 3));
				case "f" -> {
					if (p.length != 4 && p.length != 5) {
						throw new IOException("Only triangles and quads are supported: " + line);
					}
					for (int i = 0; i < 4; i++) {
						String[] index = p[Math.min(i + 1, p.length - 1)].split("/");
						float[] v = positions.get(Integer.parseInt(index[0]) - 1);
						float[] t = uvs.get(Integer.parseInt(index[1]) - 1);
						float[] n = normals.get(Integer.parseInt(index[2]) - 1);
						// OBJ는 v = 0이 아래, 게임 텍스처는 위
						corners.add(new float[] {v[0], v[1], v[2], t[0], 1 - t[1], n[0], n[1], n[2]});
					}
				}
				default -> {
				}
			}
		}
		float[] data = new float[corners.size() * STRIDE];
		for (int i = 0; i < corners.size(); i++) {
			System.arraycopy(corners.get(i), 0, data, i * STRIDE, STRIDE);
		}
		return new ObjMesh(data);
	}

	private static float[] floats(String[] parts, int count) {
		float[] values = new float[count];
		for (int i = 0; i < count; i++) {
			values[i] = Float.parseFloat(parts[i + 1]);
		}
		return values;
	}

	public int faces() {
		return this.data.length / STRIDE / 4;
	}

	public void render(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay) {
		float[] d = this.data;
		for (int i = 0; i < d.length; i += STRIDE) {
			buffer.addVertex(pose, d[i], d[i + 1], d[i + 2]).setColor(255, 255, 255, 255).setUv(d[i + 3], d[i + 4])
					.setOverlay(overlay).setLight(light).setNormal(pose, d[i + 5], d[i + 6], d[i + 7]);
		}
	}

	/** 꼭짓점 위치를 offset만큼 옮겨 넘긴다(아이템 크기 계산용). */
	public void extents(float offset, Consumer<Vector3fc> output) {
		for (int i = 0; i < this.data.length; i += STRIDE) {
			output.accept(new Vector3f(this.data[i] + offset, this.data[i + 1] + offset, this.data[i + 2] + offset));
		}
	}
}
