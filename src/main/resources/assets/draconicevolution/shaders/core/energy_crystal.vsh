#version 330

in vec3 Position;
in vec2 UV0;

#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#ifdef DE_BATCHED
#moj_import <draconicevolution:crystal_batch_params.glsl>
in vec4 Color;
flat out vec4 vColourMip;
flat out float vFlowDir;
#else
#moj_import <brandonscore:bc_params.glsl>
#endif

out vec3 fPos;
out vec2 texCoord0;
out float flowH;

void main() {
#ifdef DE_BATCHED
    // DA #518: many crystals in one draw; each vertex's entry holds what the old per-crystal draw had in its own block.
    int slot = int(Color.r * 255.0 + 0.5) + 256 * int(Color.g * 255.0 + 0.5);
    vec4 world = Crystals[slot].CrystalMat * vec4(Position, 1.0);
    vec3 local = (Crystals[slot].LocalMat * vec4(Position, 1.0)).xyz;
    vec3 toBlock = Crystals[slot].Flow.yzw;
    vColourMip = Crystals[slot].ColourMip;
    vFlowDir = Crystals[slot].Flow.x;
#else
    vec4 world = ModelMat * vec4(Position, 1.0);
    vec3 local = Position;
    vec3 toBlock = vec3(Hue, Yaw, Pitch);
#endif
    gl_Position = ProjMat * ModelViewMat * world;
    fPos = (ModelViewMat * world).xyz;
    texCoord0 = UV0;
    // I/O crystals: 0 at the face of the block it sits on, 1 at the tip. Position is block-local for BC shader draws.
    flowH = (dot(local - (vec3(0.5) + 0.5 * toBlock), -toBlock) - 0.04) / 0.8;
}
