#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec3 relativePos;

layout(location = 0) out vec4 fragColor;

void main() {
    float sphericalDistance = length(relativePos);
    float cylindricalDistance = max(length(relativePos.xz), abs(relativePos.y));
    fragColor = apply_fog(vertexColor, sphericalDistance, cylindricalDistance, FogEnvironmentalStart, FogEnvironmentalEnd,
                          FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
