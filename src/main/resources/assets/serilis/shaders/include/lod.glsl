#ifndef SERILIS_LOD_GLSL
#define SERILIS_LOD_GLSL

layout(std140) uniform LodUniform {
    mat4 LodModelViewMat;
    // the game's own chunks: mask origin chunk x/z, mask size, enabled
    ivec4 LodMaskInfo;
    // texture fade start and end distance (blocks), water alpha in the shallows, distance where water is opaque
    vec4 LodParams;
};

#endif
