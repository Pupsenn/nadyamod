package me.vitalevich.mixin;

import me.vitalevich.Stands;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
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
    @Inject(method="handleMovePlayer",at=@At("HEAD"),cancellable=true)
    private void nadyaFrozenMovement(ServerboundMovePlayerPacket packet,CallbackInfo ci){
        if(player.getServer()!=null && player.getServer().isSameThread() && Stands.frozen(player)){
            Stands.lockFrozenPlayer(player);ci.cancel();
        }
    }
}
