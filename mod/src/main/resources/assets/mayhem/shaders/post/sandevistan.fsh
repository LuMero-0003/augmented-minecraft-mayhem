#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 산데비스탄 지속 연출(사이버펑크 2077 산데비스탄 느낌): 화면 전체를 연한 청록으로 물들이고,
// 가장자리로 갈수록 바깥으로 늘어나는 가속 흐림 + 색수차 + 바깥으로 흘러가는 속도선. 번쩍임 없음.
// Intensity(0~1)는 키프레임 JSON으로, 흐름은 GameTime으로 움직인다.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SandevistanConfig {
    vec3 TintColor;
    float Strength;
    float Intensity;
    float PulseSpeed;
};

layout(location = 0) out vec4 fragColor;

float hash(float n) {
    return fract(sin(n) * 43758.5453);
}

void main() {
    float k = clamp(Intensity * Strength, 0.0, 1.0);
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 fromCenter = texCoord - vec2(0.5);
    vec2 p = fromCenter * vec2(aspect, 1.0);
    float dist = length(p);
    float ticks = GameTime * 24000.0;

    // 가속 흐림: 가운데는 선명, 가장자리일수록 바깥 방향으로 길게 끌린다(줌 블러)
    float reach = 0.09 * k * smoothstep(0.12, 0.75, dist);
    vec3 sum = vec3(0.0);
    const int STEPS = 12;
    for (int i = 0; i < STEPS; i++) {
        float s = float(i) / float(STEPS - 1) * reach;
        vec2 uv = texCoord - fromCenter * s;
        // 색수차: 빨강은 안쪽, 파랑은 바깥쪽에서 가져온다
        float ab = 0.012 * k * smoothstep(0.2, 0.8, dist);
        sum += vec3(texture(InSampler, uv - fromCenter * ab).r, texture(InSampler, uv).g, texture(InSampler, uv + fromCenter * ab).b);
    }
    vec3 scene = sum / float(STEPS);

    // 연한 청록 물들임: 밝기는 유지하고 색만 청록 쪽으로
    float luma = dot(scene, vec3(0.299, 0.587, 0.114));
    vec3 tinted = mix(scene, TintColor * (0.25 + luma * 1.1), 0.38 * k);

    // 바깥으로 흘러가는 속도선(각도별 가는 선, 반경 방향으로 이동)
    float angle = atan(p.y, p.x);
    float lane = floor(angle * 70.0);
    float speed = 1.2 + hash(lane) * 1.6;
    float phase = fract(dist * 1.6 - ticks * 0.06 * speed * PulseSpeed + hash(lane + 3.1));
    float streak = step(0.72, hash(lane * 1.7)) * smoothstep(0.0, 0.25, phase) * (1.0 - smoothstep(0.25, 0.5, phase));
    streak *= smoothstep(0.22, 0.75, dist);
    tinted += TintColor * streak * k * 0.35;

    // 가장자리 청록 비네트
    float edge = smoothstep(0.45, 1.0, dist);
    tinted = mix(tinted, TintColor * 0.35, edge * k * 0.35);
    fragColor = vec4(clamp(tinted, 0.0, 1.0), 1.0);
}
