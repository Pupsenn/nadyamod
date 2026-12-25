package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
    private static class State {
        Vec3 last;
        int gaze,target=-1,diamonds=-1;
        long poseUntil;
        boolean falling;
        final Set<Integer> bosses=new HashSet<>();
    }
    private static State state(ServerPlayer player){return states.computeIfAbsent(player,k->new State());}
    public static boolean pose(ServerPlayer p){
        if(!p.isAlive()||p.isSpectator()||Stands.frozen(p))return false;
        var s=state(p);long now=p.level().getGameTime();
        if(s.poseUntil>now)return false;
        s.poseUntil=now+72;Core.win(p,147);return true;
    }
    private static boolean posing(ServerPlayer p){return state(p).poseUntil>p.level().getGameTime();}
    public static void reaction(ServerPlayer p,int n){
        if(n<0||n>3)return;
        p.addTag("nadya.joseph."+n);
        for(int i=0;i<4;i++)if(!p.getTags().contains("nadya.joseph."+i))return;
        Core.win(p,153);
    }
    public static void init(){
        ServerTickEvents.END_WORLD_TICK.register(level->{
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
                        if(!s.bosses.contains(boss.getId())&&p.hasLineOfSight(boss)){Core.win(p,145);reaction(p,3);}
                    }
                    if(!current.isEmpty()&&(BossSystem.fightingAny(p)||level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(32),e->e.getType()==EntityType.WITHER||e.getType()==EntityType.ENDER_DRAGON).stream().anyMatch(LivingEntity::isAlive)))Core.win(p,150);
                    s.bosses.clear();s.bosses.addAll(current);
                }
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{if(e instanceof ServerPlayer p)Core.win(p,151);});
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
            for(String tag:old.getTags())if(tag.startsWith("nadya.joseph."))next.addTag(tag);
        });
    }
}
