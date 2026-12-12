#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 그림자 밟기 연출: 가장자리에서 연기 같은 어둠이 덮쳤다 걷히고, 그동안 화면 색이 빠진다. 번쩍임 없음.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform ShadowVeilConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
};

layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

void main() {
    float t = clamp(Progress, 0.0, 1.0);
    // 처음에 가장 짙고(이동 순간) 걷힌다
    float veil = pow(1.0 - t, 1.4) * Strength;
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);
    float angle = atan(p.y, p.x);

    // 연기 가장자리: 각도·거리 노이즈로 일렁이는 경계, 시간이 지날수록 바깥으로 물러난다
    float smoke = noise(vec2(angle * 3.0, dist * 6.0 - t * 4.0)) * 0.6 + noise(vec2(angle * 7.0 + 3.0, dist * 12.0 + t * 3.0)) * 0.4;
    float boundary = mix(0.25, 1.05, t) + (smoke - 0.5) * 0.35;
    float dark = smoothstep(boundary - 0.25, boundary + 0.1, dist) * veil;

    // 경계 근처는 살짝 휘게
    vec2 warp = (smoke - 0.5) * 0.012 * veil * vec2(cos(angle), sin(angle)) / vec2(aspect, 1.0);
    vec3 color = texture(InSampler, texCoord + warp * dark).rgb;

    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, vec3(luma), 0.65 * veil);
    color = mix(color, TintColor * luma, dark * 0.85);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
