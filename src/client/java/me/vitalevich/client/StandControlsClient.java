package me.vitalevich.client;

import com.mojang.blaze3d.platform.InputConstants;
import me.vitalevich.StandGuide;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import me.vitalevich.Stands;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The local status HUD is separate from stand rendering. A hidden model never hides the owner's instructions. */
public final class StandControlsClient {
    private StandControlsClient(){}
    private static Stands.Status status;
    private static KeyMapping[] keys;
    private static final StandKeyEdges edges=new StandKeyEdges();
    private static Object connection,world;
    private static int clock,received;
    public static void init(KeyMapping[] registered){
        keys=registered;
        ClientPlayNetworking.registerGlobalReceiver(Stands.Status.TYPE,(packet,ctx)->{
            Minecraft mc=ctx.client();if(mc.level==null||mc.player==null)return;
            if(world!=mc.level||connection!=mc.getConnection())reset(mc);
            if(packet.standId()<-1||packet.standId()>=StandGuide.ALL.size()||packet.active()<0||packet.active()>1||packet.cooldown()<0||packet.cooldown()>1200||packet.lastAction()<-1||packet.lastAction()>3||packet.lastResult()<0||packet.lastResult()>1)return;
            status=packet;received=clock;
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc->{if(world!=mc.level||connection!=mc.getConnection())reset(mc);if(mc.level!=null&&!mc.isPaused())clock++;});
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->reset(mc));
    }
    private static void reset(Minecraft mc){status=null;clock=received=0;world=mc.level;connection=mc.getConnection();edges.clear();}
    public static Stands.Status localStatus(){return clock-received<=60?status:null;}
    private static boolean eligible(Minecraft mc){return keys!=null&&mc.player!=null&&mc.level!=null&&mc.getConnection()!=null&&mc.screen==null&&mc.player.isAlive()&&!mc.player.isSpectator()&&!mc.isPaused();}
    private static int match(InputConstants.Key input){
        int matched=-1;
        if(keys==null)return matched;
        for(int i=0;i<4;i++){
            var bound=keys[i].isUnbound()?null:KeyBindingHelper.getBoundKeyOf(keys[i]);edges.bind(i,bound);
            if(matched<0&&bound!=null&&bound.equals(input))matched=i;
        }
        return matched;
    }
    public static void onVanillaSet(InputConstants.Key input,boolean pressed){
        if(keys==null)return;Minecraft mc=Minecraft.getInstance();if(mc==null)return;if(world!=mc.level||connection!=mc.getConnection())reset(mc);
        if(!eligible(mc)){edges.clear();return;}edges.set(match(input),pressed);
    }
    public static void onVanillaClick(InputConstants.Key input){
        if(keys==null)return;Minecraft mc=Minecraft.getInstance();if(mc==null)return;if(!eligible(mc)||world!=mc.level||connection!=mc.getConnection()){edges.clear();return;}
        edges.click(match(input));
    }
    public static void clearKeyEdges(){edges.clear();}
    static KeyMapping mapping(int action){return keys[action];}
    public static void tickInput(Minecraft mc){
        if(keys==null)return;
        if(world!=mc.level||connection!=mc.getConnection())reset(mc);
        // Drain vanilla's counters even when another control shares the binding.
        // Only our observed physical edges may send a stand packet, never both paths.
        for(int i=0;i<4;i++){var bound=keys[i].isUnbound()?null:KeyBindingHelper.getBoundKeyOf(keys[i]);edges.bind(i,bound);while(keys[i].consumeClick()){} }
        if(!eligible(mc)){edges.clear();return;}
        int actions=edges.drain();for(int i=0;i<4;i++)if((actions&(1<<i))!=0)press(i);
    }
    public static void press(int action){
        if(StandGuide.actionName(action)==null)return;Minecraft mc=Minecraft.getInstance();if(mc.player==null||mc.getConnection()==null)return;
        if(ClientPlayNetworking.canSend(Stands.Input.TYPE))ClientPlayNetworking.send(new Stands.Input(action));
        else mc.getConnection().sendCommand("stand "+StandGuide.actionName(action)); // Compatible previous server versions.
    }
    private static String key(int action){return keys!=null&&action>=0&&action<keys.length?keys[action].getTranslatedKeyMessage().getString():"?";}
    private static String fit(Minecraft mc,String s,int max){while(s.length()>3&&mc.font.width(s)>max)s=s.substring(0,s.length()-1);return s;}
    public static void hud(GuiGraphics g){
        Minecraft mc=Minecraft.getInstance();Stands.Status current=localStatus();if(current==null||!StandGuide.validId(current.standId()))return;
        var entry=StandGuide.get(current.standId());boolean active=current.active()==1;
        int remaining=Math.max(0,current.cooldown()-Math.max(0,clock-received));
        String first=entry.name()+" • "+(!active?"не призван":remaining>0?"Перезарядка: "+((remaining+19)/20)+" с":"Готов");
        String second=active?StandGuide.statusHint(current.standId(),current.flags()):key(StandGuide.SUMMON)+" — призвать стенд";
        String controls=active?key(StandGuide.USE)+" — способность"+(StandGuide.extraAvailable(current.standId())?" · "+key(StandGuide.EXTRA)+" — доп.":"")+" · "+key(StandGuide.INFO)+" — справка":key(StandGuide.INFO)+" — справка";
        int w=g.guiWidth(),h=g.guiHeight(),max=Math.max(20,w-16);String[] lines={fit(mc,first,max),fit(mc,second,max),fit(mc,controls,max)};
        int width=java.util.Arrays.stream(lines).mapToInt(mc.font::width).max().orElse(0),y=Math.max(4,h-107),x=Math.max(4,w/2-width/2);
        g.fill(x-4,y-3,x+width+4,y+29,0xc0221732);
        for(int i=0;i<lines.length;i++)g.drawString(mc.font,lines[i],w/2-mc.font.width(lines[i])/2,y+i*10,i==0?0xffe6c6ff:0xffe5e3eb);
    }
}
