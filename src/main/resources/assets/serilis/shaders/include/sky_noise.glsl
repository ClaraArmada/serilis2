#ifndef SERILIS_SKY_NOISE_GLSL
#define SERILIS_SKY_NOISE_GLSL

// Hash and value noise for the sky shaders, and the horizon's haze.

float skyHash(vec3 p) {
    p = fract(p * vec3(443.897, 441.423, 437.195));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float skyNoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(mix(skyHash(i), skyHash(i + vec3(1, 0, 0)), f.x), mix(skyHash(i + vec3(0, 1, 0)), skyHash(i + vec3(1, 1, 0)), f.x), f.y);
    float b = mix(mix(skyHash(i + vec3(0, 0, 1)), skyHash(i + vec3(1, 0, 1)), f.x), mix(skyHash(i + vec3(0, 1, 1)), skyHash(i + vec3(1, 1, 1)), f.x), f.y);
    return mix(a, b, f.z);
}

float skyFbm(vec3 p) {
    float v = 0.0, a = 0.5;
    for (int k = 0; k < 5; k++) {
        v += a * skyNoise(p);
        p *= 2.03;
        a *= 0.5;
    }
    return v;
}

// Haze near the horizon: light from low down crosses more air (dimmed, and reddened by the caller)
float skyExtinction(float altitude) {
    float airmass = 1.0 / max(altitude + 0.05, 0.05);
    return clamp(exp(-0.12 * (airmass - 1.0)), 0.0, 1.0) * smoothstep(-0.03, 0.02, altitude);
}

#endif
