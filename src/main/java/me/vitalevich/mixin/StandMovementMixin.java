package me.vitalevich.mixin;

import me.vitalevich.Stands;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leave packet threading to vanilla; reject movement only once on server thread. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class StandMovementMixin {
    @Shadow public ServerPlayer player;
    @org.spongepowered.asm.mixin.Unique private boolean nadyaFrozenOnServerThread(){return player.getServer()!=null&&player.getServer().isSameThread()&&Stands.frozen(player);}
    @Inject(method="handleMovePlayer",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenMovement(ServerboundMovePlayerPacket packet,CallbackInfo ci){
        if(nadyaFrozenOnServerThread()){Stands.lockFrozenPlayer(player);ci.cancel();}
    }
    @Inject(method="handleContainerClick",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenContainer(ServerboundContainerClickPacket packet,CallbackInfo ci){
        if(nadyaFrozenOnServerThread()){player.containerMenu.sendAllDataToRemote();ci.cancel();}
    }
    @Inject(method="handlePlayerAction",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenAction(ServerboundPlayerActionPacket packet,CallbackInfo ci){
        if(nadyaFrozenOnServerThread()){player.containerMenu.sendAllDataToRemote();ci.cancel();}
    }
    @Inject(method="handleSetCarriedItem",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenSlot(ServerboundSetCarriedItemPacket packet,CallbackInfo ci){
        if(nadyaFrozenOnServerThread())ci.cancel();
    }
    @Inject(method="handleInteract",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenInteract(ServerboundInteractPacket packet,CallbackInfo ci){if(nadyaFrozenOnServerThread())ci.cancel();}
    @Inject(method="handleUseItem",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenUse(ServerboundUseItemPacket packet,CallbackInfo ci){if(nadyaFrozenOnServerThread())ci.cancel();}
    @Inject(method="handleUseItemOn",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenUseOn(ServerboundUseItemOnPacket packet,CallbackInfo ci){if(nadyaFrozenOnServerThread())ci.cancel();}
}
