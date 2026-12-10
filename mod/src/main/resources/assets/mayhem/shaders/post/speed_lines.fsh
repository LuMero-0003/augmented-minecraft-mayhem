#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 돌진 연출: 중심을 향한 방사형 흐림 + 가장자리 속도선. Progress(0~1)가 진행될수록 사라진다.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SpeedLinesConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
};

layout(location = 0) out vec4 fragColor;

float hash(float n) {
    return fract(sin(n) * 43758.5453);
}

void main() {
    float fade = (1.0 - clamp(Progress, 0.0, 1.0));
    float k = Strength * fade * fade;
    vec2 toCenter = vec2(0.5) - texCoord;
    float dist = length(toCenter);

    // 방사형 흐림(가장자리일수록 강하게)
    vec3 sum = vec3(0.0);
    const int STEPS = 10;
    for (int i = 0; i < STEPS; i++) {
        float s = float(i) / float(STEPS) * 0.12 * k * smoothstep(0.1, 0.7, dist);
        sum += texture(InSampler, texCoord + toCenter * s).rgb;
    }
    vec3 color = sum / float(STEPS);

    // 속도선: 각도별로 흩어진 가는 선, 시간에 따라 바뀐다
    float angle = atan(toCenter.y, toCenter.x);
    float seed = floor(angle * 90.0) + floor(GameTime * 24000.0 * 2.0) * 7.0;
    float line = step(0.82, hash(seed)) * smoothstep(0.28, 0.85, dist);
    color = mix(color, TintColor, line * k * 0.55);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
