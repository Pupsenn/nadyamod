package me.vitalevich.mixin;
import me.vitalevich.*;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="net.minecraft.world.inventory.BrewingStandMenu$PotionSlot")
abstract class BottleMixin {
    @Inject(method="mayPlaceItem",at=@At("HEAD"),cancellable=true)
    private static void place(ItemStack s,CallbackInfoReturnable<Boolean> c){
        if(s.getItem() instanceof Drinks)c.setReturnValue(true);
    }
    @Inject(method="onTake",at=@At("HEAD"))
    private void taken(net.minecraft.world.entity.player.Player p,ItemStack s,org.spongepowered.asm.mixin.injection.callback.CallbackInfo c){
        if(p instanceof net.minecraft.server.level.ServerPlayer sp)BrewAttribution.credit(sp,s);
    }
}
