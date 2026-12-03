#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#include <serilis:sky.glsl>

// The sun or the moon: a square facing the camera at its direction (from SerilisSky), half as wide as its glow (the
// sun: 14 radii) or its disc (the moon).

layout(location = 0) in vec2 Corner;

layout(location = 0) out vec2 uv;
layout(location = 1) out vec3 dir;
layout(location = 2) out vec3 right;
layout(location = 3) out vec3 up;
layout(location = 4) flat out vec4 sun;
layout(location = 5) flat out vec4 moon;
layout(location = 6) flat out vec4 light;
layout(location = 7) flat out vec4 extra;
layout(location = 8) flat out float rain;
layout(location = 9) flat out float seed;

void main() {
#ifdef MOON
    vec3 body = normalize(MoonDir.xyz);
    float size = MoonDir.w * 1.08;
    // the moon keeps its celestial north up (so its face turns as the real one does)
    vec3 u = normalize(MoonUp.xyz - body * dot(MoonUp.xyz, body));
#else
    vec3 body = normalize(SunDir.xyz);
    float size = SunDir.w * 14.0;
    vec3 u = normalize(abs(body.y) < 0.99 ? vec3(0.0, 1.0, 0.0) - body * body.y : vec3(1.0, 0.0, 0.0));
#endif
    vec3 r = normalize(cross(u, body));
    float extent = tan(size);
    vec3 world = body + (r * Corner.x + u * Corner.y) * extent;
    uv = Corner;
    dir = world;
    right = r;
    up = u;
    sun = SunDir;
    moon = MoonDir;
    light = Light;
    extra = Extra;
    rain = ColorModulator.y;
    seed = MoonUp.w;
    gl_Position = ProjMat * ModelViewMat * vec4(world * 100.0, 1.0);
}
