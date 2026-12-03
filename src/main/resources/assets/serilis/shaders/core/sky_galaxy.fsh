#version 330
#extension GL_ARB_separate_shader_objects : require

#include <serilis:sky_noise.glsl>

// The Milky Way, the Magellanic Clouds, Andromeda and the brightest nebulae, faint as the eye sees them on a dark night.

layout(location = 0) in vec3 worldDir;
layout(location = 1) flat in mat3 toGalactic;
layout(location = 4) flat in mat3 toEquatorial;
layout(location = 7) flat in vec4 extra;
layout(location = 8) flat in float visibility;

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;

// A soft patch round an equatorial direction (RA, Dec in degrees), radius in degrees
float softSpot(vec3 eq, float raDeg, float decDeg, float radiusDeg) {
    float ra = radians(raDeg), dec = radians(decDeg);
    vec3 c = vec3(cos(dec) * cos(ra), cos(dec) * sin(ra), sin(dec));
    float d = degrees(acos(clamp(dot(eq, c), -1.0, 1.0)));
    return exp(-d * d / (radiusDeg * radiusDeg));
}

void main() {
#ifdef SKY_DEBUG
    fragColor = vec4(0.0, 0.3, 0.0, 1.0);
    return;
#endif
    vec3 dir = normalize(worldDir);
    float haze = skyExtinction(dir.y);
    if (visibility <= 0.0 || haze <= 0.0) discard;
    vec3 gal = toGalactic * dir;
    float l = atan(gal.y, gal.x);          // galactic longitude, 0 at the centre
    float b = degrees(asin(clamp(gal.z, -1.0, 1.0)));
    // the band: wider and brighter towards the centre (the bulge in Sagittarius)
    float lb = l / 0.55;
    float bulge = exp(-lb * lb);
    float width = 7.0 + 9.0 * bulge;
    float band = exp(-b * b / (width * width)) * (0.35 + 0.9 * bulge);
    // star clouds: mottled light along the plane
    vec3 p = gal * 9.0;
    float clouds = skyFbm(p) * 1.4;
    band *= 0.45 + 0.75 * clouds;
    // dust: the Great Rift (from Cygnus to the centre, a little above the plane), the Coalsack by the Southern Cross
    float rb = (b - 1.5) / 2.6;
    float rift = smoothstep(1.2, 0.2, abs(l - 0.45)) * exp(-rb * rb);
    float cl = degrees(l) + 59.0, cb = b + 0.8;
    float coalsack = exp(-cl * cl / 9.0 - cb * cb / 9.0);
    float dust = clamp(rift * (0.5 + 0.6 * skyFbm(p * 1.7 + 3.1)) + coalsack * 0.8, 0.0, 0.92);
    band *= 1.0 - dust;
    vec3 colour = band * mix(vec3(0.78, 0.84, 1.0), vec3(1.0, 0.92, 0.78), bulge) * 0.2;
    // beyond our galaxy, and the brightest nebulae (in catalogue coordinates)
    vec3 eq = toEquatorial * dir;
    colour += vec3(0.85, 0.88, 1.0) * (softSpot(eq, 80.9, -69.8, 3.6) * 0.09 + softSpot(eq, 13.2, -72.8, 1.8) * 0.06);
    // Andromeda: an elongated smudge
    colour += vec3(0.95, 0.92, 0.85) * 0.05 * softSpot(eq, 10.7, 41.3, 1.2) * (0.6 + 0.4 * softSpot(eq, 11.4, 42.0, 2.5));
    if (extra.y > 0.5) {
        // (nebulae are short-lived: drawn only in today's sky). Mostly grey-green to the eye, a little pink where bright
        colour += vec3(0.85, 0.75, 0.85) * 0.12 * softSpot(eq, 83.8, -5.4, 0.5);   // Orion
        colour += vec3(0.85, 0.75, 0.8) * 0.08 * softSpot(eq, 161.3, -59.9, 1.2);  // Carina
        colour += vec3(0.85, 0.78, 0.82) * 0.05 * softSpot(eq, 270.9, -24.4, 0.6); // the Lagoon
        colour += vec3(0.75, 0.82, 1.0) * 0.04 * softSpot(eq, 56.8, 24.1, 0.9);   // the Pleiades' haze
    }
    // moonlight and the horizon's haze wash it out
    // (it needs a truly dark sky: gone well before the stars in twilight or an eclipse)
    colour *= visibility * visibility * haze * (1.0 - 0.75 * extra.x) * (1.0 - extra.z);
    fragColor = vec4(colour, 1.0);
}
