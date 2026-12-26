package com.krovex.client.mixin;

import com.krovex.client.features.HostWorld;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.net.SocketAddress;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.PlayerManager;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The second lock of a hosted world: PlayerManager.checkCanJoin (method_14586) is asked with the player Mojang confirmed, so whoever is not the host
 * and was not let in by the Krovex relay is refused, whatever way they came. {@link HostWorld} tries the lock before it lets anybody near the world.
 */
@Mixin(PlayerManager.class)
abstract class KrovexHostLockMixin {
    @WrapMethod(method = "method_14586", remap = false, require = 0)
    private Text krovexHostLock(SocketAddress address, PlayerConfigEntry player, Operation<Text> original) {
        Text no = HostWorld.refuses((PlayerManager) (Object) this, player);
        return no != null ? no : original.call(address, player);
    }
}
