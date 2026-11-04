#version 330
#extension GL_ARB_separate_shader_objects : require

// Serilis distant terrain (level of detail). Vertices are packed into four uints (see LodMesh):
//   x: tile-local x | z << 16 (sixteenths of a cell)
//   y: reserved low 16 bits | shade << 16 | face << 24 | flags << 28
//   z: material (palette index, or RGB565 when flag 1 is set) | block light << 16 | sky light << 20 | aux << 24
//   w: y in quarter blocks (signed 32 bits)

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <serilis:lod.glsl>

layout(location = 0) in uvec4 Packed;
layout(location = 1) in ivec3 TileOrigin;
layout(location = 2) in vec2 TileScale;

uniform sampler2D Sampler2;
uniform usamplerBuffer LodMaterials;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec3 relativePos;
layout(location = 4) out vec2 faceCoord;
layout(location = 5) flat out uvec4 material;
layout(location = 6) flat out uint faceFlags;
layout(location = 7) out float waterDepth;
layout(location = 8) flat out float crossFade;

const float FACE_SHADE[7] = float[](0.5, 1.0, 0.8, 0.8, 0.6, 0.6, 1.0);

void main() {
    uint w0 = Packed.x, w1 = Packed.y, w2 = Packed.z;
    float scale = TileScale.x;
    int yUnits = int(Packed.w);
    int yBlock = yUnits >> 2;
    vec3 local = vec3(float(w0 & 0xFFFFu) * scale, float(yUnits & 3) * 0.25, float(w0 >> 16) * scale);
#ifdef WATER
    // The packed quarter-block mesh stores .75. Match the native still-fluid height (8/9) when drawing.
    local.y += WATER_SURFACE_OFFSET;
#endif
    // camera-relative, with the integer parts subtracted exactly
    ivec3 origin = TileOrigin + ivec3(0, yBlock, 0) - CameraBlockPos;
    vec3 pos = vec3(origin) + local + CameraOffset;
    crossFade = TileScale.y;
    uint face = (w1 >> 24) & 0xFu;
    uint flags = w1 >> 28;
    if ((flags & 8u) != 0u) {
        // a fraction of a pixel outwards, so greedy-merged faces meeting at T-junctions overlap (no pinholes): tops in
        // their own plane, walls only sideways (raised, a wall's top edge would show above the ground beside it)
        float e = 0.0005 + 0.0004 * length(pos);
        float a = (flags & 2u) != 0u ? e : -e, b = (flags & 4u) != 0u ? e : -e;
        if (face <= 1u) pos.xz += vec2(a, b);
        else if (face <= 3u) pos.x += a;
        else pos.z += a;
    }
    gl_Position = ProjMat * LodModelViewMat * vec4(pos, 1.0);
    relativePos = pos;

    float shade = face == 6u ? float((w1 >> 16) & 0xFFu) / 255.0 : FACE_SHADE[face];
    uint materialBits = w2 & 0xFFFFu;
    ivec2 light = ivec2(int((w2 >> 16) & 0xFu), int((w2 >> 20) & 0xFu)) * 16;
    vec4 lit = sample_lightmap(Sampler2, light);

    vec3 colour;
    if ((flags & 1u) != 0u) {
        colour = vec3(float(materialBits >> 11) / 31.0, float((materialBits >> 5) & 63u) / 63.0, float(materialBits & 31u) / 31.0);
        material = uvec4(0u);
    } else {
        material = texelFetch(LodMaterials, int(materialBits));
        uint c = material.x;
        colour = vec3(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u)) / 255.0;
    }
    vertexColor = vec4(colour * shade, 1.0) * lit;
    faceFlags = face | flags << 4;
    waterDepth = float(w2 >> 24);

    // block coordinates across the face, for texturing
    vec3 world = vec3(TileOrigin) + local + vec3(0.0, float(yBlock), 0.0);
    faceCoord = face <= 1u ? world.xz : (face <= 3u ? vec2(world.x, -world.y) : vec2(world.z, -world.y));

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
}
