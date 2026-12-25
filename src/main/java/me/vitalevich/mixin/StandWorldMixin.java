package me.vitalevich.mixin;

import me.vitalevich.Stands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pauses the actual entity tick (including projectile, falling block and TNT), not just motion. */
@Mixin(ServerLevel.class)
abstract class StandWorldMixin {
    @Inject(method="tickNonPassenger",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenTick(Entity e,CallbackInfo ci){if(Stands.frozen(e))ci.cancel();}
    @Inject(method="tickPassenger",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenPassenger(Entity vehicle,Entity passenger,CallbackInfo ci){if(Stands.frozen(passenger))ci.cancel();}
}
