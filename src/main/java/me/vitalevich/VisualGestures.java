package me.vitalevich;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Explicit server-side animation cues; no inferred private tags or chat parsing on the client. */
public final class VisualGestures {
    public record VisualGesture(int entityId,String state) implements CustomPacketPayload {
        public static final Type<VisualGesture> TYPE=new Type<>(Core.id("visual_gesture"));
        @Override public Type<VisualGesture> type(){return TYPE;}
    }
    public static void init(){PayloadTypeRegistry.playS2C().register(VisualGesture.TYPE,
        StreamCodec.composite(ByteBufCodecs.INT,VisualGesture::entityId,ByteBufCodecs.stringUtf8(32),VisualGesture::state,VisualGesture::new));}
    public static void emit(Entity entity,String state){
        if(!(entity.level() instanceof ServerLevel level))return;
        for(var viewer:level.players())if(viewer.distanceTo(entity)<=64&&ServerPlayNetworking.canSend(viewer,VisualGesture.TYPE))
            ServerPlayNetworking.send(viewer,new VisualGesture(entity.getId(),state));
    }
}
