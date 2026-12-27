#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
layout(std140) uniform Focus {
    vec3 Axis;
    float Radius;
    float FocalPerHeight;
    float Strength;
    vec2 Direction;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 size = vec2(textureSize(InSampler, 0));
    vec2 pixel = floor(texCoord * size) + 0.5;
    vec3 ray = normalize(vec3((pixel - 0.5 * size) / size.y, FocalPerHeight));
    float angle = acos(clamp(dot(ray, Axis), -1.0, 1.0));
    vec4 original = texelFetch(InSampler, ivec2(pixel), 0);
    if (angle <= Radius) {
        fragColor = original;
        return;
    }

    // A variable-width tent filter. Pair adjacent taps using bilinear sampling.
    float falloff = smoothstep(0.0, 0.40, (angle - Radius) * FocalPerHeight);
    float width = 1.0 + min(size.y / 80.0, 18.0) * Strength * falloff;
    vec4 sum = original * width;
    float weight = width;
    for (float i = 1.0; i < width; i += 2.0) {
        float first = width - i;
        float second = max(first - 1.0, 0.0);
        float pair = first + second;
        vec2 offset = Direction * (i + second / pair);
        sum += pair * (textureLod(InSampler, (pixel + offset) / size, 0.0)
                     + textureLod(InSampler, (pixel - offset) / size, 0.0));
        weight += 2.0 * pair;
    }
    fragColor = sum / weight;
}
