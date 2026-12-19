package com.brandon3055.draconicevolution.client.shader;

import com.brandon3055.brandonscore.client.shader.BCShader;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Original energy-crystal noise program, with extraction-owned BCParams instead of GL uniforms. */
public final class EnergyCrystalShader extends BCShader<EnergyCrystalShader> {
    private final Map<VertexFormat.Mode, RenderPipeline> pipelines = new EnumMap<>(VertexFormat.Mode.class);
    private final boolean batched;
    public EnergyCrystalShader() {
        this(false);
    }
    /**
     * DA #518: {@code batched} = the same program with {@code DE_BATCHED}: many crystals in one draw, each crystal's
     * matrix, colour, distance fade and flow in an entry after the shared block
     * ({@link com.brandon3055.draconicevolution.client.render.tile.CrystalBatch}). Vertices carry the entry in Color.
     */
    public EnergyCrystalShader(boolean batched) {
        super(Identifier.fromNamespaceAndPath("draconicevolution", "energy_crystal"), batched ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_TEX);
        this.batched = batched;
    }
    public void setColour(float r, float g, float b) { uniform(64).glUniform4f(r, g, b, 1); }
    public void setMipmap(float value) { uniform(100).glUniform1f(value); }
    /**
     * I/O crystal flow (unofficial-1.37): dir +1 = Input (bands rise away from the block), -1 = Output (bands run into
     * it), 0 = off. (nx, ny, nz) = unit vector from the crystal to the block it sits on. Rides in BCParams' unused
     * Transition / Hue / Yaw / Pitch slots.
     */
    public void setFlow(float dir, float nx, float ny, float nz) {
        uniform(104).glUniform1f(dir);
        uniform(108).glUniform1f(nx);
        uniform(112).glUniform1f(ny);
        uniform(116).glUniform1f(nz);
    }
    @Override
    public RenderPipeline pipeline(VertexFormat.Mode mode) {
        return pipelines.computeIfAbsent(mode, m -> {
            var builder = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("draconicevolution", "pipeline/energy_crystal_" + (batched ? "batched_" : "") + m.name().toLowerCase(Locale.ROOT)))
                    .withVertexShader(Identifier.fromNamespaceAndPath("draconicevolution", "core/energy_crystal"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("draconicevolution", "core/energy_crystal"))
                    .withVertexFormat(batched ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_TEX, m)
                    .withUniform("BCParams", UniformType.UNIFORM_BUFFER)
                    .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                    .withDepthStencilState(DepthStencilState.DEFAULT).withCull(false);
            if (batched) builder.withShaderDefine("DE_BATCHED").withShaderDefine("CRYSTAL_SLOTS", com.brandon3055.draconicevolution.client.render.tile.CrystalBatch.SLOTS);
            return builder.build();
        });
    }
}
