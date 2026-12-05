package com.krovex.client.visuals;

import com.mojang.blaze3d.textures.GpuTexture;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Method;

/**
 * VulkanMod helpers, by reflection (no compile dependency on VulkanMod).
 * <p>
 * VulkanMod keeps its depth buffer, but a texture only becomes readable by a shader once it is switched to the
 * "read-only" image layout. VulkanMod does that switch for vanilla post effects (PostPassM: end the render pass, then
 * readOnlyLayout() on every input). If it happens later, while a render pass is open, VulkanMod records it on a different
 * command buffer that runs at the wrong time, and the depth reads as zeros. Drawing onto the main screen also re-attaches
 * the depth buffer (rebindMainTarget), so a pass that reads depth must draw into its own texture, not the screen.
 */
final class VkCompat {
    static final boolean ACTIVE = FabricLoader.getInstance().isModLoaded("vulkanmod");

    private static boolean broken;
    private static Method getInstance, endRenderPass, getVulkanImage, readOnlyLayout;

    private VkCompat() {}

    /** True on VulkanMod while the layout switch works; false everywhere else (the normal path is used there). */
    static boolean usable() { return ACTIVE && !broken; }

    /** True if VulkanMod is loaded but the switch could not be done (then nothing that needs depth may run). */
    static boolean depthMissing() { return ACTIVE && broken; }

    private static Object wrappedImage;
    private static Object depthWrapper;
    private static com.mojang.blaze3d.textures.GpuTextureView depthWrapperView;
    private static Method setCurrentLayout;

    /**
     * VulkanMod picks a combined depth + stencil format (D24S8) where the GPU supports it, and its image view covers both
     * parts, which a shader cannot sample (it reads zeros). This returns a view of the same image that covers only the
     * depth part (a VulkanImage wrapper around the real image id with its own depth-only view), or null when the format
     * is depth-only already. Call after {@link #makeReadable}, every frame: the wrapper's layout tracking is set to match.
     */
    static com.mojang.blaze3d.textures.GpuTextureView depthOnlyView(GpuTexture depth) {
        if (!usable()) return null;
        try {
            Object image = getVulkanImage.invoke(depth);
            Class<?> vulkanImage = image.getClass();
            if (vulkanImage.getField("aspect").getInt(image) == 2) return null;       // VK_IMAGE_ASPECT_DEPTH_BIT only: fine as it is
            if (image != wrappedImage || depthWrapperView == null) {
                // the old wrapper's view is left alone (the GPU may still use it this frame); this only happens on resize
                long id = (long) vulkanImage.getMethod("getId").invoke(image);
                int format = vulkanImage.getField("format").getInt(image);
                long view = (long) vulkanImage.getMethod("createImageView", long.class, int.class, int.class, int.class, int.class)
                        .invoke(null, id, format, 2, 1, 1);
                Object wrapper = vulkanImage.getConstructor(String.class, long.class, int.class, int.class, int.class, int.class, int.class, int.class, long.class)
                        .newInstance("Krovex depth (depth only)", id, format, 1, vulkanImage.getField("width").getInt(image),
                                vulkanImage.getField("height").getInt(image), vulkanImage.getField("formatSize").getInt(image),
                                vulkanImage.getField("usage").getInt(image), view);
                var device = com.mojang.blaze3d.systems.RenderSystem.getDevice();
                GpuTexture texture = (GpuTexture) device.getClass().getMethod("gpuTextureFromVulkanImage", vulkanImage).invoke(device, wrapper);
                depthWrapperView = device.createTextureView(texture);
                depthWrapper = wrapper;
                wrappedImage = image;
                setCurrentLayout = vulkanImage.getMethod("setCurrentLayout", int.class);
            }
            setCurrentLayout.invoke(depthWrapper, 5);      // SHADER_READ_ONLY_OPTIMAL: the real image was just switched to it
            return depthWrapperView;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("VulkanMod depth view unavailable, storm puddles and fog are off: {}", e.toString());
            return null;
        }
    }

    /** Ends VulkanMod's open render pass and switches the given textures to the read-only layout, in order, on the frame's own command buffer. */
    static boolean makeReadable(GpuTexture... textures) {
        if (!usable()) return false;
        try {
            if (getInstance == null) {
                Class<?> renderer = Class.forName("net.vulkanmod.vulkan.Renderer");
                getInstance = renderer.getMethod("getInstance");
                endRenderPass = renderer.getMethod("endRenderPass");
                getVulkanImage = Class.forName("net.vulkanmod.render.engine.VkGpuTexture").getMethod("getVulkanImage");
                readOnlyLayout = Class.forName("net.vulkanmod.vulkan.texture.VulkanImage").getMethod("readOnlyLayout");
            }
            endRenderPass.invoke(getInstance.invoke(null));
            for (GpuTexture texture : textures) {
                if (texture == null) continue;
                readOnlyLayout.invoke(getVulkanImage.invoke(texture));
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("VulkanMod depth access unavailable, storm puddles and fog are off: {}", e.toString());
            return false;
        }
    }
}
