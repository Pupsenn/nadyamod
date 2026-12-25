package me.vitalevich.mixin;

import me.vitalevich.NadyaMoments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStack.class)
abstract class NadyaDurabilityMixin {
    @Inject(method="hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V",at=@At("RETURN"))
    private void nadyaBreak(int amount,ServerLevel level,ServerPlayer player,Consumer<Item> callback,CallbackInfo ci){
        if(amount>0&&player!=null&&((ItemStack)(Object)this).isEmpty())NadyaMoments.reaction(player,2);
    }
}
