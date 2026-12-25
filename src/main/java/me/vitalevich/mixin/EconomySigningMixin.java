package me.vitalevich.mixin;

import me.vitalevich.Economy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class EconomySigningMixin {
    @Shadow public ServerPlayer player;

    @Inject(method="signBook", at=@At(value="INVOKE",
        target="Lnet/minecraft/world/entity/player/Inventory;setItem(ILnet/minecraft/world/item/ItemStack;)V",
        shift=At.Shift.AFTER))
    private void nadya$signed(FilteredText title, List<FilteredText> pages, int slot, CallbackInfo ci) {
        Economy.signed(player, slot);
    }
}
