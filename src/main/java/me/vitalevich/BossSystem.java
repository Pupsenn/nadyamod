package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

public final class BossSystem {
    static final String BOAR="nadya_boar", K="nadya_karalyunets", S="nadya_stress", STOP="nadya_stunned";
    static final String[] lines={
        "ГЛАВНОЕ ЛИСТОЧКИ НЕ ВЫРЫВАТЬ","ВЫ ТАКИЕ РАЗДРАЖИТЕЛЬНЫЕ",
        "МЕНЯ ТАК РАЗДРАЖАЕТ, КОГДА СТУДЕНТ МОЛЧИТ",
        "ЕСЛИ ОН МНЕ ГОВОРИТ, ЧТО НИЧЕГО НЕ ПОНЯЛ, ТО ЭТО КЛИНИКА",
        "ТЫ НИЧЕГО В ЖИЗНИ НЕ ДОБЬЁШЬСЯ",
        "ГОША, ТВОИ РОДИТЕЛИ НЕ ДУМАЛИ О ТОМ, ЧТОБЫ БРОСИТЬ ПОЛУЧЕНИЕ ВЫСШЕГО ОБРАЗОВАНИЯ",
        "ВЫ ПОКА ТУТ СИДИТЕ, ПАРНИ, ТАКИЕ КАК ВЫ НА ВОЙНЕ УМИРАЮТ"};
    static final Map<Mob,BossSystem> active=new HashMap<>();
    static final Map<ServerPlayer,Integer> sick=new WeakHashMap<>();
    final ServerBossEvent bar;
    Vec3 rush;
    int age;
    BossSystem(Mob m){
        bar=new ServerBossEvent(m.getName(),BossEvent.BossBarColor.RED,BossEvent.BossBarOverlay.PROGRESS);
    }
    public static boolean boss(Entity e){
        return e.getTags().contains(BOAR)||e.getTags().contains(K)
            ||e.getType()==EntityType.WITHER||e.getType()==EntityType.ENDER_DRAGON;
    }
    static ScoreAccess score(ServerPlayer p){
        var b=p.level().getScoreboard();
        return b.getOrCreatePlayerScore(p,b.getObjective(S));
    }
    public static int cortisol(ServerPlayer p){return score(p).get();}
    public static void calm(ServerPlayer p,int amount){
        score(p).set(Math.max(0,cortisol(p)-Math.max(0,amount)));
        if(cortisol(p)<100)sick.remove(p);
    }
    public static void init(){
        ServerLifecycleEvents.SERVER_STARTED.register(server->{
            var b=server.getScoreboard();
            var o=b.getObjective(S);
            if(o==null)o=b.addObjective(S,ObjectiveCriteria.DUMMY,Component.literal("Кортизол"),
                ObjectiveCriteria.RenderType.INTEGER,false,null);
            b.startTrackingObjective(o);
        });
        ServerPlayConnectionEvents.JOIN.register((h,s,server)->{
            var b=server.getScoreboard();
            b.getStartTrackingPackets(b.getObjective(S)).forEach(packet->h.send(packet));
            score(h.player);
        });
        ServerEntityEvents.ENTITY_LOAD.register((e,l)->{
            if(e instanceof Mob m && boss(m) && (m.getTags().contains(K)||m.getTags().contains(BOAR)))
                active.put(m,new BossSystem(m));
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((e,l)->{
            if(e instanceof Mob g&&giants.remove(g)!=null){var s=g.getAttribute(Attributes.SCALE);s.setBaseValue(s.getBaseValue()/5);}
            var a=active.remove(e);
            if(a!=null)a.bar.removeAllPlayers();
        });
        ServerTickEvents.END_WORLD_TICK.register(BossSystem::tick);
        UseEntityCallback.EVENT.register((p,l,h,e,r)->{
            if(e.getTags().contains(BOAR)&&p.getItemInHand(h).is(Items.SUNFLOWER)){
                if(p instanceof ServerPlayer sp){
                    e.addTag(STOP);
                    VisualGestures.emit(e,"stunned");
                    e.setDeltaMovement(Vec3.ZERO);
                    Core.win(sp,70);
                    Core.sound(sp,"boss.stun");
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e,d,b,a,blocked)->{
            if(!blocked&&a>0){
                if(e.removeTag(STOP)){VisualGestures.emit(e,"wake");if(d.getEntity() instanceof ServerPlayer p)Core.sound(p,"boss.wake");}
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{
            if(e instanceof ServerPlayer p){
                if(d.getEntity()!=null&&d.getEntity().getTags().contains(K))Core.win(p,92);
                if(d==p.damageSources().fall()&&p.getTags().contains("nadya_launched"))Core.win(p,77);
                p.removeTag("nadya_launched");
                calm(p,100);
            }
            if(!(e.level() instanceof ServerLevel l)||!active.containsKey(e))return;
            boolean k=e.getTags().contains(K);
            if(!k)e.spawnAtLocation(l,Gallery.photoDrop(d.getEntity() instanceof ServerPlayer killer?killer:null,l)); if(k||l.random.nextInt(4)==0)e.spawnAtLocation(l,Core.item(k?"record_giraffes":"record_dream"));
            for(int n=k?100:15;n>0;n-=64)e.spawnAtLocation(l,new ItemStack(Core.item("money"),Math.min(n,64)));
            if(d.getEntity() instanceof ServerPlayer p){
                Core.win(p,k?93:72);
                if(!k&&d.getDirectEntity()==p&&p.getMainHandItem().is(Items.SUNFLOWER))Core.win(p,76);
                if(k&&!p.getTags().contains("nadya_max"))Core.win(p,94);
                if(k&&p.getTags().contains("nadya_insult"))Core.win(p,95);
                if(k)calm(p,100);
            }
            if(k)for(var p:l.players())if(p.distanceTo(e)<40)calm(p,100);
        });
    }
    public static void summon(ServerPlayer p){spawn(p,true);}
    static void spawn(ServerPlayer p,boolean k){
        var l=p.level();
        Mob m=k?EntityType.VILLAGER.create(l,EntitySpawnReason.EVENT):EntityType.GOAT.create(l,EntitySpawnReason.EVENT);
        if(m==null)return;
        m.setNoAi(true);
        m.setPersistenceRequired();
        m.addTag(k?K:BOAR);
        m.setCustomName(Component.literal(k?"Каралюнец":"Дикий кабан"));
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(k?300:40);
        m.getAttribute(Attributes.SCALE).setBaseValue(k?1:1.75);
        m.setHealth(m.getMaxHealth());
        for(int i=0;i<16;i++){
            var pos=p.blockPosition().offset(l.random.nextIntBetweenInclusive(-12,12),0,l.random.nextIntBetweenInclusive(-12,12));
            if(!l.hasChunkAt(pos))continue;
            if(!k)pos=l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos);
            if(!k&&!l.getBiome(pos).is(Biomes.PLAINS))continue;
            m.snapTo(pos,0,0);
            if(m.distanceTo(p)>4&&l.noCollision(m)&&!l.getBlockState(pos.below()).isAir())break;
            if(i==15)m.snapTo(p.position());
        }
        if(l.addFreshEntity(m)){
            p.sendSystemMessage(Component.literal("§5ゴゴゴゴ"));
            Core.win(p,145);
        }
    }
    private record FrogRain(ServerLevel level,Vec3 center,long expires){}
    private static final List<FrogRain> frogRains=new ArrayList<>();
    public static boolean frogsNear(ServerPlayer p){return frogRains.stream().anyMatch(r->r.level==p.level()&&r.expires>p.level().getGameTime()&&r.center.distanceToSqr(p.position())<=24*24);}
    public static boolean fighting(ServerPlayer p){return active.entrySet().stream().anyMatch(e->e.getKey().level()==p.level()&&e.getKey().isAlive()&&e.getKey().getTags().contains(K)&&e.getValue().bar.getPlayers().contains(p)&&p.distanceTo(e.getKey())<=32);}
    public static boolean fightingAny(ServerPlayer p){return active.entrySet().stream().anyMatch(e->e.getKey().level()==p.level()&&e.getKey().isAlive()&&!e.getKey().getTags().contains(STOP)&&e.getValue().bar.getPlayers().contains(p)&&p.distanceTo(e.getKey())<=32);}
    public static boolean posingAgainstRam(ServerPlayer p){return active.entrySet().stream().anyMatch(e->e.getKey().level()==p.level()&&e.getKey().isAlive()&&e.getKey().getTags().contains(BOAR)&&e.getValue().rush!=null&&p.distanceTo(e.getKey())<=5);}

    static final Map<Mob,Integer> giants=new HashMap<>();
    static void tick(ServerLevel l){
        frogRains.removeIf(r->r.level==l&&r.expires<=l.getGameTime());
        for(var g:List.copyOf(giants.keySet()))if(g.level()==l&&giants.merge(g,-1,Integer::sum)<=0){
            var scale=g.getAttribute(Attributes.SCALE);
            scale.setBaseValue(scale.getBaseValue()/5);
            VisualGestures.emit(g,"shrink");
            giants.remove(g);
        }
        for(var p:l.players()){
            if(!p.isAlive()||p.isSpectator())continue;
            if(p.onGround()&&p.fallDistance==0&&p.getDeltaMovement().y<=0)p.removeTag("nadya_launched");
            if(cortisol(p)>=100){
                p.addEffect(new MobEffectInstance(MobEffects.NAUSEA,100));
                if(sick.merge(p,1,Integer::sum)%200==0){
                    var v=p.getLookAngle();
                    l.sendParticles(new ItemParticleOption(ParticleTypes.ITEM,new ItemStack(Items.ROTTEN_FLESH)),
                        p.getX()+v.x,p.getEyeY()-.3,p.getZ()+v.z,30,.25,.2,.25,.14);
                    Core.sound(p,"player.vomit");
                    Core.win(p,89);
                }
            }
            if(l.dimension()!=Level.OVERWORLD||l.getGameTime()%200!=0)continue;
            if(l.isDarkOutside()&&l.getBiome(p.blockPosition()).is(Biomes.PLAINS)&&l.random.nextInt(8)==0
                &&active.keySet().stream().noneMatch(m->m.level()==l&&m.getTags().contains(BOAR)&&m.distanceTo(p)<80))spawn(p,false);
            if(l.random.nextInt(180)==0&&l.canSeeSky(p.blockPosition())){
                for(int i=0;i<12;i++){
                    var f=EntityType.FROG.create(l,EntitySpawnReason.EVENT);
                    if(f==null)continue;
                    f.snapTo(p.blockPosition().offset(l.random.nextInt(17)-8,22+l.random.nextInt(20),l.random.nextInt(17)-8),0,0);
                    f.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,500));
                    l.addFreshEntity(f);
                }
                Core.win(p,149); frogRains.add(new FrogRain(l,p.position(),l.getGameTime()+300));
            }
        }
        for(var m:List.copyOf(active.keySet()))if(m.level()==l&&m.isAlive()&&active.containsKey(m))active.get(m).fight(l,m);
    }
    void fight(ServerLevel l,Mob m){
        if(Stands.frozen(m))return;
        boolean k=m.getTags().contains(K);
        bar.setProgress(m.getHealth()/m.getMaxHealth());
        for(var p:List.copyOf(bar.getPlayers()))if(p.level()!=l||p.distanceTo(m)>36||!p.isAlive())bar.removePlayer(p);
        for(var p:l.players())if(p.isAlive()&&!p.isSpectator()&&p.distanceTo(m)<32&&!bar.getPlayers().contains(p)){
            bar.addPlayer(p);
            Core.win(p,k?78:68);
            if(k){
                p.removeTag("nadya_max");p.removeTag("nadya_insult");
                if(active.keySet().stream().filter(x->x.level()==l&&x.getTags().contains(K)&&x.distanceTo(p)<32).count()>1)Core.win(p,173);
            }
        }
        if(k)for(var papa:l.getEntitiesOfClass(Mob.class,m.getBoundingBox().inflate(10),x->x.getTags().contains("nadya_papa"))){
            var scale=papa.getAttribute(Attributes.SCALE);
            double old=scale.getBaseValue();
            if(giants.put(papa,20)==null){scale.setBaseValue(old*5);VisualGestures.emit(papa,"grow");}
            m.invulnerableTime=0;
            papa.swing(InteractionHand.MAIN_HAND);
            VisualGestures.emit(papa,"attack");
            m.hurtServer(l,papa.damageSources().mobAttack(papa),10000);
            if(!m.isAlive())for(var witness:bar.getPlayers())Core.win(witness,96);
            return;
        }
        var target=bar.getPlayers().stream().min(Comparator.comparingDouble(p->m.distanceTo(p))).orElse(null);
        if(target==null)return;
        age++;
        if(m.getTags().contains(STOP)){
            rush=null;age=0;
            for(var p:bar.getPlayers())if(p.distanceTo(m)<8&&!p.isShiftKeyDown()&&p.position().distanceToSqr(new Vec3(p.xo,p.yo,p.zo))>.0001){
                m.removeTag(STOP);Core.win(p,74);VisualGestures.emit(m,"wake");Core.sound(p,"boss.wake");break;
            }
            return;
        }
        Vec3 dir=target.position().subtract(m.position()).multiply(1,0,1).normalize();
        m.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,target.getEyePosition());
        if(k&&age%80==0){
            VisualGestures.emit(m,"chat_cast");
            int i=l.random.nextInt(7);
            for(var p:bar.getPlayers()){
                p.sendSystemMessage(Component.literal("<"+p.getScoreboardName()+"> Твоей следующей фразой будет… "+lines[i]));
                Core.win(p,144);
                p.sendSystemMessage(Component.literal("<Каралюнец> "+lines[i]));
                Core.sound(p,"boss.chat_attack");
                p.addTag("nadya_line"+i);
                if(java.util.stream.IntStream.range(0,7).allMatch(j->p.getTags().contains("nadya_line"+j)))Core.win(p,86);
                if(i==4)p.addTag("nadya_insult");
                score(p).set(Math.min(100,cortisol(p)+10+i*2));
                if(cortisol(p)>=50)Core.win(p,87);
                if(cortisol(p)==100){Core.win(p,88);p.addTag("nadya_max");}
                if(p.hurtServer(l,m.damageSources().mobAttack(m),3+i)&&i==0)Core.win(p,79);
            }
        }
        if(!k&&age%65==30)VisualGestures.emit(m,"ram_telegraph");
        if(!k&&age%65==35){rush=dir;VisualGestures.emit(m,"ram");}
        if(!k&&age%65==0)rush=null;
        if(rush!=null&&m.distanceTo(target)<2.2){
            if(target.hurtServer(l,m.damageSources().mobAttack(m),10)){
                target.knockback(2,-rush.x,-rush.z);
                target.push(0,.65,0);target.hurtMarked=true;
                target.addTag("nadya_launched");Core.win(target,69);Core.sound(target,"boss.ram");
            }
            rush=null;
        }
        Vec3 step=rush!=null?rush.scale(.85):dir.scale(m.distanceTo(target)>(k?4:2)?.13:0);
        m.move(MoverType.SELF,step.add(0,m.horizontalCollision?.6:-.3,0));
    }
}


