package me.vitalevich.client;

import java.util.*;
import me.vitalevich.Core;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;

public final class NadyaModClient implements ClientModInitializer {
    private static final String[] ops={"summon","use","extra","info","pose"};
    private static final int[] codes={GLFW.GLFW_KEY_R,GLFW.GLFW_KEY_Z,GLFW.GLFW_KEY_X,GLFW.GLFW_KEY_C,GLFW.GLFW_KEY_RIGHT_BRACKET};
    private final KeyMapping[] keys=new KeyMapping[5];
    private static final Map<Integer,Integer> poses=new HashMap<>();
    private static final Map<Integer,Integer> signals=new HashMap<>();
    private static final Set<Integer> sent=new HashSet<>();
    private static int clock;
    private static Object connection;
    private static final Set<Integer> bosses=new HashSet<>();
    private static final int[] colors={0xffdb6399,0xff9073ec,0xff55cba2,0xffff995a};
    private static int color;
    private static int gaze,stare=-1,flash,voiceMask,diamonds,poseAt=-1000;
    private static boolean falling,broken;
    private static final Random random=new Random();

    public void onInitializeClient(){
        EconomyClient.init();
        EmbroideryClient.init();
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(me.vitalevich.StandArtifacts.BALL,net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        PetsClient.init();
        LiteratureClient.init(); for(int i=0;i<5;i++)
            keys[i]=KeyBindingHelper.registerKeyBinding(new KeyMapping("key.nadyamod."+ops[i],codes[i],"NadyaMod"));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudRenderCallback.EVENT.register((g,t)->hud(g));
    }
    public static boolean blur(){
        var mc=Minecraft.getInstance();
        return mc.player!=null&&mc.level!=null&&!mc.player.isSpectator()&&mc.player.isAlive()
            &&!mc.player.getItemBySlot(EquipmentSlot.HEAD).is(Core.item("glasses"));
    }
    public static int sky(){return bosses.isEmpty()?0:color;}
    public static boolean posing(int id){return poses.getOrDefault(id,0)>clock;}
    public static void trigger(int n){
        var c=Minecraft.getInstance().getConnection();
        if(c!=null&&n==147)c.sendCommand("nadya_trigger 147");
    }
    public static void sound(String key,SoundEvent fallback){
        var sm=Minecraft.getInstance().getSoundManager();
        var id=Core.id(key);
        sm.play(SimpleSoundInstance.forUI(sm.getSoundEvent(id)==null?fallback:SoundEvent.createVariableRangeEvent(id),1f));
    }
    private static void voice(int n){
        String[] clips={"oh_my_god","holy","oh_no","nice"};
        String[] captions={"OH MY GOD!","HOLY!","OH NO!","NICE!"};
        sound("stand.joseph_react",SoundEvents.EXPERIENCE_ORB_PICKUP);
        Minecraft.getInstance().player.displayClientMessage(Component.literal(captions[n]),true);
        voiceMask|=1<<n;
        if(voiceMask==15)trigger(153);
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
    // A short off/main/off swing sequence is visible to nearby vanilla tracking clients.
    public static void swing(int id,boolean off){
        int prev=signals.getOrDefault(id,0);
        int dt=clock-Math.abs(prev);
        if(dt>=3&&dt<=9&&off&&prev<0){
            poses.put(id,clock+72);signals.remove(id);
        }else if(!off&&prev>0&&dt>=3&&dt<=9)signals.put(id,-clock);
        else if(off)signals.put(id,clock);
        else signals.remove(id);
    }
    private void tick(Minecraft mc){
        var p=mc.player;
        if(connection!=mc.getConnection()){
            connection=mc.getConnection();sent.clear();bosses.clear();poses.clear();signals.clear();
            gaze=flash=voiceMask=0;diamonds=-1;poseAt=-1000;falling=broken=false;
        }
        if(p==null||mc.level==null||mc.isPaused())return;
        clock++;
        if(flash>0)flash--;
        poses.values().removeIf(t->t<=clock);
        signals.values().removeIf(t->clock-Math.abs(t)>10);
        if(mc.screen==null&&p.isAlive()){
            for(int i=0;i<5;i++)while(keys[i].consumeClick()){
                if(i<4)p.connection.sendCommand("stand "+ops[i]);
                else if(clock-poseAt>=15){
                    poseAt=clock;poses.put(p.getId(),clock+82);
                    trigger(147);sound("stand.pose",SoundEvents.ARMOR_EQUIP_IRON.value());
                }
            }
            int dt=clock-poseAt;
            if(dt==0||dt==10)p.swing(InteractionHand.OFF_HAND);
            if(dt==5)p.swing(InteractionHand.MAIN_HAND);
        }
        int id=mc.screen==null&&mc.hitResult instanceof EntityHitResult h&&h.getEntity() instanceof Player other
            &&other!=p?other.getId():-1;
        gaze=id<0?0:id==stare?gaze+1:1;stare=id;
        if(gaze==100){trigger(146);sound("menacing",SoundEvents.ENDERMAN_STARE);}
        for(var other:mc.level.players())if(other!=p&&posing(other.getId())&&posing(p.getId()))trigger(148);
        int count=p.getInventory().countItem(Items.DIAMOND);
        if(diamonds>=0&&count>diamonds)voice(0);
        diamonds=count;
        if(p.fallDistance>7&&!falling){falling=true;voice(1);}
        if(p.onGround())falling=false;
        var held=p.getMainHandItem();
        if(broken&&held.isEmpty())voice(2);
        broken=held.isDamageableItem()&&held.getDamageValue()>=held.getMaxDamage()-1;
        if(clock%4!=0)return;
        Set<Integer> current=new HashSet<>();
        for(var e:mc.level.entitiesForRendering()){
            if(!e.isAlive()||!boss(e)||e.distanceTo(p)>(e.getType()==EntityType.ENDER_DRAGON?160:48))continue;
            current.add(e.getId());
            if(!bosses.contains(e.getId())){
                flash=60;color=colors[random.nextInt(colors.length)];
                voice(3);trigger(150);
            }
            if(boar(e)&&clock-poseAt<=20&&e.distanceTo(p)<5&&
                e.position().subtract(e.xo,e.yo,e.zo).dot(p.position().subtract(e.position()).normalize())>.25)trigger(155);
        }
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
        if(gaze>=100||flash>0){
            g.pose().pushMatrix();g.pose().scale(2f,2f);
            int a=(int)(2*Math.sin(clock*.45));
            g.drawString(mc.font,"ゴゴ",6+a,h/5,0xffd675ff);
            g.drawString(mc.font,"ゴゴ",w/2-26-a,h/6,0xffd675ff);
            g.pose().popMatrix();
        }
    }
}


