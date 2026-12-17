#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 물 감옥(2026-12-17): 물에 들어간 것처럼 화면이 천천히 일렁이고 반투명한 물빛 막이 덮인다. 가장자리가 더 짙다.
// 물결무늬는 GameTime으로 계속 움직인다. 번쩍임 없음, Strength 0이면 원본.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform WaterVeilConfig {
    vec3 TintColor;
    float Strength;
    float Intensity;
    float PulseSpeed;
};

layout(location = 0) out vec4 fragColor;

// 물결이 겹쳐 생기는 밝은 그물무늬(0~1)
float caustic(vec2 p, float time) {
    vec2 q = p;
    float sum = 0.0;
    for (int i = 0; i < 3; i++) {
        float f = float(i) + 1.0;
        q += vec2(sin(q.y * 1.7 + time * 0.9 / f), cos(q.x * 1.5 - time * 0.7 / f)) * 0.55;
        sum += 1.0 - abs(sin(q.x + q.y * 0.6 + f));
    }
    return pow(clamp(sum / 3.0, 0.0, 1.0), 3.0);
}

void main() {
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float k = clamp(Intensity * Strength, 0.0, 1.0);
    float time = GameTime * 1200.0 * PulseSpeed;

    vec2 wobble = vec2(sin(texCoord.y * 13.0 + time * 2.1) + 0.5 * sin(texCoord.y * 29.0 - time * 1.6),
            cos(texCoord.x * 11.0 + time * 1.8)) * 0.0035 * k;
    vec3 color = texture(InSampler, clamp(texCoord + wobble, vec2(0.0), vec2(1.0))).rgb;

    float edge = smoothstep(0.2, 0.95, length(p));
    float veil = (0.26 + 0.3 * edge) * k;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, TintColor * (0.45 + 0.75 * luma), veil);
    color += vec3(0.35, 0.65, 0.8) * caustic(p * 5.0, time) * 0.16 * k * (0.5 + 0.5 * edge);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
