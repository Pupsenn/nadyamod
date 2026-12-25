package me.vitalevich.client.mixin;

import me.vitalevich.client.geo.GeoRuntime;
import me.vitalevich.client.geo.GeoVisualRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Preserve all original renderer registrations. Replace only a typed entity whose model is fully ready. */
@Mixin(EntityRenderDispatcher.class)
abstract class NadyaGeoDispatch {
    @ModifyArg(method="onResourceManagerReload",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/entity/EntityRenderers;createEntityRenderers(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Ljava/util/Map;"))
    private EntityRendererProvider.Context nadyaModelContext(EntityRendererProvider.Context context) {
        GeoRuntime.captureContext(context);return context;
    }
    @Inject(method="getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",at=@At("HEAD"),cancellable=true)
    private void nadyaEntityRenderer(Entity entity,CallbackInfoReturnable<EntityRenderer<?,?>> ci) {
        var replacement=GeoRuntime.replacement(entity);
        if(replacement!=null)ci.setReturnValue(replacement);
    }
    @Inject(method="getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",at=@At("HEAD"),cancellable=true)
    private void nadyaStateRenderer(EntityRenderState state,CallbackInfoReturnable<EntityRenderer<?,?>> ci) {
        if(state instanceof GeoVisualRenderer.State geoState){
            ci.setReturnValue(geoState.renderer);
        }
    }
}
