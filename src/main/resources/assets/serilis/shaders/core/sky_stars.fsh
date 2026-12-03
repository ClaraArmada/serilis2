#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 uv;
layout(location = 1) in vec4 colour;

layout(location = 0) out vec4 fragColor;

void main() {
    float d = dot(uv, uv);
    if (d > 1.0 || colour.a <= 0.0) discard;
    float point = exp(-d * 3.0);
    fragColor = vec4(colour.rgb * colour.a * point, 1.0);
}
