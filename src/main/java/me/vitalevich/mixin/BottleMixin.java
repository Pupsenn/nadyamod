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
        if(p instanceof net.minecraft.server.level.ServerPlayer sp && s.getItem() instanceof Drinks&&s.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getBooleanOr("nadya_brewed",false)){
            int count=0;
            for(String n:new String[]{"matcha","tea","bubble_tea","cocoa"}){
                if(s.is(Core.item(n)))sp.addTag("brewed_"+n);
                if(sp.getTags().contains("brewed_"+n))count++;
            }
            if(count==4)Core.win(sp,18);
            net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,s,t->t.remove("nadya_brewed"));
        }
    }
}
