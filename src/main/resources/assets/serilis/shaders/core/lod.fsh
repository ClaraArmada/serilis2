#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <serilis:lod.glsl>

uniform sampler2D Sampler0;
uniform sampler2D LodMask;
uniform sampler2D NativeDepth;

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
    if (LodMaskInfo.z > 0) {
        vec3 world = relativePos + vec3(CameraBlockPos) - CameraOffset;
        ivec2 chunk = ivec2(floor(world.xz / 16.0)) - LodMaskInfo.xy;
        int layer = int(floor((world.y - 0.001) / 16.0)) - LodMaskInfo.w;
        int layers = textureSize(LodMask, 0).y / LodMaskInfo.z;
        if (all(greaterThanEqual(chunk, ivec2(0))) && all(lessThan(chunk, ivec2(LodMaskInfo.z)))) {
            ivec2 columnTexel = ivec2(chunk.x,chunk.y * layers);
            uint columnBits = uint(round(texelFetch(LodMask,columnTexel,0).r * 255.0));
            uint sectionBits = 0u;
            if (layer >= 0 && layer < layers)
                sectionBits = uint(round(texelFetch(LodMask,columnTexel + ivec2(0,layer),0).r * 255.0));
#ifdef WATER
            if ((sectionBits & 2u) != 0u) discard; // actual uploaded/visible native water draws after this pass
#else
            // A compiled section is not pixel coverage. Keep fallback at silhouettes and during native fades.
            if (LodParams.w > 0.5) {
                if ((columnBits & 128u) != 0u && texelFetch(NativeDepth,ivec2(gl_FragCoord.xy),0).r > 0.0) discard;
            } else if ((sectionBits & 1u) != 0u) discard;
#endif
        }
    }

    // the last blocky level hands over to the smooth tiles beyond it pixel by pixel (a noise dither whose share shifts
    // with distance), so every pixel is either crisp blocks or clean polygons and the boundary reads as a soft blend
    float handover = 0.0;
    if (crossFade != 0.0) {
        float end = abs(crossFade);
#ifdef WATER
        // One owner for translucent water: dithering both surfaces darkens their overlapping blend.
        bool nearWater = length(relativePos.xz) < 0.8 * end;
        if (crossFade > 0.0 ? !nearWater : nearWater) discard;
#else
        handover = smoothstep(0.6 * end, 0.95 * end, length(relativePos.xz));
        float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        if (crossFade > 0.0 ? noise < handover : noise >= handover) discard;
#endif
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
    // Use one animated texture, opacity and world-space phase at every LoD. Per-quad depth used to produce
    // triangular colour wedges on merged water; distance-dependent opacity revealed square tile boundaries.
    color.a = LodEffects.z;
    if (LodEffects.x > 0.5) {
        vec2 uv0 = vec2(float(material.y & 0xFFFFu), float(material.y >> 16)) / 65535.0;
        vec2 uv1 = vec2(float(material.z & 0xFFFFu), float(material.z >> 16)) / 65535.0;
        vec2 span = uv1 - uv0;
        vec4 texel = textureGrad(Sampler0, uv0 + fract(faceCoord) * span, dFdx(faceCoord) * span, dFdy(faceCoord) * span);
        vec3 lightShade = vertexColor.rgb / max(unpackColour(material.x),vec3(1.0 / 255.0));
        color.rgb = texel.rgb * unpackColour(material.w) * lightShade;
        color.a = texel.a;
    }
    // Measure the water segment along this pixel's ray, not interpolated depths at corners of a merged quad.
    // 26.3 uses reversed, zero-to-one depth; the projection's z terms recover view-space distance.
    // Below the surface the game's underwater fog already handles the path to this face.
    if (LodEffects.y > 0.0 && relativePos.y < 0.0) {
        float depth = texelFetch(NativeDepth,ivec2(gl_FragCoord.xy),0).r;
        float viewZ = -(LodModelViewMat * vec4(relativePos,1.0)).z;
        float bedZ = ProjMat[3][2] / max(depth + ProjMat[2][2],1e-8);
        float path = max(0.0,(bedZ / max(viewZ,1e-4) - 1.0) * length(relativePos));
        float surfaceAlpha = color.a;
        color.a = 1.0 - (1.0 - surfaceAlpha) * exp(-path / LodEffects.y);
        // Keep the reflected surface term constant while transmission decreases. Raising alpha alone makes
        // deep flat water brighter than native water at the handover even when their albedos match.
        color.rgb *= surfaceAlpha / max(color.a,1e-4);
    }
    color.a *= LodParams.z;
#endif

    // Merged LoD faces can span hundreds of blocks. Interpolating corner fog distances produces triangle-shaped
    // haze and hides nearby submerged ground when every corner lies beyond the underwater fog range.
    float sphericalDistance = length(relativePos);
    float cylindricalDistance = max(length(relativePos.xz),abs(relativePos.y));
    fragColor = apply_fog(color, sphericalDistance, cylindricalDistance, FogEnvironmentalStart, FogEnvironmentalEnd,
                          FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
