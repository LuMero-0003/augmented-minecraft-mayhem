#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 먹물 주머니(2026-12-14): 화면 여기저기에 먹물 얼룩이 철썩 붙었다가(처음 10%) 아래로 흘러내리며 옅어진다.
// 화면 한가운데는 덜 가려 완전히 보이지 않게 하지는 않는다. 번쩍임 없음, Strength 0이면 원본.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform InkSplatConfig {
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

// 얼룩 하나: 중심 c, 반경 r, 가장자리 노이즈와 아래로 흐르는 줄
float blob(vec2 p, vec2 c, float r, float seed, float drip) {
    vec2 d = p - c;
    float angle = atan(d.y, d.x);
    float edge = r * (0.75 + 0.45 * noise(vec2(angle * 2.5 + seed * 13.0, seed)) + 0.15 * noise(vec2(angle * 9.0, seed * 7.0)));
    float body = 1.0 - smoothstep(edge * 0.85, edge, length(d));
    // 흘러내림: 얼룩 아래로 가는 줄 몇 개
    float lane = noise(vec2(p.x * 40.0 + seed * 31.0, seed));
    float column = smoothstep(0.62, 0.8, lane) * step(abs(d.x), r * 0.9);
    float below = clamp((c.y - p.y) / max(drip, 0.001), 0.0, 1.0);
    float run = column * step(p.y, c.y) * (1.0 - below);
    return max(body, run * 0.9);
}

void main() {
    float t = clamp(Progress, 0.0, 1.0);
    float appear = smoothstep(0.0, 0.08, t);
    float fade = 1.0 - smoothstep(0.55, 1.0, t);
    float amount = appear * fade * Strength;
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = vec2(texCoord.x * aspect, texCoord.y);
    float slide = t * 0.08;
    float drip = 0.05 + t * 0.35;

    float ink = 0.0;
    ink = max(ink, blob(p, vec2(0.22 * aspect, 0.72 - slide), 0.2, 1.0, drip));
    ink = max(ink, blob(p, vec2(0.78 * aspect, 0.6 - slide), 0.24, 2.0, drip));
    ink = max(ink, blob(p, vec2(0.45 * aspect, 0.88 - slide), 0.14, 3.0, drip));
    ink = max(ink, blob(p, vec2(0.12 * aspect, 0.25 - slide), 0.13, 4.0, drip));
    ink = max(ink, blob(p, vec2(0.9 * aspect, 0.18 - slide), 0.15, 5.0, drip));
    ink = max(ink, blob(p, vec2(0.6 * aspect, 0.3 - slide), 0.08, 6.0, drip));
    // 작은 튄 방울
    vec2 cell = floor(p * 14.0);
    vec2 local = fract(p * 14.0) - 0.5;
    float pick = step(0.86, hash(cell + 3.7));
    ink = max(ink, pick * (1.0 - smoothstep(0.12, 0.22, length(local))));

    // 한가운데는 덜 가린다
    float centre = smoothstep(0.08, 0.3, length((texCoord - vec2(0.5)) * vec2(aspect, 1.0)));
    ink *= mix(0.55, 1.0, centre);

    vec3 color = texture(InSampler, texCoord).rgb;
    // 먹물 광택: 가장자리에 살짝 밝은 테
    float sheen = ink * (1.0 - ink) * 1.6;
    vec3 inkColor = TintColor + vec3(0.12) * sheen;
    color = mix(color, inkColor, ink * amount * 0.94);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
