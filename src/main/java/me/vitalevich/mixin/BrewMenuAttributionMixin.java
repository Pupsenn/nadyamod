package me.vitalevich.mixin;

import java.util.List;
import me.vitalevich.BrewAttribution;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class BrewMenuAttributionMixin {
    @Unique private List<ItemStack> nadyaBrewBefore;
    @Inject(method="clicked",at=@At("HEAD"))
    private void nadyaBefore(int slot,int button,ClickType type,Player player,CallbackInfo ci){
        nadyaBrewBefore=null;var menu=(AbstractContainerMenu)(Object)this;
        if(menu instanceof BrewingStandMenu&&player instanceof ServerPlayer p&&p.containerMenu==menu&&menu.getSlot(0).container instanceof BrewingStandBlockEntity stand)
            nadyaBrewBefore=BrewAttribution.snapshot(stand);
    }
    @Inject(method="clicked",at=@At("RETURN"))
    private void nadyaAfter(int slot,int button,ClickType type,Player player,CallbackInfo ci){
        var before=nadyaBrewBefore;nadyaBrewBefore=null;if(before==null)return;
        var menu=(AbstractContainerMenu)(Object)this;
        if(menu instanceof BrewingStandMenu&&player instanceof ServerPlayer p&&p.containerMenu==menu&&menu.getSlot(0).container instanceof BrewingStandBlockEntity stand)
            BrewAttribution.changed(stand,before,p);
    }
}
