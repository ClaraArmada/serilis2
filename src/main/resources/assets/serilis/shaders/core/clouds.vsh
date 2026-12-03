#version 330
#extension GL_ARB_separate_shader_objects : require

#include <serilis:clouds.glsl>

// A screen-filling triangle; every uniform is read here and handed on as flat values.

layout(location = 0) out vec2 texCoord;
layout(location = 1) flat out mat4 invViewProj;
layout(location = 5) flat out vec4 camera;
layout(location = 6) flat out vec4 sun;
layout(location = 7) flat out vec4 sunColour;
layout(location = 8) flat out vec4 sky;
layout(location = 9) flat out vec4 grid;
layout(location = 10) flat out vec4 gridSize;
layout(location = 11) flat out vec4 noiseInfo;
layout(location = 12) flat out ivec4 noiseOrigin;

void main() {
    vec2 uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * vec2(2, 2) + vec2(-1, -1), 0, 1);
    texCoord = uv;
    invViewProj = CloudInvViewProj;
    camera = CloudCamera;
    sun = CloudSun;
    sunColour = CloudSunColour;
    sky = CloudSky;
    grid = CloudGrid;
    gridSize = CloudGridSize;
    noiseInfo = CloudNoise;
    noiseOrigin = CloudNoiseOrigin;
}
