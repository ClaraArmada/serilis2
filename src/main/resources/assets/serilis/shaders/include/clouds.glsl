#ifndef SERILIS_CLOUDS_GLSL
#define SERILIS_CLOUDS_GLSL

// The planetary weather's clouds (see SerilisClouds): one uniform block, read in the vertex shader and handed on.
layout(std140) uniform SerilisClouds {
    // normalised device coordinates to camera-relative world positions
    mat4 CloudInvViewProj;
    // camera y (world), drawing distance (blocks), time (seconds), 1 when clip z runs 0..1
    vec4 CloudCamera;
    // towards the sun or moon (world, unit), daylight 0..1
    vec4 CloudSun;
    // direct light colour, ambient strength
    vec4 CloudSunColour;
    // haze colour (the fog's), samples along a ray
    vec4 CloudSky;
    // the field texture's first cell corner relative to the camera (x, z), cell size (x, z) in blocks
    vec4 CloudGrid;
    // the field's size in cells (x, z), lowest cloud base and highest top (world y)
    vec4 CloudGridSize;
    // the detail noise's offset from its origin (x, z), unused, debug colours
    vec4 CloudNoise;
    // the detail noise's origin (blocks, a multiple of 1024: x, z)
    ivec4 CloudNoiseOrigin;
};

#endif
