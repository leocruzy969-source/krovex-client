package com.krovex.client.mixin;

import com.krovex.client.features.HostWorld;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.net.InetAddress;
import net.minecraft.client.network.LanServerPinger;
import net.minecraft.server.ServerNetworkIo;
import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Host World opens a world with Minecraft's own IntegratedServer.openToLan (method_3763). Only then its two calls are changed: the port listens on
 * 127.0.0.1 instead of every network, and the world is not announced to the home network. Minecraft's own Open to LAN is not touched.
 * {@link HostWorld} checks afterwards that the port really is a local one and closes it again when it is not.
 */
@Mixin(IntegratedServer.class)
abstract class KrovexHostWorldMixin {
    @WrapOperation(method = "method_3763", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_3242;method_14354(Ljava/net/InetAddress;I)V"), remap = false, require = 0)
    private void krovexLocalPort(ServerNetworkIo io, InetAddress address, int port, Operation<Void> original) {
        original.call(io, HostWorld.opening((IntegratedServer) (Object) this) ? HostWorld.LOCAL : address, port);
    }

    @WrapOperation(method = "method_3763", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_1133;start()V"), remap = false, require = 0)
    private void krovexNotAnnounced(LanServerPinger pinger, Operation<Void> original) {
        if (!HostWorld.opening((IntegratedServer) (Object) this)) original.call(pinger);
    }
}
