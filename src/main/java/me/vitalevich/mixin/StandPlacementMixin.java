package me.vitalevich.mixin;

import me.vitalevich.Stands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class StandPlacementMixin {
    @Inject(method="place",at=@At("RETURN"))
    private void nadyaPlaced(BlockPlaceContext context,CallbackInfoReturnable<InteractionResult> ci){
        if(context.getPlayer() instanceof ServerPlayer p&&ci.getReturnValue().consumesAction()&&
                p.level().getBlockState(context.getClickedPos()).is(((BlockItem)(Object)this).getBlock()))
            Stands.recordPlacement(p,context.getClickedPos());
    }
}
