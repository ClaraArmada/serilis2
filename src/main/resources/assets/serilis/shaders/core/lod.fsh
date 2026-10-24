#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <serilis:lod.glsl>

uniform sampler2D Sampler0;
uniform sampler2D LodMask;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec3 relativePos;
layout(location = 4) in vec2 faceCoord;
layout(location = 5) flat in uvec4 material;
layout(location = 6) flat in uint faceFlags;
layout(location = 7) in float waterDepth;
layout(location = 8) flat in float crossFade;

layout(location = 0) out vec4 fragColor;

vec3 unpackColour(uint c) {
    return vec3(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u)) / 255.0;
}

void main() {
    // where the game draws its own chunks, distant terrain steps aside
    if (LodMaskInfo.w != 0) {
        vec2 world = relativePos.xz + vec2(CameraBlockPos.xz) - CameraOffset.xz;
        ivec2 chunk = ivec2(floor(world / 16.0)) - LodMaskInfo.xy;
        if (all(greaterThanEqual(chunk, ivec2(0))) && all(lessThan(chunk, ivec2(LodMaskInfo.z))) && texelFetch(LodMask, chunk, 0).r > 0.5) {
            discard;
        }
    }

    // the last blocky level hands over to the smooth tiles beyond it pixel by pixel (a noise dither whose share shifts
    // with distance), so every pixel is either crisp blocks or clean polygons and the boundary reads as a soft blend
    float handover = 0.0;
    if (crossFade != 0.0) {
        float end = abs(crossFade);
        handover = smoothstep(0.6 * end, 0.95 * end, length(relativePos.xz));
        float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        if (crossFade > 0.0 ? noise < handover : noise >= handover) discard;
    }

    vec4 color = vertexColor;
    uint face = faceFlags & 15u;
    bool rgb = ((faceFlags >> 4) & 1u) != 0u;
    float distance = length(relativePos);
#ifndef WATER
    if (!rgb && face < 6u && distance < LodParams.y) {
        // near: the block's texture, tiled once per block, fading into its flat colour with distance
        vec2 uv0 = vec2(float(material.y & 0xFFFFu), float(material.y >> 16)) / 65535.0;
        vec2 uv1 = vec2(float(material.z & 0xFFFFu), float(material.z >> 16)) / 65535.0;
        vec2 span = uv1 - uv0;
        vec2 uv = uv0 + fract(faceCoord) * span;
        vec4 texel = textureGrad(Sampler0, uv, dFdx(faceCoord) * span, dFdy(faceCoord) * span);
        vec3 flatColour = unpackColour(material.x);
        vec3 textured = texel.rgb * unpackColour(material.w);
        float fade = max(smoothstep(LodParams.x, LodParams.y, distance), handover);
        // vertexColor carries flat * shade * light: swap the flat colour for the texture's
        vec3 lightShade = vertexColor.rgb / max(flatColour, vec3(1.0 / 255.0));
        color.rgb = mix(textured * lightShade, vertexColor.rgb, fade);
    }
#endif

#ifdef WATER
    // near by as see-through as the game's own water (the floor shows at any depth, as it does next to it); with
    // distance it turns opaque and a deeper blue over deep water, so what lies under far seas never shows through,
    // however coarse the sea floor there is
    float far = smoothstep(LodParams.w * 0.4, LodParams.w, distance);
    color.a = mix(LodParams.z, 1.0, far);
    color.rgb *= 1.0 - 0.35 * far * clamp(waterDepth / 24.0, 0.3, 1.0);
#endif

    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd,
                          FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
