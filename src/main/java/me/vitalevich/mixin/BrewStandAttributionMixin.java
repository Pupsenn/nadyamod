package me.vitalevich.mixin;

import me.vitalevich.BrewAttribution;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BrewingStandBlockEntity.class)
abstract class BrewStandAttributionMixin {
    @Inject(method="doBrew",at=@At("HEAD"))
    private static void nadyaBrewStart(Level level,BlockPos pos,NonNullList<ItemStack> items,CallbackInfo ci){
        BrewAttribution.begin(level.getBlockEntity(pos) instanceof BrewingStandBlockEntity stand?stand:null);
    }
    @Inject(method="doBrew",at=@At("RETURN"))
    private static void nadyaBrewEnd(Level level,BlockPos pos,NonNullList<ItemStack> items,CallbackInfo ci){
        if(level instanceof ServerLevel l&&level.getBlockEntity(pos) instanceof BrewingStandBlockEntity stand)BrewAttribution.complete(l,stand);
        else BrewAttribution.begin(null);
    }
}
