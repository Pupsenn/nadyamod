package me.vitalevich.mixin;

import me.vitalevich.Core;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.animal.IronGolem;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps every vanilla golem mechanic, replaces only the three sound events. */
@Mixin(IronGolem.class)
abstract class GolemSoundsMixin {
    @Inject(method="getHurtSound",at=@At("HEAD"),cancellable=true)
    private void nadyaHurt(DamageSource source,CallbackInfoReturnable<SoundEvent> ci){ci.setReturnValue(Core.effect("mge.golem_hurt"));}
    @Inject(method="getDeathSound",at=@At("HEAD"),cancellable=true)
    private void nadyaDeath(CallbackInfoReturnable<SoundEvent> ci){ci.setReturnValue(Core.effect("mge.golem_death"));}
    @Redirect(method={"doHurtTarget","handleEntityEvent"},at=@At(value="FIELD",target="Lnet/minecraft/sounds/SoundEvents;IRON_GOLEM_ATTACK:Lnet/minecraft/sounds/SoundEvent;",opcode=Opcodes.GETSTATIC),require=1)
    private SoundEvent nadyaAttack(){return Core.effect("mge.golem_attack");}
}
