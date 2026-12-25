package me.vitalevich.mixin;
import me.vitalevich.*;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.item.alchemy.PotionBrewing.class)
abstract class BrewingMixin {
    @Inject(method="isIngredient",at=@At("HEAD"),cancellable=true)
    private void ingredient(ItemStack a,CallbackInfoReturnable<Boolean> c){
        if(Drinks.ingredient(a))c.setReturnValue(true);
    }
    @Inject(method="hasMix",at=@At("HEAD"),cancellable=true)
    private void has(ItemStack b,ItemStack a,CallbackInfoReturnable<Boolean> c){
        if(Drinks.result(b,a)!=null)c.setReturnValue(true);
    }
    @Inject(method="mix",at=@At("HEAD"),cancellable=true)
    private void mix(ItemStack a,ItemStack b,CallbackInfoReturnable<ItemStack> c){
        String n=Drinks.result(b,a);
        if(n!=null){
            c.setReturnValue(new ItemStack(Core.item(n)));
        }
    }
}
