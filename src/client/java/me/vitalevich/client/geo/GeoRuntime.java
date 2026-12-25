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
    // Only the explicit client GameTest/debug mode captures frame evidence, not normal play.
    private static final boolean CAPTURE_RENDER=System.getProperty("fabric.client.gametest")!=null||Boolean.getBoolean("nadya.renderQA");
    private static final Map<Integer,RenderWitness> entityWitness=new HashMap<>(),standWitness=new HashMap<>();
    private static Object bakedModels, bakedAnimations, resourceManager;
    private static ClientLevel world;
    private static int clock, event;
    private static final int TIMEOUT = 60;
    private GeoRuntime() {}

    public record StandVisual(int standId,int action,int cooldown,int received,int event,int gestureUntil) {}
    public record Gesture(String state,long event,int expires) {}
    public record RenderWitness(String assetId,String state,long event,int frames,int tick,int bones,long poseHash) {}
    static boolean capturesRender(){return CAPTURE_RENDER;}
    public static RenderWitness renderWitness(int entityId,boolean stand){return (stand?standWitness:entityWitness).get(entityId);}
    static void rendered(int entityId,boolean stand,String assetId,String state,long serial,int bones,long poseHash){
        if(!CAPTURE_RENDER||entityId<0||bones<=0)return;
        var map=stand?standWitness:entityWitness;var old=map.get(entityId);
        int frames=old!=null&&old.assetId.equals(assetId)?old.frames+1:1;
        map.put(entityId,new RenderWitness(assetId,state,serial,frames,clock,bones,poseHash));
    }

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
                entityWitness.keySet().removeIf(id->world.getEntity(id)==null);standWitness.keySet().removeIf(id->!stands.containsKey(id));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->resetWorld(null));
        WorldRenderEvents.AFTER_ENTITIES.register(GeoRuntime::renderStands);
    }

    private static void resetWorld(ClientLevel next) {
        world=next; stands.clear();gestures.clear();entityWitness.clear();standWitness.clear();clock=event=0;
        replacements.clear();standRenderers.clear();
    }

    static void receive(int entityId,int standId,int action,int cooldown) {
        StandVisual old=stands.get(entityId);
        if(standId<0){
            // No other viewer may retain a hidden/revoked stand. Only the local owner may finish
            // its already-known dismiss animation; refreshes must not prolong or restart it.
            var owner=Minecraft.getInstance().player;
            if(owner!=null&&owner.getId()==entityId&&owner.isAlive()&&old!=null){
                String previous=GeoAssetContract.standAsset(old.standId());
                if(old.action()==4&&clock<old.gestureUntil())return;
                if(old.action()!=4&&previous!=null&&assetsReady(previous)&&animationStates(previous).contains("dismiss")){
                    stands.put(entityId,new StandVisual(old.standId(),4,Math.max(0,cooldown),clock,++event,clock+30));return;
                }
            }
            stands.remove(entityId);return;
        }
        if (GeoAssetContract.standAsset(standId)==null || GeoAssetContract.action(action)==null) return;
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
    public static boolean readyFor(String assetId){return assetId!=null&&assetsReady(assetId);}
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
            // Place the model in the owner's peripheral view; try the opposite side if a wall
            // obstructs the preferred position, rather than drawing through blocks.
            float yaw=player.getYRot()*Mth.DEG_TO_RAD;
            Vec3 base=new Vec3(Mth.lerp(partial,player.xo,player.getX()),Mth.lerp(partial,player.yo,player.getY()),Mth.lerp(partial,player.zo,player.getZ()));
            double dx=0,dz=0;boolean placed=false;
            for(double side:new double[]{.70,-.70,0}){
                double forward=player==mc.player?1.30:.85;
                dx=Math.cos(yaw)*side-Math.sin(yaw)*forward;dz=Math.sin(yaw)*side+Math.cos(yaw)*forward;
                Vec3 middle=base.add(dx,.95,dz);
                if(world.clip(new ClipContext(player.getEyePosition(partial),middle,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()==HitResult.Type.MISS){placed=true;break;}
            }
            if(!placed)continue;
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
