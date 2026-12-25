package me.vitalevich.client.mixin;

import me.vitalevich.client.NadyaModClient;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(GameRenderer.class)
abstract class NadyaBlur {
    @ModifyArg(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/GlobalSettingsUniform;update(IIDJLnet/minecraft/client/DeltaTracker;I)V"),index=5)
    private int nadyaRadius(int original){return NadyaModClient.blur()?6:original;}
    @Inject(method="renderLevel",at=@At("RETURN"))
    private void nadyaWorld(DeltaTracker t,CallbackInfo ci){
        if(NadyaModClient.blur())((GameRenderer)(Object)this).processBlurEffect();
    }
}

@Mixin(ClientLevel.class)
abstract class NadyaSky {
    @Inject(method="getSkyColor",at=@At("HEAD"),cancellable=true)
    private void nadyaSkyColor(CallbackInfoReturnable<Integer> cir){
        int c=NadyaModClient.sky();
        if(c!=0)cir.setReturnValue(c);
    }
}

@Mixin(DeathScreen.class)
abstract class NadyaDeath {
    @Unique private boolean nadyaDeathSoundPlayed;
    @Inject(method="init",at=@At("TAIL"))
    private void nadyaDeath(CallbackInfo ci){
        NadyaModClient.trigger(151);
        if(!nadyaDeathSoundPlayed){
            nadyaDeathSoundPlayed=true;
            NadyaModClient.sound("to_be_continued",SoundEvents.UI_TOAST_OUT);
        }
    }
    @ModifyArg(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/GuiGraphics;drawCenteredString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V",ordinal=0),index=1)
    private Component nadyaTitle(Component original){return Component.literal("§6§l← To Be Continued");}
    @Inject(method="renderDeathBackground",at=@At("HEAD"),cancellable=true)
    private static void nadyaTint(GuiGraphics g,int w,int h,CallbackInfo ci){
        g.fillGradient(0,0,w,h,0x88582712,0xdf21130d);
        g.fill(0,0,w,14,0xff100c09);g.fill(0,h-14,w,h,0xff100c09);
        ci.cancel();
    }
}

@Mixin(PlayerModel.class)
abstract class NadyaPose {
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;)V",at=@At("TAIL"))
    private void nadyaPose(PlayerRenderState s,CallbackInfo ci){
        int pose=NadyaModClient.pose(s.id);
        if(pose<0)return;
        PlayerModel m=(PlayerModel)(Object)this;
        if(pose==1){
            m.rightArm.xRot=-1.5f;m.rightArm.zRot=.9f;m.leftArm.xRot=.4f;m.leftArm.zRot=-.35f;
            m.head.zRot=-.25f;m.body.zRot=.19f;m.rightLeg.zRot=.18f;m.leftLeg.zRot=-.36f;
        }else if(pose==2){
            m.rightArm.xRot=-.35f;m.rightArm.zRot=.6f;m.leftArm.xRot=-2.2f;m.leftArm.zRot=-.65f;
            m.head.zRot=.15f;m.body.zRot=-.15f;m.rightLeg.zRot=.25f;m.leftLeg.zRot=-.15f;
        }else{
        m.rightArm.xRot=-2.45f;m.rightArm.zRot=.65f;
        m.leftArm.xRot=-.9f;m.leftArm.zRot=-1.05f;
        m.head.zRot=.25f;m.body.zRot=-.19f;
        m.rightLeg.zRot=.38f;m.leftLeg.zRot=-.21f;
        }
        m.rightSleeve.copyFrom(m.rightArm);m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);m.leftPants.copyFrom(m.leftLeg);
        m.jacket.copyFrom(m.body);
    }
}
