#version 330
#extension GL_ARB_separate_shader_objects : require

#include <serilis:sky_noise.glsl>

layout(location = 0) in vec2 uv;
layout(location = 1) in vec3 dir;
layout(location = 2) in vec3 right;
layout(location = 3) in vec3 up;
layout(location = 4) flat in vec4 sun;
layout(location = 5) flat in vec4 moon;
layout(location = 6) flat in vec4 light;
layout(location = 7) flat in vec4 extra;
layout(location = 8) flat in float rain;
layout(location = 9) flat in float seed;

layout(location = 0) out vec4 fragColor;

#ifdef MOON
// The world's moon (from its seed): highlands and dark maria (mostly on the side facing the planet, as on our moon),
// craters with dark floors and bright rims at three sizes, a few young ones with bright rays.
float craters(vec3 n, float scale, float seed, out float rim) {
    vec3 p = n * scale;
    vec3 cell = floor(p);
    float floorShade = 0.0;
    rim = 0.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
        vec3 c = cell + vec3(x, y, z);
        float h = skyHash(c + seed * 31.7);
        if (h > 0.55) continue;
        vec3 centre = c + vec3(skyHash(c + 1.3 + seed), skyHash(c + 7.1 + seed), skyHash(c + 3.7 + seed));
        float radius = 0.18 + 0.32 * skyHash(c + 5.9 + seed);
        float d = length(p - centre) / radius;
        floorShade += (1.0 - smoothstep(0.0, 1.0, d)) * 0.5;
        float e = (d - 1.0) / 0.16;
        rim += exp(-e * e);
    }
    return floorShade;
}

vec3 moonSurface(vec3 n) {
    float s100 = seed * 100.0;
    float maria = smoothstep(0.52, 0.62, skyFbm(n * 1.6 + s100)) * smoothstep(-0.3, 0.5, n.z);
    float albedo = mix(0.26, 0.11, maria) * (0.9 + 0.2 * skyNoise(n * 14.0 + s100));
    float rim;
    float big = craters(n, 3.0, s100, rim);
    albedo += 0.06 * rim - 0.05 * big;
    float small = craters(n, 9.0, s100 + 2.0, rim);
    albedo += 0.04 * rim - 0.03 * small;
    float tiny = craters(n, 26.0, s100 + 4.0, rim);
    albedo += 0.025 * rim - 0.015 * tiny;
    // rays from one young crater
    vec3 young = normalize(vec3(skyHash(vec3(s100)) - 0.5, skyHash(vec3(s100 + 1.0)) - 0.6, 0.8));
    float a = acos(clamp(dot(n, young), -1.0, 1.0));
    float rays = pow(max(0.0, sin(atan(dot(n, cross(young, vec3(0, 0, 1))), dot(n, vec3(0, 0, 1))) * 13.0 + s100)), 6.0) * exp(-a * 2.5);
    albedo += 0.07 * rays;
    return vec3(clamp(albedo, 0.03, 0.45)) * vec3(1.0, 0.97, 0.92);
}
#endif

void main() {
#ifdef SKY_DEBUG
    fragColor = vec4(1.0, 0.0, 0.0, 1.0);
    return;
#endif
    vec3 d = normalize(dir);
    float altitude = d.y;
    float haze = skyExtinction(altitude);
    vec3 tint = mix(vec3(1.0, 0.55, 0.3), vec3(1.0), clamp(altitude * 6.0, 0.0, 1.0));
#ifdef SUN
    // uv spans 14 sun radii: the disc (limb darkening, overexposed: it is far brighter than anything else) and the
    // glare round it, which is what the eye mostly sees of it
    float r = length(uv) * 14.0;
    float disc = r < 1.0 ? 1.0 - 0.45 * (1.0 - sqrt(1.0 - r * r)) : 0.0;
    float edge = smoothstep(1.0, 0.9, r);
    float glare = 0.9 * exp(-(r - 1.0) * 1.4) + 0.25 * exp(-(r - 1.0) * 0.3);
    float light = max(disc * edge * 3.0, r >= 1.0 ? glare : 0.0);
    if (light <= 0.004) discard;
    vec3 colour = vec3(1.0, 0.95, 0.85) * tint * light * (0.2 + 0.8 * haze) * rain;
    fragColor = vec4(colour, 1.0);
#else
    float r2 = dot(uv, uv) * 1.08 * 1.08;
    if (r2 > 1.0) discard;
    // the sphere: its normal in the face's frame (x right, y north, z towards the planet)
    vec3 n = vec3(uv * 1.08, sqrt(1.0 - r2));
    vec3 toward = -normalize(moon.xyz);
    vec3 sunLocal = vec3(dot(sun.xyz, right), dot(sun.xyz, up), dot(sun.xyz, toward));
    float lit = max(dot(n, normalize(sunLocal)), 0.0);
    lit = smoothstep(0.0, 0.12, lit) * (0.35 + 0.65 * lit);
    vec3 albedo = moonSurface(n);
    // the planet's shadow: dark and copper-red in the umbra, dimmer in the penumbra
    vec3 shadow = mix(vec3(1.0), vec3(0.55, 0.2, 0.09) * 0.45, light.z) * (1.0 - 0.3 * light.w);
    vec3 colour = albedo * lit * 3.2 * shadow + albedo * 0.08 * (1.0 - extra.z); // sunlight; earthshine on the dark side
    colour *= tint * (0.3 + 0.7 * haze) * rain;
    // against a daylit sky only its lit part shows; at night all of it hides the stars; over the sun it is dark
    float sunGap = acos(clamp(dot(d, normalize(sun.xyz)), -1.0, 1.0));
    float overSun = 1.0 - smoothstep(sun.w * 0.98, sun.w * 1.02, sunGap);
    float alpha = max(max(clamp(lit * 2.5, 0.0, 1.0), 1.0 - extra.z), overSun);
    alpha *= smoothstep(1.0, 0.94, r2) * max(haze, overSun);
    colour = mix(colour, vec3(0.02, 0.02, 0.025), overSun * (1.0 - lit));
    fragColor = vec4(colour, alpha);
#endif
}
