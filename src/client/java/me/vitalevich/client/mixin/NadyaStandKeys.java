package me.vitalevich.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import me.vitalevich.client.StandControlsClient;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe vanilla keyboard/mouse dispatch BEFORE the single-binding reverse lookup.
 * Do not cancel or alter any vanilla key, map, counter or release behavior. */
@Mixin(KeyMapping.class)
abstract class NadyaStandKeys {
    @Inject(method="set",at=@At("HEAD"))
    private static void nadyaStandSet(InputConstants.Key input,boolean pressed,CallbackInfo ci){StandControlsClient.onVanillaSet(input,pressed);}
    @Inject(method="click",at=@At("HEAD"))
    private static void nadyaStandClick(InputConstants.Key input,CallbackInfo ci){StandControlsClient.onVanillaClick(input);}
    @Inject(method="releaseAll",at=@At("HEAD"))
    private static void nadyaStandRelease(CallbackInfo ci){StandControlsClient.clearKeyEdges();}
}
