package me.vitalevich.mixin;

import me.vitalevich.NadyaMoments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Unique;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStack.class)
abstract class NadyaDurabilityMixin {
    @Unique private boolean nadyaCostly;
    @Inject(method="hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V",at=@At("HEAD"))
    private void nadyaBeforeBreak(int amount,ServerLevel level,ServerPlayer player,Consumer<Item> callback,CallbackInfo ci){
        ItemStack stack=(ItemStack)(Object)this;
        nadyaCostly=stack.getMaxDamage()>=1000||stack.is(Items.ELYTRA)||stack.is(Items.TRIDENT)||stack.is(Items.MACE)||stack.getItem()==me.vitalevich.Core.items.get("ball");
    }
    @Inject(method="hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V",at=@At("RETURN"))
    private void nadyaBreak(int amount,ServerLevel level,ServerPlayer player,Consumer<Item> callback,CallbackInfo ci){
        if(amount>0&&player!=null&&nadyaCostly&&((ItemStack)(Object)this).isEmpty())NadyaMoments.reaction(player,2);
    }
}
