#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 타격 연출(치명타·가시·낙뢰): 가장자리로 갈수록 색수차와 안쪽으로 당기는 왜곡, Spikes개 방사형 줄무늬 틴트.
// 밝기를 올리지 않고 색만 입힌다(번쩍임 없음). Progress 0→1로 빠르게 사라진다.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform ImpactBurstConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
    float Spikes;
};

layout(location = 0) out vec4 fragColor;

void main() {
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);
    float t = clamp(Progress, 0.0, 1.0);
    float amount = (1.0 - t) * (1.0 - t) * Strength;

    float edge = smoothstep(0.2, 0.85, dist);
    float angle = atan(p.y, p.x);
    float rays = Spikes > 0.5 ? pow(abs(sin(angle * Spikes * 0.5 + 1.3)), 6.0) : 1.0;

    vec2 center = texCoord - vec2(0.5);
    vec2 pull = center * 0.035 * amount * edge;
    vec2 chroma = center * 0.02 * amount * edge;
    vec3 color;
    color.r = texture(InSampler, texCoord - pull + chroma).r;
    color.g = texture(InSampler, texCoord - pull).g;
    color.b = texture(InSampler, texCoord - pull - chroma).b;

    float tint = clamp(edge * amount * (0.3 + 0.7 * rays), 0.0, 1.0);
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, TintColor * (0.25 + luma), tint * 0.75);
    color *= 1.0 - 0.2 * tint;
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
