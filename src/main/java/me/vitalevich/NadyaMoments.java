package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Server validates the accomplishments rather than trusting a client-supplied number. */
public final class NadyaMoments {
    private static final Map<ServerPlayer,State> states=new WeakHashMap<>();
    private static final Map<LivingEntity,Long> appearances=new WeakHashMap<>();
    public record Reaction(int kind) implements CustomPacketPayload {
        public static final Type<Reaction> TYPE=new Type<>(Core.id("reaction"));
        @Override public Type<Reaction> type(){return TYPE;}
    }
    private static class State {
        Vec3 last;
        int gaze,target=-1,diamonds=-1;
        boolean falling;
        final Set<Integer> bosses=new HashSet<>();
    }
    private static State state(ServerPlayer player){return states.computeIfAbsent(player,k->new State());}
    public static boolean pose(ServerPlayer p){return PlayerPose.request(p,0);}
    private static boolean posing(ServerPlayer p){return PlayerPose.posing(p);}
    public static void reaction(ServerPlayer p,int n){
        if(n<0||n>3||!ServerPlayNetworking.canSend(p,Reaction.TYPE))return;
        ServerPlayNetworking.send(p,new Reaction(n));
        p.addTag("nadya.joseph."+n);
        for(int i=0;i<4;i++)if(!p.getTags().contains("nadya.joseph."+i))return;
        Core.win(p,153);
    }
    public static void init(){
        PayloadTypeRegistry.playS2C().register(Reaction.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Reaction::kind,Reaction::new));
        ServerEntityEvents.ENTITY_LOAD.register((entity,level)->{
            if(entity instanceof LivingEntity boss&&BossSystem.boss(boss)&&boss.addTag("nadya.appearance.seen"))appearances.put(boss,level.getGameTime()+160);
        });
        ServerTickEvents.END_WORLD_TICK.register(level->{
            appearances.entrySet().removeIf(x->x.getKey().level()==level&&(x.getKey().isRemoved()||x.getValue()<=level.getGameTime()));
            for(ServerPlayer p:level.players()){
                if(!p.isAlive()||p.isSpectator())continue;
                State s=state(p);
                Vec3 pos=p.position();boolean still=s.last!=null&&s.last.distanceToSqr(pos)<.0001;s.last=pos;
                if(still&&ProjectileUtil.getHitResultOnViewVector(p,e->e instanceof ServerPlayer&&e!=p,32) instanceof EntityHitResult hit&&p.hasLineOfSight(hit.getEntity())){
                    int target=hit.getEntity().getId();
                    s.gaze=target==s.target?s.gaze+1:1;s.target=target;
                    if(s.gaze==100)Core.win(p,146);
                }else{s.target=-1;s.gaze=0;}
                if(posing(p)){
                    for(var q:level.players())if(q!=p&&q.distanceTo(p)<=8&&posing(q)){Core.win(p,148);Core.win(q,148);}
                    if(BossSystem.posingAgainstRam(p))Core.win(p,155);
                }
                int diamonds=p.getInventory().countItem(Items.DIAMOND);
                if(s.diamonds>=0&&diamonds>s.diamonds)reaction(p,0);
                s.diamonds=diamonds;
                if(p.fallDistance>7&&!s.falling){s.falling=true;reaction(p,1);}
                if(p.onGround())s.falling=false;
                if(p.tickCount%4==0){
                    Set<Integer> current=new HashSet<>();
                    for(var boss:level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(48),BossSystem::boss)){
                        if(!boss.isAlive()||!p.hasLineOfSight(boss))continue;
                        current.add(boss.getId());
                        if(!s.bosses.contains(boss.getId())&&appearances.getOrDefault(boss,0L)>level.getGameTime()){
                            Core.win(p,145);reaction(p,3);p.displayClientMessage(Component.literal("§5ゴゴゴゴ"),true);
                        }
                    }
                    if(!current.isEmpty()&&BossSystem.fightingAny(p))Core.win(p,150);
                    s.bosses.clear();s.bosses.addAll(current);
                }
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{
            if(e instanceof ServerPlayer p&&!p.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DO_IMMEDIATE_RESPAWN)&&ServerPlayNetworking.canSend(p,Reaction.TYPE))Core.win(p,151);
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
            for(String tag:old.getTags())if(tag.startsWith("nadya.joseph."))next.addTag(tag);
        });
    }
}
