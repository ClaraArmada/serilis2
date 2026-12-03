#ifndef SERILIS_SKY_GLSL
#define SERILIS_SKY_GLSL

// The real sky's state (CelestialRenderer). Directions are in the camera's world axes (x east, y up, z south).
layout(std140) uniform SerilisSky {
    mat4 EquatorialToWorld;   // catalogue (J2000) equatorial directions to the world, for this place and moment
    mat4 WorldToGalactic;     // world directions to galactic ones (x to the centre, z to the north galactic pole)
    vec4 SunDir;              // xyz direction, w angular radius
    vec4 MoonDir;             // xyz direction, w angular radius
    vec4 MoonUp;              // xyz the moon's celestial north on the sky, w the world's moon seed (0..1)
    vec4 Light;               // z share of the moon in the planet's umbra, w in the penumbra
    vec4 Extra;               // x moonlight (washes the galaxy out), y nebulae drawn, z daylight, w moon lit share
};

// ColorModulator (DynamicTransforms): x star visibility 0..1, y rain brightness

#include <serilis:sky_noise.glsl>

#endif
