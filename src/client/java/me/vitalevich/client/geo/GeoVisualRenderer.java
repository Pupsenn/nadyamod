package me.vitalevich.client.geo;

import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animatable.processing.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.base.GeoRenderState;

/** A client-only visual replacement; never mutates the entity or its vanilla AI. */
public final class GeoVisualRenderer extends GeoReplacedEntityRenderer<GeoVisualRenderer.Actor, LivingEntity, GeoVisualRenderer.State> {
    private static final DataTicket<String> ACT = DataTicket.create("nadya_visual_action", String.class);
    private static final DataTicket<Integer> EVENT = DataTicket.create("nadya_visual_event", Integer.class);
    private final String assetId;
    private final boolean stand;

    public GeoVisualRenderer(EntityRendererProvider.Context context, String assetId, boolean stand) {
        super(context, new DefaultedEntityGeoModel<Actor>(ResourceLocation.fromNamespaceAndPath("nadyamod", assetId)), new Actor(assetId));
        this.assetId = assetId;
        this.stand = stand;
        this.shadowRadius = stand ? 0f : .45f;
    }

    void prune(IntPredicate stillPresent) { getAnimatable().cache.prune(stillPresent); }

    @Override protected State createBaseRenderState(LivingEntity entity) { return new State(this); }
    @Override public boolean shouldShowName(LivingEntity entity, double distance) { return !stand && super.shouldShowName(entity,distance); }

    @Override public void addRenderData(Actor actor, LivingEntity entity, State renderState) {
        String desired;
        int event = -1;
        if (stand) {
            var visual = GeoRuntime.standFor(entity.getId());
            desired = visual == null ? "idle" : GeoAssetContract.action(visual.action());
            event = visual == null ? -1 : visual.event();
        } else {
            var gesture = GeoRuntime.gestureFor(entity.getId());
            if (entity.isDeadOrDying()) desired = "death";
            else if (gesture != null) { desired = gesture.state(); event = gesture.event(); }
            else if (entity.hurtTime > 0) desired = "hurt";
            else if (entity.swinging) desired = "attack";
            else if (entity instanceof TamableAnimal tame && tame.isOrderedToSit()) desired = "sit";
            else if (entity.walkAnimation.speed() >= .65f) desired = "run";
            else if (entity.walkAnimation.speed() >= .015f) desired = "walk";
            else desired = "idle";
        }
        // Never ask GeckoLib to play a key missing from the author's loaded animation file.
        Set<String> loaded = GeoRuntime.animationStates(assetId);
        var state = GeoAssetContract.chooseState(assetId,desired,loaded);
        if ("idle".equals(state) && "run".equals(desired))
            state = GeoAssetContract.chooseState(assetId,"walk",loaded);
        renderState.addGeckolibData(ACT,state == null ? "idle" : state);
        renderState.addGeckolibData(EVENT,event);
    }

    public static final class State extends LivingEntityRenderState implements GeoRenderState {
        public final String assetId;
        public final GeoVisualRenderer renderer;
        private final GeoRenderState.Impl data = new GeoRenderState.Impl();
        State(GeoVisualRenderer renderer) { this.renderer = renderer; this.assetId = renderer.assetId; }
        @Override public <D> void addGeckolibData(DataTicket<D> ticket,D value) { data.addGeckolibData(ticket,value); }
        @Override public boolean hasGeckolibData(DataTicket<?> ticket) { return data.hasGeckolibData(ticket); }
        @Override public <D> D getGeckolibData(DataTicket<D> ticket) { return data.getGeckolibData(ticket); }
        @Override public <D> D getOrDefaultGeckolibData(DataTicket<D> ticket,D fallback) { return data.getOrDefaultGeckolibData(ticket,fallback); }
        @Override public Map<DataTicket<?>,Object> getDataMap() { return data.getDataMap(); }
    }

    private static final class PrunableCache extends SingletonAnimatableInstanceCache {
        PrunableCache(GeoAnimatable actor) { super(actor); }
        void prune(IntPredicate stillPresent) {
            managers.long2ObjectEntrySet().removeIf(entry->!stillPresent.test((int)entry.getLongKey()));
        }
    }

    static final class Actor implements GeoAnimatable {
        private final String assetId;
        private final PrunableCache cache = new PrunableCache(this);
        Actor(String assetId) { this.assetId = assetId; }
        @Override public AnimatableInstanceCache getAnimatableInstanceCache(){ return cache; }
        @Override public double getTick(Object entity){return entity instanceof LivingEntity living ? living.tickCount : 0;}
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
            int[] previousEvent = {-1};
            registrar.add(new AnimationController<Actor>("nadya", 2, test -> {
                String state = test.getDataOrDefault(ACT,"idle");
                int event = test.getDataOrDefault(EVENT,-1);
                if(event >= 0 && event != previousEvent[0]) test.resetCurrentAnimation();
                previousEvent[0] = event;
                RawAnimation raw = RawAnimation.begin();
                String key = GeoAssetContract.animationKey(assetId,state);
                if (GeoAssetContract.looping(state)) raw.thenLoop(key);
                else if (state.equals("death")) raw.thenPlayAndHold(key);
                else raw.thenPlay(key).thenLoop(GeoAssetContract.animationKey(assetId,"idle"));
                return test.setAndContinue(raw);
            }));
        }
    }
}
