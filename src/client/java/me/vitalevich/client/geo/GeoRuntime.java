package me.vitalevich.client.geo;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import me.vitalevich.Stands;
import me.vitalevich.VisualGestures;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import software.bernie.geckolib.cache.GeckoLibResources;
import software.bernie.geckolib.constant.DataTickets;

/** Resolves author assets lazily after GeckoLib bake; absent assets preserve the previous renderer. */
public final class GeoRuntime {
    private static EntityRendererProvider.Context context;
    private static final Map<String, GeoVisualRenderer> replacements = new HashMap<>();
    private static final Map<String, GeoVisualRenderer> standRenderers = new HashMap<>();
    private static final Map<String, Boolean> ready = new HashMap<>();
    private static final Map<String, Set<String>> animations = new HashMap<>();
    private static final Map<Integer, StandVisual> stands = new HashMap<>();
    private static final Map<Integer, Gesture> gestures = new HashMap<>();
    private static Object bakedModels, bakedAnimations, resourceManager;
    private static ClientLevel world;
    private static int clock, event;
    private static final int TIMEOUT = 60;
    private GeoRuntime() {}

    public record StandVisual(int standId,int action,int cooldown,int received,int event,int gestureUntil) {}
    public record Gesture(String state,long event,int expires) {}

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(Stands.Visual.TYPE,(payload,ctx)->{
            if (ctx.client().level == null) return;
            if (ctx.client().level != world) resetWorld(ctx.client().level);
            receive(payload.entityId(),payload.standId(),payload.action(),payload.cooldown());
        });
        ClientPlayNetworking.registerGlobalReceiver(VisualGestures.VisualGesture.TYPE,(payload,ctx)->{
            if(ctx.client().level == null)return;
            if(ctx.client().level != world)resetWorld(ctx.client().level);
            notifyGesture(payload.entityId(),payload.state(),payload.event(),payload.remaining());
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if (mc.level != world) resetWorld(mc.level);
            if (world == null || mc.isPaused()) return;
            clock++;
            stands.entrySet().removeIf(x->clock-x.getValue().received()>TIMEOUT ||
                x.getValue().action()==4 && clock>=x.getValue().gestureUntil() ||
                !(world.getEntity(x.getKey()) instanceof Player));
            gestures.entrySet().removeIf(x->clock>=x.getValue().expires());
            if(clock%100==0){
                replacements.values().forEach(renderer->renderer.prune(id->world.getEntity(id)!=null));
                standRenderers.values().forEach(renderer->renderer.prune(id->stands.containsKey(id)));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->resetWorld(null));
        WorldRenderEvents.AFTER_ENTITIES.register(GeoRuntime::renderStands);
    }

    private static void resetWorld(ClientLevel next) {
        world=next; stands.clear();gestures.clear();clock=event=0;
        replacements.clear();standRenderers.clear();
    }

    static void receive(int entityId,int standId,int action,int cooldown) {
        if (standId < 0) { stands.remove(entityId); return; } // Access revocation is immediate.
        if (GeoAssetContract.standAsset(standId)==null || GeoAssetContract.action(action)==null) return;
        StandVisual old=stands.get(entityId);
        int serial=old==null?++event:old.event();
        int until=old==null?0:old.gestureUntil();
        if(action!=0){ serial=++event;until=clock+30; }
        else if(old!=null && old.standId()==standId && clock<old.gestureUntil()) action=old.action();
        else if(old==null || old.standId()!=standId){ serial=++event;until=0; }
        stands.put(entityId,new StandVisual(standId,action,Math.max(0,cooldown),clock,serial,until));
    }

    static StandVisual standFor(int entityId) { return stands.get(entityId); }
    static Gesture gestureFor(int entityId) {
        Gesture gesture=gestures.get(entityId);
        Entity entity=world==null?null:world.getEntity(entityId);
        String assetId=entity==null?null:asset(entity);
        return gesture!=null&&assetId!=null&&GeoAssetContract.states(assetId).contains(gesture.state())?gesture:null;
    }
    public static StandVisual localVisual(int entityId){return stands.get(entityId);}
    public static int clock(){return clock;}
    private static final String[] STAND_NAMES={"The World","King Crimson","Killer Queen","Bites the Dust","Crazy Diamond","Gold Experience","The Hand","Heaven’s Door","Made in Heaven","Sticky Fingers","Moody Blues","Paisley Park","Harvest","Pearl Jam","Wonder of U"};
    public static String displayName(int id){return id>=0&&id<STAND_NAMES.length?STAND_NAMES[id]:"";}
    public static void notifyGesture(int entityId,String state,long serial,int remaining) {
        if(world==null || state==null || state.length()>32 || remaining<=0)return;
        var entity=world.getEntity(entityId);
        String id=entity==null?null:asset(entity);
        if(id!=null&&!GeoAssetContract.states(id).contains(state))return;
        if(!GeoAssetContract.acceptsGesture(state))return;
        Gesture old=gestures.get(entityId);
        if(old!=null && serial<old.event())return;
        // A refresh of the same server event extends its lifetime but never restarts its animation.
        gestures.put(entityId,new Gesture(state,serial,clock+Math.min(remaining,1200)));
    }

    public static void captureContext(EntityRendererProvider.Context newContext) {
        context=newContext; replacements.clear();standRenderers.clear();clearAssets();
    }
    private static void clearAssets(){ready.clear();animations.clear();bakedModels=bakedAnimations=resourceManager=null;}
    private static void ensureCacheFresh() {
        var models=GeckoLibResources.getBakedModels(); var clips=GeckoLibResources.getBakedAnimations();
        var manager=Minecraft.getInstance().getResourceManager();
        if(models!=bakedModels || clips!=bakedAnimations || manager!=resourceManager){
            ready.clear(); animations.clear(); replacements.clear(); standRenderers.clear();
            bakedModels=models;bakedAnimations=clips;resourceManager=manager;
        }
    }
    private static ResourceLocation loc(String id) { return ResourceLocation.parse(id); }
    private static ResourceLocation bakeId(String assetId){return ResourceLocation.fromNamespaceAndPath("nadyamod","entity/"+assetId);}

    static Set<String> animationStates(String assetId) {
        ensureCacheFresh();
        return animations.computeIfAbsent(assetId,id->{
            var baked=GeckoLibResources.getBakedAnimations().get(bakeId(id));
            Set<String> found=new HashSet<>();
            if(baked!=null)for(String state:GeoAssetContract.states(id))
                if(baked.getAnimation(GeoAssetContract.animationKey(id,state))!=null) found.add(state);
            return Set.copyOf(found);
        });
    }
    private static boolean assetsReady(String assetId) {
        ensureCacheFresh();
        return ready.computeIfAbsent(assetId,id->{
            var bake=bakeId(id);
            boolean model=GeckoLibResources.getBakedModels().containsKey(bake);
            boolean anim=GeckoLibResources.getBakedAnimations().containsKey(bake);
            boolean idle=animationStates(id).contains("idle");
            if(!model || !anim || !idle)return false;
            var resource=Minecraft.getInstance().getResourceManager().getResource(loc(GeoAssetContract.textureFile(id)));
            if(resource.isEmpty())return false;
            try(var in=resource.get().open();NativeImage image=NativeImage.read(in)){
                return GeoAssetContract.ready(model,anim,idle,image.getWidth()>0 && image.getHeight()>0);
            }catch(IOException|RuntimeException invalid){return false;}
        });
    }

    private static String asset(Entity e) {
        String type=BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        // The special named bosses/NPCs are NoAI by construction. A normal nametagged
        // villager or goat must not inadvertently acquire the special model.
        String name=e instanceof Mob mob && mob.isNoAi() && e.hasCustomName() ? e.getCustomName().getString():null;
        return GeoAssetContract.entityAsset(type,name);
    }
    public static EntityRenderer<?,?> replacement(Entity e) {
        if(!(e instanceof LivingEntity))return null;
        return replacement(asset(e));
    }
    public static EntityRenderer<?,?> replacement(String assetId) {
        if(assetId==null || context==null || !assetsReady(assetId))return null;
        return replacements.computeIfAbsent(assetId,id->new GeoVisualRenderer(context,id,false));
    }

    private static void renderStands(WorldRenderContext ctx) {
        if(context==null || ctx.world()!=world || ctx.matrixStack()==null || ctx.consumers()==null)return;
        var mc=Minecraft.getInstance();var camera=ctx.camera().getPosition();
        float partial=ctx.tickCounter().getGameTimeDeltaPartialTick(false);
        PoseStack matrices=ctx.matrixStack();
        for(var entry:stands.entrySet()){
            if(!(world.getEntity(entry.getKey()) instanceof Player player) || !player.isAlive() || player.isSpectator())continue;
            if(player.position().distanceToSqr(camera)>48*48)continue;
            var visual=entry.getValue();String assetId=GeoAssetContract.standAsset(visual.standId());
            if(assetId==null || !assetsReady(assetId))continue;
            var renderer=standRenderers.computeIfAbsent(assetId,id->new GeoVisualRenderer(context,id,true));
            // In first person, stand is beside and slightly in front of its owner, so it remains visible.
            float yaw=player.getYRot()*Mth.DEG_TO_RAD;
            double dx=Math.cos(yaw)*.95-Math.sin(yaw)*.7;
            double dz=Math.sin(yaw)*.95+Math.cos(yaw)*.7;
            Vec3 base=new Vec3(Mth.lerp(partial,player.xo,player.getX()),Mth.lerp(partial,player.yo,player.getY()),Mth.lerp(partial,player.zo,player.getZ()));
            Vec3 middle=base.add(dx,.95,dz);
            if(world.clip(new ClipContext(player.getEyePosition(partial),middle,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()!=HitResult.Type.MISS)continue;
            matrices.pushPose();
            try {
                matrices.translate(base.x-camera.x+dx,base.y-camera.y+.15,base.z-camera.z+dz);
                var state=renderer.createRenderState(player,partial);
                int light=mc.getEntityRenderDispatcher().getPackedLightCoords(player,partial);
                state.addGeckolibData(DataTickets.PACKED_LIGHT,light);
                renderer.render(state,matrices,ctx.consumers(),light);
            }finally{matrices.popPose();}
        }
    }
}
