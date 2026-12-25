package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Server-side animation cues with serials and bounded durations for late-tracking viewers. */
public final class VisualGestures {
    public record VisualGesture(int entityId,String state,long event,int remaining) implements CustomPacketPayload {
        public static final Type<VisualGesture> TYPE=new Type<>(Core.id("visual_gesture"));
        @Override public Type<VisualGesture> type(){return TYPE;}
    }
    private record Cue(String state,long event,long expires){}
    private record Scheduled(String state,long due){}
    private static final Map<Entity,Cue> cues=new WeakHashMap<>();
    private static final Map<Entity,Scheduled> scheduled=new WeakHashMap<>();
    private static long sequence;
    public static void init(){
        PayloadTypeRegistry.playS2C().register(VisualGesture.TYPE,StreamCodec.composite(ByteBufCodecs.INT,VisualGesture::entityId,ByteBufCodecs.stringUtf8(32),VisualGesture::state,ByteBufCodecs.LONG,VisualGesture::event,ByteBufCodecs.INT,VisualGesture::remaining,VisualGesture::new));
        ServerTickEvents.END_WORLD_TICK.register(level->{
            if(!scheduled.isEmpty())for(var entry:List.copyOf(scheduled.entrySet())){
                Entity entity=entry.getKey();Scheduled next=entry.getValue();
                if(entity==null||entity.isRemoved()){scheduled.remove(entity);continue;}
                if(entity.level()!=level||next.due>level.getGameTime())continue;
                scheduled.remove(entity);emit(entity,next.state);
            }
            if(level.getGameTime()%20!=0)return;
            for(var entry:List.copyOf(cues.entrySet())){
                Entity entity=entry.getKey();Cue cue=entry.getValue();
                if(entity==null||entity.isRemoved()){cues.remove(entity);continue;}
                if(entity.level()!=level)continue;
                int remaining=remaining(entity,cue,level);
                if(remaining<=0){cues.remove(entity);continue;}
                broadcast(level,entity,cue,remaining);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{cues.clear();scheduled.clear();sequence=0;});
    }
    private static int remaining(Entity entity,Cue cue,ServerLevel level){
        if(cue.state.equals("stunned"))return entity.getTags().contains(BossSystem.STOP)?40:0;
        return(int)Math.max(0,Math.min(40,cue.expires-level.getGameTime()));
    }
    private static void broadcast(ServerLevel level,Entity entity,Cue cue,int remaining){
        for(var viewer:level.players())if(viewer.distanceTo(entity)<=64&&ServerPlayNetworking.canSend(viewer,VisualGesture.TYPE))
            ServerPlayNetworking.send(viewer,new VisualGesture(entity.getId(),cue.state,cue.event,remaining));
    }
    /** Delay only a visual cue, never the damage/movement/gameplay action itself. */
    static boolean hasScheduled(Entity entity){return scheduled.containsKey(entity);}
    static void emitAfter(Entity entity,String state,int ticks){
        if(entity.level() instanceof ServerLevel level&&ticks>0&&ticks<=30)scheduled.putIfAbsent(entity,new Scheduled(state,level.getGameTime()+ticks));
    }
    public static void emit(Entity entity,String state){
        if(!(entity.level() instanceof ServerLevel level))return;
        int duration=switch(state){case "ram_telegraph"->5;case "ram"->30;case "stunned"->40;case "grow"->5;default->30;};
        Cue cue=new Cue(state,++sequence,level.getGameTime()+duration);
        cues.put(entity,cue);broadcast(level,entity,cue,duration);
    }
}
