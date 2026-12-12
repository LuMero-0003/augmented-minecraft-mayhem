#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 순간이동 연출: 화면이 가운데로 빨려 들어갔다 풀리는 방사형 흐림 + 가장자리 색수차·보랏빛. 번쩍임 없음(밝기를 올리지 않는다).
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform WarpTunnelConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
};

layout(location = 0) out vec4 fragColor;

void main() {
    float t = clamp(Progress, 0.0, 1.0);
    // 도착 직후 가장 세고 빠르게 풀린다
    float amount = pow(1.0 - t, 1.8) * Strength;
    vec2 center = vec2(0.5);
    vec2 toCenter = center - texCoord;
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    float dist = length(toCenter * vec2(aspect, 1.0));
    float edge = smoothstep(0.15, 0.85, dist);

    // 가운데 방향으로 여러 번 샘플(가장자리일수록 길게 끌림)
    vec2 stepUv = toCenter * 0.022 * amount * edge;
    vec3 sum = vec3(0.0);
    float weight = 0.0;
    for (int i = 0; i < 10; i++) {
        float w = 1.0 - float(i) / 10.0;
        vec2 uv = texCoord + stepUv * float(i);
        float chroma = 0.004 * amount * edge * float(i) / 10.0;
        vec2 dir = normalize(toCenter + vec2(1e-5));
        sum.r += texture(InSampler, uv + dir * chroma).r * w;
        sum.g += texture(InSampler, uv).g * w;
        sum.b += texture(InSampler, uv - dir * chroma).b * w;
        weight += w;
    }
    vec3 color = sum / weight;

    // 가장자리를 보랏빛으로 물들이되 밝기는 원래 이하로
    float tint = edge * amount * 0.55;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, TintColor * luma * 1.2, tint);
    color *= 1.0 - edge * amount * 0.25;
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
