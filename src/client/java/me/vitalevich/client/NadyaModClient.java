package me.vitalevich.client;

import java.util.*;
import me.vitalevich.Core;
import me.vitalevich.NadyaMoments;
import me.vitalevich.PlayerPose;
import me.vitalevich.client.geo.GeoRuntime;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;

public final class NadyaModClient implements ClientModInitializer {
    private static final String[] ops={"summon","use","extra","info","pose"};
    private static final int[] codes={GLFW.GLFW_KEY_R,GLFW.GLFW_KEY_Z,GLFW.GLFW_KEY_X,GLFW.GLFW_KEY_C,GLFW.GLFW_KEY_RIGHT_BRACKET};
    private final KeyMapping[] keys=new KeyMapping[5];
    private record Pose(int choice,int expires){}
    private static final Map<Integer,Pose> poses=new HashMap<>();
    private static Object world;
    private static int clock;
    private static Object connection;
    private static final Set<Integer> bosses=new HashSet<>();
    private static final int[] colors={0xffdb6399,0xff9073ec,0xff55cba2,0xffff995a};
    private static int color;
    private static int gaze,stare=-1,flash;
    private static net.minecraft.world.phys.Vec3 gazePosition;
    private static final Random random=new Random();

    public void onInitializeClient(){
        EconomyClient.init();
        ShopPresentation.init();
        EmbroideryClient.init();
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(me.vitalevich.StandArtifacts.BALL,net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        PetsClient.init();
        LiteratureClient.init(); for(int i=0;i<5;i++)
            keys[i]=KeyBindingHelper.registerKeyBinding(new KeyMapping("key.nadyamod."+ops[i],codes[i],"NadyaMod"));
        StandControlsClient.init(keys);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayNetworking.registerGlobalReceiver(PlayerPose.Visual.TYPE,(msg,ctx)->{
            if(ctx.client().level==null)return;
            if(world!=ctx.client().level)reset(ctx.client());
            if(!VisualState.validPose(msg.pose())||msg.remaining()<=0)poses.remove(msg.entityId());
            else{
                poses.put(msg.entityId(),new Pose(msg.pose(),clock+Math.min(72,msg.remaining())));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(NadyaMoments.Reaction.TYPE,(msg,ctx)->{
            if(ctx.client().player==null||ctx.client().level==null||msg.kind()<0||msg.kind()>3)return;
            if(world!=ctx.client().level)reset(ctx.client());
            voice(msg.kind());
            if(msg.kind()==3){
                flash=60;color=colors[random.nextInt(colors.length)];
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->reset(mc));
        HudRenderCallback.EVENT.register((g,t)->hud(g));
    }
    private static boolean inspectTestHeadwear;
    /** Screenshot-only inspection of headwear through the existing blur postprocess. Never active in normal play. */
    public static void inspectTestHeadwear(boolean enabled){if(System.getProperty("fabric.client.gametest")!=null)inspectTestHeadwear=enabled;}
    public static boolean blur(){
        if(inspectTestHeadwear)return false;
        var mc=Minecraft.getInstance();
        return mc.player!=null&&mc.level!=null&&!mc.player.isSpectator()&&mc.player.isAlive()
            &&!mc.player.getItemBySlot(EquipmentSlot.HEAD).is(Core.item("glasses"));
    }
    public static int sky(){return bosses.isEmpty()?0:color;}
    public static int pose(int id){var p=poses.get(id);return p!=null&&p.expires()>clock?p.choice():-1;}
    public static boolean posing(int id){return pose(id)>=0;}
    /** Legacy client visual hook; accomplishments are now granted exclusively by the server. */
    public static void trigger(int n){}
    private static final Map<String,Integer> soundTestCalls=new HashMap<>();
    public static int testSoundCalls(String key){return soundTestCalls.getOrDefault(key,0);}
    public static void sound(String key,SoundEvent fallback){
        var sm=Minecraft.getInstance().getSoundManager();
        var id=Core.id(key);
        sm.play(SimpleSoundInstance.forUI(sm.getSoundEvent(id)==null?fallback:SoundEvent.createVariableRangeEvent(id),1f));
        if(System.getProperty("fabric.client.gametest")!=null)soundTestCalls.merge(key,1,Integer::sum);
    }
    private static void voice(int n){
        String[] captions={"OH MY GOD!","HOLY!","OH NO!","NICE!"};
        sound("stand.joseph_react",SoundEvents.EXPERIENCE_ORB_PICKUP);
        Minecraft.getInstance().player.displayClientMessage(Component.literal(captions[n]),true);
    }
    private static boolean boar(Entity e){
        return e.getTags().contains("nadya_boar")||(e.getType()==EntityType.PIG||e.getType()==EntityType.GOAT)&&e.hasCustomName()
            &&e.getName().getString().equals("Дикий кабан");
    }
    private static boolean boss(Entity e){
        // Vanilla does not replicate command tags. BossSystem also sets synchronized names.
        return boar(e)||e.getTags().contains("nadya_karalyunets")
            ||e.getType()==EntityType.VILLAGER&&e.hasCustomName()&&e.getName().getString().equals("Каралюнец")
            ||e.getType()==EntityType.WITHER||e.getType()==EntityType.ENDER_DRAGON;
    }
    private static void reset(Minecraft mc){
        connection=mc.getConnection();world=mc.level;bosses.clear();poses.clear();soundTestCalls.clear();inspectTestHeadwear=false;
        gaze=flash=color=0;stare=-1;gazePosition=null;
    }
    private void tick(Minecraft mc){
        var p=mc.player;
        if(connection!=mc.getConnection()||world!=mc.level)reset(mc);
        StandControlsClient.tickInput(mc);
        if(p==null||mc.level==null||mc.isPaused()){while(keys[4].consumeClick()){}return;}
        clock++;
        if(flash>0)flash--;
        poses.entrySet().removeIf(e->e.getValue().expires()<=clock);
        if(mc.screen==null&&p.isAlive()){
            while(keys[4].consumeClick())if(ClientPlayNetworking.canSend(PlayerPose.Request.TYPE))mc.setScreen(new PoseWheel());
        }else while(keys[4].consumeClick()){}
        int id=mc.screen==null&&mc.hitResult instanceof EntityHitResult h&&h.getEntity() instanceof Player other
            &&other!=p?other.getId():-1;
        var here=p.position();
        boolean still=gazePosition!=null&&gazePosition.distanceToSqr(here)<.0001;
        gazePosition=here;
        gaze=id<0||!still?0:id==stare?gaze+1:1;stare=id;
        if(gaze==100){trigger(146);sound("menacing",SoundEvents.ENDERMAN_STARE);}

        if(clock%4!=0)return;
        Set<Integer> current=new HashSet<>();
        for(var e:mc.level.entitiesForRendering()){
            if(!e.isAlive()||!boss(e)||e.distanceTo(p)>(e.getType()==EntityType.ENDER_DRAGON?160:48))continue;
            current.add(e.getId());
        }
        // Already-present bosses still tint the sky, but only a verified server appearance triggers flash/voice.
        if(!current.isEmpty()&&color==0)color=colors[random.nextInt(colors.length)];
        if(current.isEmpty()&&flash==0)color=0;
        bosses.clear();bosses.addAll(current);
    }
    private static void hud(GuiGraphics g){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||mc.options.hideGui||p.isSpectator())return;
        int w=g.guiWidth(),h=g.guiHeight();
        var b=p.level().getScoreboard();var obj=b.getObjective("nadya_stress");
        if(obj!=null){
            var value=b.getPlayerScoreInfo(p,obj);
            int stress=value==null?0:Math.clamp(value.value(),0,100);
            int x=w/2+10,y=h-(p.isUnderWater()||p.getAirSupply()<p.getMaxAirSupply()||p.isPassenger()?63:49);
            g.fill(x-1,y-1,x+82,y+6,0xc01a1226);
            for(int i=0;i<10;i++){
                int a=x+8*i;
                g.fill(a,y,a+7,y+5,0xff503e56);
                int fill=(Math.clamp(stress-i*10,0,10)*7+9)/10;
                if(fill>0)g.fill(a,y,a+fill,y+5,stress>=90?0xffff485d:0xffe887ce);
            }
            if(stress>0)g.drawString(mc.font,"Кортизол "+stress,x,y-10,0xffffcee9);
        }
        StandControlsClient.hud(g);
        if(gaze>=100||flash>0){
            g.pose().pushMatrix();g.pose().scale(2f,2f);
            int a=(int)(2*Math.sin(clock*.45));
            g.drawString(mc.font,"ゴゴ",6+a,h/5,0xffd675ff);
            g.drawString(mc.font,"ゴゴ",w/2-26-a,h/6,0xffd675ff);
            g.pose().popMatrix();
        }
    }
}


