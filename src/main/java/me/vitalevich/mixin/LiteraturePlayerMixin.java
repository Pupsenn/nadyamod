package me.vitalevich.mixin;

import me.vitalevich.Literature;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(Player.class)
abstract class LiteraturePlayerMixin {
    // Check the final amount after armor, feather falling and absorption.
    @Redirect(method="actuallyHurt",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;setHealth(F)V"))
    private void nadya$save(Player target,float health,net.minecraft.server.level.ServerLevel level,
                            DamageSource source,float amount){
        if(health<=0 && target instanceof ServerPlayer p && Literature.catchFall(p,source,amount))return;
        target.setHealth(health);
    }
}
