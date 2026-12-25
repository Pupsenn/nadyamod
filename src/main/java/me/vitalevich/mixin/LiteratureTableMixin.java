package me.vitalevich.mixin;

import java.util.List;
import me.vitalevich.Literature;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(EnchantmentMenu.class)
abstract class LiteratureTableMixin {
    @Shadow @Final private ContainerLevelAccess access;
    @Shadow @Final private Container enchantSlots;

    // Slot zero lets vanilla consume exactly one lapis and one level.
    @Inject(method="slotsChanged",at=@At("TAIL"))
    private void nadya$offer(Container container,CallbackInfo ci){
        if(container!=enchantSlots)return;
        var menu=(EnchantmentMenu)(Object)this;
        access.execute((level,pos)->{
            var ra=level.registryAccess();
            var offer=Literature.offer(ra,container.getItem(0),menu.getEnchantmentSeed());
            if(offer==null)return;
            menu.costs[0]=1;
            menu.enchantClue[0]=ra.lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap().getId(offer.enchantment());
            menu.levelClue[0]=1;
            menu.broadcastChanges();
        });
    }

    @Inject(method="getEnchantmentList",at=@At("HEAD"),cancellable=true)
    private void nadya$list(RegistryAccess ra,ItemStack stack,int slot,int cost,
                             CallbackInfoReturnable<List<EnchantmentInstance>> ci){
        if(slot!=0)return;
        var offer=Literature.offer(ra,stack,((EnchantmentMenu)(Object)this).getEnchantmentSeed());
        if(offer!=null)ci.setReturnValue(List.of(offer));
    }
}
