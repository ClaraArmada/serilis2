#version 330
#extension GL_ARB_separate_shader_objects : require

// The planetary weather's clouds: each pixel's ray is marched through the layer between the lowest cloud base and
// the highest top round the camera, stopping at the scene's depth. At each sample the weather's field (cover, base,
// top, darkness; convection, storm, rain) is read from two small textures and shaped by value noise drifting with the
// wind: broad flat layers where the air is stable, billowing towers where it is convective. Light: brighter towards
// the tops, darker in thick rain cloud, a silver lining towards the sun, the sky's own colour as ambient; distance
// hazes into the fog colour.

uniform sampler2D CloudFieldA;
uniform sampler2D CloudFieldB;
uniform sampler2D SceneDepth;

layout(location = 0) in vec2 texCoord;
layout(location = 1) flat in mat4 invViewProj;
layout(location = 5) flat in vec4 camera;
layout(location = 6) flat in vec4 sun;
layout(location = 7) flat in vec4 sunColour;
layout(location = 8) flat in vec4 sky;
layout(location = 9) flat in vec4 grid;
layout(location = 10) flat in vec4 gridSize;
layout(location = 11) flat in vec4 noiseInfo;
layout(location = 12) flat in ivec4 noiseOrigin;

layout(location = 0) out vec4 fragColor;

const float EXTINCTION = 0.035;

uint hash(ivec3 p) {
    uvec3 q = uvec3(p);
    uint h = (q.x * 0x8da6b343u) ^ (q.y * 0xd8163841u) ^ (q.z * 0xcb1ab31fu);
    h ^= h >> 16;
    h *= 0x7feb352du;
    h ^= h >> 15;
    h *= 0x846ca68bu;
    h ^= h >> 16;
    return h;
}

float rnd(ivec3 p) {
    return float(hash(p) & 0xFFFFFFu) / 16777215.0;
}

// value noise on a lattice of spacing L (a power of two dividing 1024), at s blocks from the noise origin
float valueNoise2(vec2 s, int L) {
    vec2 f = s / float(L);
    vec2 i = floor(f);
    vec2 t = f - i;
    t = t * t * (3.0 - 2.0 * t);
    ivec3 c = ivec3(int(i.x) + noiseOrigin.x / L, 0, int(i.y) + noiseOrigin.y / L);
    float a = rnd(c), b = rnd(c + ivec3(1, 0, 0)), d = rnd(c + ivec3(0, 0, 1)), e = rnd(c + ivec3(1, 0, 1));
    return mix(mix(a, b, t.x), mix(d, e, t.x), t.y);
}

float valueNoise3(vec3 s, int L) {
    vec3 f = s / float(L);
    vec3 i = floor(f);
    vec3 t = f - i;
    t = t * t * (3.0 - 2.0 * t);
    ivec3 c = ivec3(int(i.x) + noiseOrigin.x / L, int(i.y), int(i.z) + noiseOrigin.y / L);
    float v000 = rnd(c), v100 = rnd(c + ivec3(1, 0, 0)), v010 = rnd(c + ivec3(0, 1, 0)), v110 = rnd(c + ivec3(1, 1, 0));
    float v001 = rnd(c + ivec3(0, 0, 1)), v101 = rnd(c + ivec3(1, 0, 1)), v011 = rnd(c + ivec3(0, 1, 1)), v111 = rnd(c + ivec3(1, 1, 1));
    return mix(mix(mix(v000, v100, t.x), mix(v010, v110, t.x), t.y), mix(mix(v001, v101, t.x), mix(v011, v111, t.x), t.y), t.z);
}

vec2 fieldUv(vec2 xz) {
    return (xz - grid.xy) / (grid.zw * gridSize.xy);
}

void main() {
    vec2 size = vec2(textureSize(SceneDepth, 0));
    vec2 ndc = gl_FragCoord.xy / size * 2.0 - 1.0;
    bool zeroToOne = camera.w > 0.5;
    vec4 along = invViewProj * vec4(ndc, zeroToOne ? 0.5 : 0.0, 1.0);
    vec3 dir = normalize(along.xyz / along.w);
    float depth = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    float limit = camera.y;
    if (depth > 0.0) {
        vec4 hit = invViewProj * vec4(ndc, zeroToOne ? depth : depth * 2.0 - 1.0, 1.0);
        limit = min(limit, length(hit.xyz / hit.w));
    }
    // the layer holding every cloud round the camera
    float lo = gridSize.z - camera.x, hi = gridSize.w - camera.x;
    float t0, t1;
    if (abs(dir.y) < 1e-5) {
        if (lo > 0.0 || hi < 0.0) discard;
        t0 = 0.0;
        t1 = limit;
    } else {
        float ta = lo / dir.y, tb = hi / dir.y;
        t0 = max(min(ta, tb), 0.0);
        t1 = min(max(ta, tb), limit);
    }
    if (t1 <= t0) discard;
    int steps = int(sky.w);
    float stepLen = (t1 - t0) / float(steps);
    float jitter = rnd(ivec3(ivec2(gl_FragCoord.xy), 7));
    float cosSun = dot(dir, sun.xyz);
    // Henyey-Greenstein, forward-scattering (g = 0.6), relative to its value at 90 degrees
    float g = 0.6;
    float denominator = 1.0 + g * g - 2.0 * g * cosSun;
    float phase = sqrt(1.0 + g * g) * (1.0 + g * g) / max(1e-3, denominator * sqrt(denominator));
    float transmittance = 1.0;
    vec3 light = vec3(0.0);
    float first = -1.0;
    for (int k = 0; k < 64; k++) {
        if (k >= steps || transmittance < 0.02) break;
        float t = t0 + (float(k) + jitter) * stepLen;
        vec3 p = dir * t;
        vec4 a = texture(CloudFieldA, fieldUv(p.xz));
        if (a.r < 0.01) continue;
        float span = gridSize.w - gridSize.z;
        float base = gridSize.z + a.g * span, top = gridSize.z + a.b * span;
        float y = camera.x + p.y;
        if (y < base || y > top) continue;
        float h = (y - base) / max(1.0, top - base);
        vec4 b = texture(CloudFieldB, fieldUv(p.xz));
        float convective = b.r;
        vec2 s = p.xz + noiseInfo.xy;
        float broad = 0.55 * valueNoise2(s, 512) + 0.3 * valueNoise2(s, 128) + 0.15 * valueNoise2(s, 32);
        // Break up a uniform layer between weather samples with wind-advected gaps.
        if (grid.z >= 256.0) a.r = clamp(a.r + (valueNoise2(s, 256) - 0.5) * 0.32, 0.0, 1.0);
        float billow = valueNoise3(vec3(s.x, y + camera.z * 0.5, s.y), 64);
        float layered = smoothstep(0.0, 0.12, h) * (1.0 - smoothstep(0.7, 1.0, h));
        float towering = smoothstep(0.0, 0.04, h) * (1.0 - smoothstep(0.15, 1.0, h) * (0.5 + 0.5 * broad));
        float profile = mix(layered, towering, convective);
        float shape = mix(broad, 0.55 * broad + 0.45 * billow, convective * 0.8 + 0.2);
        float density = clamp((shape - (1.0 - a.r)) / max(0.08, a.r) * 2.5, 0.0, 1.0) * profile;
        if (density <= 0.002) continue;
        if (first < 0.0) first = t;
        float stepT = exp(-density * EXTINCTION * stepLen);
        float lit = mix(0.3, 1.0, pow(h, 0.6)) * exp(-a.a * 1.8);
        vec3 colour = sunColour.rgb * sun.w * lit * (0.7 + 0.5 * min(phase, 4.0)) + sky.rgb * sunColour.w * (0.55 + 0.45 * h) * (1.0 - 0.6 * a.a);
        if (noiseInfo.w > 0.5) colour = vec3(a.r, convective, b.g); // debug: cover, convection, storm
        light += transmittance * (1.0 - stepT) * colour;
        transmittance *= stepT;
    }
    float alpha = 1.0 - transmittance;
    if (alpha < 0.004) discard;
    vec3 colour = light / alpha;
    float haze = clamp(first / camera.y, 0.0, 1.0);
    colour = mix(colour, sky.rgb, haze * 0.75);
    float fade = 1.0 - smoothstep(0.7 * camera.y, camera.y, first);
    fragColor = vec4(colour, alpha * fade);
}
