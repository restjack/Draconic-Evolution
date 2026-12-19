// Energy crystal shader, batched draw (DA #518): Brandon's Core's 176-byte block (bc_params.glsl, the same fields;
// only Time is read here), then one entry per crystal. Java side: client/render/tile/CrystalBatch.
// The Color attribute of a vertex holds its entry's index (r + 256 * g).
struct DECrystal {
    mat4 CrystalMat;  // pose times the crystal's own matrix (what ModelMat * Position gave before)
    mat4 LocalMat;    // the crystal's own matrix, block space (the old block-local Position, for the I/O flow)
    vec4 ColourMip;   // rgb = tier colour, a = Mipmap (0 close .. 1 far)
    vec4 Flow;        // x = +1 Input, -1 Output, 0 none; yzw = unit vector from the crystal to its block
};
layout(std140) uniform BCParams {
    mat4 ModelMat;
    vec4 BaseColor;
    ivec2 UV1Override;
    ivec2 UV2Override;
    float Time;
    float Decay;
    float Transition;
    float Hue;
    float Yaw;
    float Pitch;
    float Alpha;
    int SimpleLightFlag;
    int DisableLightFlag;
    int DisableOverlayFlag;
    float charge;
    float BCPadding;
    ivec2 ePos;
    ivec2 eSize;
    ivec2 screenSize;
    DECrystal Crystals[CRYSTAL_SLOTS];
};
