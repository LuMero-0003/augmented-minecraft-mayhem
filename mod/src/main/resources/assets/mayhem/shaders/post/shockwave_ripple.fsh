#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 충격파 연출: 중앙에서 퍼지는 굴절 고리(화면 왜곡) + 약한 색수차 + 고리 주변 어둡게. 밝기 증가 없음.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform ShockwaveConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
};

layout(location = 0) out vec4 fragColor;

void main() {
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);
    float t = clamp(Progress, 0.0, 1.0);
    float radius = (1.0 - pow(1.0 - t, 2.5)) * 1.25;
    float fade = 1.0 - t;

    float d = dist - radius;
    float ring = exp(-pow(d / 0.07, 2.0)) * fade;
    vec2 dir = dist > 0.0001 ? p / dist : vec2(0.0);
    vec2 offset = dir * ring * 0.045 * Strength / vec2(aspect, 1.0);

    float chroma = 0.006 * ring * Strength;
    vec3 color;
    color.r = texture(InSampler, texCoord - offset + dir * chroma).r;
    color.g = texture(InSampler, texCoord - offset).g;
    color.b = texture(InSampler, texCoord - offset - dir * chroma).b;

    // 고리 뒤쪽(지나간 자리)은 잠깐 먼지 색으로 탁하게
    float wake = smoothstep(0.0, -0.25, d) * fade * 0.25 * Strength;
    color = mix(color, TintColor * dot(color, vec3(0.33)), wake);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
