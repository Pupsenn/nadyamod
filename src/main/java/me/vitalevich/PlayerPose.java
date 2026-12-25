package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;

/** Server-authoritative temporary poses, with explicit start, stop and late-viewer synchronization. */
public final class PlayerPose {
    public record Request(int pose) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(Core.id("pose_request"));
        @Override public Type<Request> type(){return TYPE;}
    }
    public record Visual(int entityId,int pose,int remaining) implements CustomPacketPayload {
        public static final Type<Visual> TYPE=new Type<>(Core.id("pose_visual"));
        @Override public Type<Visual> type(){return TYPE;}
    }
    private record Pose(int choice,ServerLevel world,long expires){}
    private static final Map<ServerPlayer,Pose> active=new WeakHashMap<>();
    public static boolean validChoice(int pose){return pose>=-1&&pose<3;}
    public static boolean posing(ServerPlayer p){Pose st=active.get(p);return st!=null&&st.world==p.level()&&st.expires>p.level().getGameTime()&&p.isAlive()&&!p.isSpectator();}
    private static void send(ServerPlayer p,int pose,int remaining){
        for(var viewer:p.level().players())if((viewer==p||viewer.distanceTo(p)<=64)&&ServerPlayNetworking.canSend(viewer,Visual.TYPE))
            ServerPlayNetworking.send(viewer,new Visual(p.getId(),pose,remaining));
    }
    public static boolean request(ServerPlayer p,int pose){
        if(!validChoice(pose)||!p.isAlive()||p.isSpectator()||Stands.frozen(p))return false;
        if(pose<0){if(active.remove(p)!=null)send(p,-1,0);return true;}
        if(posing(p))return false;
        active.put(p,new Pose(pose,p.level(),p.level().getGameTime()+72));
        send(p,pose,72);Core.win(p,147);Core.sound(p,"stand.pose");return true;
    }
    public static void init(){
        PayloadTypeRegistry.playC2S().register(Request.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Request::pose,Request::new));
        PayloadTypeRegistry.playS2C().register(Visual.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Visual::entityId,ByteBufCodecs.INT,Visual::pose,ByteBufCodecs.INT,Visual::remaining,Visual::new));
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE,(packet,ctx)->request(ctx.player(),packet.pose()));
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{active.remove(h.player);});
        ServerTickEvents.END_WORLD_TICK.register(level->{
            for(var p:level.players()){
                Pose st=active.get(p);if(st==null)continue;
                if(!posing(p)){active.remove(p);send(p,-1,0);continue;}
                if(level.getGameTime()%20==0)send(p,st.choice,(int)Math.min(72,st.expires-level.getGameTime()));
            }
        });
    }
}
