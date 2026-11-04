#ifndef SERILIS_LOD_GLSL
#define SERILIS_LOD_GLSL

layout(std140) uniform LodUniform {
    mat4 LodModelViewMat;
    // the game's own sections: origin chunk x/z, horizontal size, lowest section y
    ivec4 LodMaskInfo;
    // texture fade start/end (blocks), fluid opacity multiplier, native depth handover enabled
    vec4 LodParams;
    // x: experimental fluid textures, y: water absorption length (0 disables), z: average fluid alpha, w: reserved
    vec4 LodEffects;
};

#endif
