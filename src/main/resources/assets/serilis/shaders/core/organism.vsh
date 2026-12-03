#version 330
#extension GL_ARB_separate_shader_objects : require

// Serilis organisms: one instance per body part (camera-relative position, size, orientation, colour) over a small cube mesh.

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>

layout(std140) uniform OrganismUniform {
    mat4 OrganismModelViewMat;
};

layout(location = 0) in vec3 Corner;
layout(location = 1) in float Shade;
layout(location = 2) in vec4 BlobPos;
layout(location = 3) in vec3 BlobSize;
layout(location = 4) in vec4 BlobRot;
layout(location = 5) in vec4 BlobColour;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec3 relativePos;

void main() {
    // a soft box: corners pulled in towards a rounder shape, then turned by the part's orientation
    vec3 shape = Corner * BlobSize * (1.0 - 0.18 * float(abs(Corner.x) > 0.4 && abs(Corner.z) > 0.4));
    vec3 turned = shape + 2.0 * cross(BlobRot.xyz, cross(BlobRot.xyz, shape) + BlobRot.w * shape);
    vec3 pos = BlobPos.xyz + turned;
    gl_Position = ProjMat * OrganismModelViewMat * vec4(pos, 1.0);
    relativePos = pos;
    vertexColor = vec4(BlobColour.rgb * Shade, BlobColour.a);
}
