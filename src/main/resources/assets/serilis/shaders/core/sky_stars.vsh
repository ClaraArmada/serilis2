#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#include <serilis:sky.glsl>

// One star per instance: a small square on the screen (StarSize pixels across, as a point of light) at its direction.

layout(location = 0) in vec2 Corner;
layout(location = 1) in vec3 StarDir;
layout(location = 2) in float StarSize;
layout(location = 3) in vec4 StarColour;

layout(location = 0) out vec2 uv;
layout(location = 1) out vec4 colour;

void main() {
    vec3 world = mat3(EquatorialToWorld) * StarDir;
    vec4 clip = ProjMat * ModelViewMat * vec4(world * 100.0, 1.0);
    // twinkling, stronger near the horizon (more air to look through)
    float low = 1.0 - clamp(world.y * 3.0, 0.0, 1.0);
    float twinkle = 1.0 + (0.1 + 0.35 * low) * sin(GameTime * 24000.0 * (0.9 + skyHash(StarDir * 97.0)) + skyHash(StarDir) * 40.0);
    float haze = skyExtinction(world.y);
    // reddened near the horizon, as the sun is
    vec3 tint = mix(vec3(1.0, 0.72, 0.5), vec3(1.0), clamp(world.y * 4.0, 0.0, 1.0));
    float visibility = ColorModulator.x * ColorModulator.y * (1.0 - Extra.z);
    // faint stars go first as the sky brightens (and in moonlight)
    float threshold = (1.0 - visibility) * 0.6 + Extra.x * 0.15;
    float alpha = clamp((StarColour.a - threshold) / max(1.0 - threshold, 0.05), 0.0, 1.0) * visibility * haze * twinkle;
    colour = vec4(StarColour.rgb * tint, alpha);
    uv = Corner;
    // the corner offset in pixels, turned into clip space
    clip.xy += Corner * StarSize * 2.0 / ScreenSize * clip.w;
    gl_Position = clip;
}
