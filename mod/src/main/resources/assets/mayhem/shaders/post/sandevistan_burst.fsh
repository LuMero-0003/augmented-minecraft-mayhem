#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 산데비스탄 시작·종료 순간: 가운데서 퍼지는 청록 굴절 물결 + 짧은 줌 펀치 + 강한 색수차가 Progress(0→1) 동안 잦아든다.
// 밝기를 더하지 않으므로 번쩍임 없음.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SandevistanBurstConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
    // 1이면 끝날 때 청록이 함께 빠진다(종료), 0이면 지속 연출로 이어진다(시작)
    float Fade;
};

layout(location = 0) out vec4 fragColor;

void main() {
    float t = clamp(Progress, 0.0, 1.0);
    float k = Strength * (1.0 - t) * (1.0 - t);
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 fromCenter = texCoord - vec2(0.5);
    vec2 p = fromCenter * vec2(aspect, 1.0);
    float dist = length(p);

    // 퍼지는 물결 고리(반경 0 → 1.2)
    float front = t * 1.2;
    float wave = exp(-pow((dist - front) / 0.08, 2.0));
    vec2 dir = dist > 0.0001 ? fromCenter / dist : vec2(0.0);
    // 줌 펀치: 처음엔 가운데로 당겨졌다 풀린다
    vec2 uv = texCoord - fromCenter * 0.06 * k + dir * wave * 0.025 * k;
    float ab = (0.006 + wave * 0.02) * k;
    vec3 scene = vec3(texture(InSampler, uv - dir * ab).r, texture(InSampler, uv).g, texture(InSampler, uv + dir * ab).b);

    float luma = dot(scene, vec3(0.299, 0.587, 0.114));
    vec3 tinted = mix(scene, TintColor * (0.25 + luma * 1.1), clamp((0.38 + wave * 0.3) * min(1.0, Strength) * mix(1.0, 1.0 - t, Fade), 0.0, 1.0));
    fragColor = vec4(clamp(tinted, 0.0, 1.0), 1.0);
}
