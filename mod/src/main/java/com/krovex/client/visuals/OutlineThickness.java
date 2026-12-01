package com.krovex.client.visuals;

import com.krovex.client.features.Features;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryStack;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Player Outline thickness. Vanilla's entity outline is an edge-detect pass followed by two box-blur passes whose width is
 * fixed. {@code assets/minecraft/shaders/post/entity_outline_box_blur.fsh} (our override) reads the blur Radius from the pass's
 * BlurConfig uniform; this class rewrites that uniform for the two blur passes whenever the wanted radius changes
 * (vanilla's value, 2, when the module is off). If the game's internals differ the feature just stays at vanilla's width.
 */
public final class OutlineThickness {
    private static final float VANILLA_RADIUS = 2f;
    private static final Map<Object, Float> applied = new WeakHashMap<>();
    private static Field pipelineField, outputField, buffersField;
    private static boolean broken;

    private OutlineThickness() {}

    private static Field field(String name) throws NoSuchFieldException {
        Field f = PostEffectPass.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    @SuppressWarnings("unchecked")
    public static void apply(Object pass) {
        if (broken) return;
        try {
            if (pipelineField == null) {
                // runtime (intermediary) names of PostEffectPass.pipeline / outputTargetId / uniformBuffers
                pipelineField = field("field_56811");
                outputField = field("field_53121");
                buffersField = field("field_60123");
            }
            RenderPipeline pipeline = (RenderPipeline) pipelineField.get(pass);
            if (!pipeline.getFragmentShader().getPath().equals("post/entity_outline_box_blur")) return;
            float radius = Features.playerOutline() ? Features.playerOutlineRadius() : VANILLA_RADIUS;
            if (applied.getOrDefault(pass, VANILLA_RADIUS) == radius) return;
            // the first blur pass writes entity_outline (horizontal), the second writes swap (vertical)
            boolean horizontal = ((Identifier) outputField.get(pass)).getPath().contains("entity_outline");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer data = Std140Builder.onStack(stack, 16)
                        .putVec2(horizontal ? 1f : 0f, horizontal ? 0f : 1f)
                        .putFloat(radius)
                        .putFloat(0f)
                        .get();
                GpuBuffer fresh = RenderSystem.getDevice().createBuffer(() -> "Krovex outline blur", GpuBuffer.USAGE_UNIFORM, data);
                GpuBuffer old = ((Map<String, GpuBuffer>) buffersField.get(pass)).put("BlurConfig", fresh);
                if (old != null) old.close();
            }
            applied.put(pass, radius);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Player Outline thickness unavailable: {}", e.toString());
        }
    }
}
