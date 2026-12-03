#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#include <serilis:sky.glsl>

// The galaxy's dome: a sphere round the camera; the fragment shader works out the sky in each direction. (Every
// uniform is read here and handed on: fragment shaders read them unreliably in this pipeline.)

layout(location = 0) in vec3 Position;

layout(location = 0) out vec3 worldDir;
layout(location = 1) flat out mat3 toGalactic;
layout(location = 4) flat out mat3 toEquatorial;
layout(location = 7) flat out vec4 extra;
layout(location = 8) flat out float visibility;

void main() {
    worldDir = Position;
    toGalactic = mat3(WorldToGalactic);
    toEquatorial = transpose(mat3(EquatorialToWorld));
    extra = Extra;
    visibility = ColorModulator.x * ColorModulator.y;
    gl_Position = ProjMat * ModelViewMat * vec4(normalize(Position) * 100.0, 1.0);
}
