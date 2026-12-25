package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import static net.minecraft.commands.Commands.literal;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.phys.*;

public final class Stands {
 static final String[] names="The World|King Crimson|Killer Queen|Bites the Dust|Crazy Diamond|Gold Experience|The Hand|Heaven's Door|Made in Heaven|Sticky Fingers|Moody Blues|Paisley Park|Harvest|Pearl Jam|Wonder of U".split("[|]");
 static final int[] weights={10,10,10,4,15,15,15,15,3,20,20,20,20,20,3};
 static final String ON="stand_active",V="nadya_vamp",U="nadya_ultimate";
 static final Map<ServerPlayer,Stands> states=new WeakHashMap<>();
 static Stands state(ServerPlayer p){return states.computeIfAbsent(p,x->new Stands());}
 int cd,phase,heal,charge,freeze,fast;
 Vec3 bomb;
 record Frame(Vec3 pos,float hp){}
 Deque<Frame> history=new ArrayDeque<>();
 static int id(ServerPlayer p){
  for(int i=0;i<15;i++)if(p.getTags().contains("ability"+i))return i;
  return -1;
 }
 static void msg(ServerPlayer p,String s){p.sendSystemMessage(Component.literal(s));}
 static void loot(LootTable.Builder b,String key,float chance){
  if(chance>0)b.withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(chance)).add(LootItem.lootTableItem(Core.item(key))));
 }
 public static void init(){
  LootTableEvents.MODIFY.register((key,b,s,r)->{
   String path=key.location().getPath();
   if(!path.startsWith("chests/"))return;
   String n=path.substring(7);
   loot(b,"arrow",switch(n){
    case "desert_pyramid","ancient_city"->.15f;
    case "jungle_temple"->.2f;
    case "abandoned_mineshaft"->.05f;
    case "simple_dungeon"->.1f;
    case "woodland_mansion"->.25f;
    case "end_city_treasure"->.3f;
    default->0f;});
   if(n.equals("jungle_temple"))loot(b,"mask",.35f);
   if(n.equals("ancient_city"))loot(b,"red_stone",.1f);
  });
  CommandRegistrationCallback.EVENT.register((d,r,e)->{
   var root=literal("stand");
   for(String op:List.of("summon","info","use","extra"))
    root.then(literal(op).executes(c->{var p=c.getSource().getPlayerOrException();state(p).cast(p,op);return 1;}));
   d.register(root);
  });
  ServerTickEvents.END_WORLD_TICK.register(l->{for(var p:l.players())if(p.isAlive())state(p).tick(p);});
  ServerLivingEntityEvents.ALLOW_DAMAGE.register((e,d,a)->!(e instanceof ServerPlayer p&&state(p).phase>0));
  ServerLivingEntityEvents.AFTER_DAMAGE.register((e,d,a,b,c)->{
   if(e instanceof ServerPlayer p&&b>0&&!c&&p.getItemBySlot(EquipmentSlot.HEAD).is(Core.item("mask"))){
    p.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);p.addTag(V);Core.win(p,121);
   }
   if(d.getEntity() instanceof ServerPlayer p&&p.getTags().contains(V)&&p.getMainHandItem().isEmpty()&&b>0)p.getFoodData().eat(2,.5f);
  });
  ServerLivingEntityEvents.ALLOW_DEATH.register((e,d,a)->{
   if(e instanceof ServerPlayer p&&id(p)==3&&p.getTags().contains(ON)){
    var s=state(p);
    if(s.cd==0&&!s.history.isEmpty()){
     var f=s.history.getFirst();warp(p,f.pos);p.setHealth(f.hp);p.clearFire();p.fallDistance=0;
     s.reward(p,3);s.cd*=6;return false;
    }
   }
   return true;
  });
  UseItemCallback.EVENT.register((player,l,h)->{
   if(!(player instanceof ServerPlayer p)||p.isSpectator())return InteractionResult.PASS;
   var x=p.getItemInHand(h);int i=id(p);
   if(x.is(Core.item("disc"))){
    int j=x.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getIntOr("power",-1);
    if(j==-1&&i>=0){
     CustomData.update(DataComponents.CUSTOM_DATA,x,t->t.putInt("power",i));
     x.set(DataComponents.CUSTOM_NAME,Component.literal(names[i]));
     p.removeTag("ability"+i);p.removeTag(ON);
    }else if(j>=0&&j<15&&i<0){
     p.addTag("ability"+j);x.remove(DataComponents.CUSTOM_DATA);x.remove(DataComponents.CUSTOM_NAME);Core.win(p,120);
    }
   }else if(x.is(Core.item("red_stone"))&&p.getTags().contains(V)&&p.addTag(U)){
    x.shrink(1);Core.win(p,123);
   }else if(x.is(Core.item("arrow"))&&i<0){
    x.shrink(1);
    if(p.getRandom().nextInt(100)<15)p.kill(p.level());
    else{
     int n=p.getRandom().nextInt(200),j=0;while(n>=weights[j])n-=weights[j++];
     p.addTag("ability"+j);p.setHealth(p.getHealth()/2);msg(p,"ゴゴゴゴ "+names[j]);Core.win(p,120);
    }
   }else if(x.is(Core.item("ball"))){
    var s=state(p);
    if(s.charge==0){s.charge=p.tickCount;msg(p,"Раскрутка! ПКМ — бросок");}
    else{
     var t=aim(p,80);if(t!=null&&t.hurtServer(p.level(),p.damageSources().playerAttack(p),4+4*Math.min(3,(p.tickCount-s.charge)/20))){
      Core.win(p,125);if(p.distanceTo(t)>50)Core.win(p,126);
     }
     s.charge=0;x.hurtAndBreak(1,p,h==InteractionHand.MAIN_HAND?EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND);
    }
   }else if(p.getTags().contains(V)&&x.has(DataComponents.FOOD)){
    if(x.is(Items.GOLDEN_APPLE)&&p.hasEffect(MobEffects.WEAKNESS)){x.shrink(1);state(p).heal=1200;}
    else if(!p.getTags().contains(U))return InteractionResult.FAIL;
    else return InteractionResult.PASS;
   }else return InteractionResult.PASS;
   return InteractionResult.SUCCESS;
  });
 }
 static LivingEntity aim(ServerPlayer p,int range){
  return ProjectileUtil.getHitResultOnViewVector(p,e->e instanceof LivingEntity&&e!=p,range) instanceof EntityHitResult h?(LivingEntity)h.getEntity():null;
 }
 static void warp(Entity e,Vec3 v){e.teleportTo(v.x,v.y,v.z);}
 ServerLevel world;
 void tick(ServerPlayer p){
  var l=p.level();
  if(world!=l){world=l;history.clear();bomb=null;freeze=fast=0;}
  if(cd>0)cd--;
  if(phase>0)phase--;
  if(fast>0){fast--;l.setDayTime(l.getDayTime()+1+(200-fast)/10);}
  if(freeze>0){
   freeze--;
   for(var e:l.getEntities(p,p.getBoundingBox().inflate(20))){
    e.setDeltaMovement(Vec3.ZERO);
    if(e instanceof LivingEntity a)a.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,3,255));
   }
  }
  if(heal>0&&--heal==0){p.removeTag(V);p.removeTag(U);}
  if(p.tickCount%20!=0)return;
  history.addLast(new Frame(p.position(),p.getHealth()));if(history.size()>61)history.removeFirst();
  int n=0;
  for(String k:"arrow mask red_stone disc ball".split(" ")){
   if(p.getInventory().countItem(Core.item(k))>0){p.addTag("got_"+k);Core.win(p,118);
    if(k.equals("arrow"))Core.win(p,119);if(k.equals("disc"))Core.win(p,124);if(k.equals("red_stone"))Core.win(p,122);}
   if(p.getTags().contains("got_"+k))n++;
  }
  if(n==5)Core.win(p,127);
  var attr=p.getAttribute(Attributes.MAX_HEALTH);var key=Core.id("blood");
  if(p.getTags().contains(V)){
   int a=p.getTags().contains(U)?1:0;
   attr.addOrUpdateTransientModifier(new AttributeModifier(key,10+10*a,AttributeModifier.Operation.ADD_VALUE));
   p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,65,a));p.addEffect(new MobEffectInstance(MobEffects.STRENGTH,65,a));
   if(a==0&&l.isBrightOutside()&&l.canSeeSky(p.blockPosition()))p.igniteForSeconds(3);
  }else attr.removeModifier(key);
 }
 void reward(ServerPlayer p,int i){
  cd=p.hasEffect(MobEffects.LUCK)?100:200;Core.win(p,128+i);p.addTag("cast"+i);
  for(int j=0;j<15;j++)if(!p.getTags().contains("cast"+j))return;
  Core.win(p,143);
 }
 void cast(ServerPlayer p,String op){
  int i=id(p);
  if(i<0){msg(p,"Нужна стрела стенда");return;}
  if(op.equals("summon")&&!p.removeTag(ON))p.addTag(ON);
  boolean extra=op.equals("extra");
  if(!p.getTags().contains(ON)||cd>0||(!extra&&!op.equals("use"))||i==3){
   msg(p,names[i]+" • "+(p.getTags().contains(ON)?"активен":"отозван")+" • "+((cd+19)/20)+" с");return;
  }
  var l=p.level();var t=aim(p,16);var x=p.getMainHandItem();var v=p.getLookAngle();
  var hit=p.pick(12,0,false);var pos=net.minecraft.core.BlockPos.containing(hit.getLocation().add(v.scale(.02)));
  switch(i){
   case 0->{freeze=100;if(l.getGameTime()<BossSystem.frogUntil)Core.win(p,154);}
   case 1->{phase=80;p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,80));}
   case 2->{
    if(bomb==null){if(x.isEmpty())return;x.shrink(1);bomb=hit.getLocation();msg(p,"Заряд установлен");return;}
    var bosses=l.getEntitiesOfClass(Mob.class,new net.minecraft.world.phys.AABB(bomb,bomb).inflate(9),m->m.getTags().contains(BossSystem.K));
    l.explode(p,bomb.x,bomb.y,bomb.z,4,Level.ExplosionInteraction.NONE);
    if(bosses.stream().anyMatch(m->!m.isAlive()))Core.win(p,174);
    bomb=null;
   }
   case 4->{if(t!=null)t.heal(12);else if(x.isDamaged())x.setDamageValue(0);else return;}
   case 5->{
    if(!l.getBlockState(pos).is(net.minecraft.tags.BlockTags.DIRT)||!p.mayInteract(l,pos))return;
    l.destroyBlock(pos,false);EntityType.CHICKEN.spawn(l,pos,EntitySpawnReason.EVENT);
   }
   case 6->{if(t==null)return;t.setDeltaMovement(p.position().subtract(t.position()).normalize().scale(2));t.hurtMarked=true;}
   case 7->{if(!(t instanceof Mob m))return;m.setTarget(null);m.addEffect(new MobEffectInstance(extra?MobEffects.SLOWNESS:MobEffects.WEAKNESS,400,20));msg(p,m.getName().getString()+" HP "+m.getHealth());}
   case 8->fast=200;
   case 9->{
    for(int j=1;j<=6;j++){
     var a=hit.getLocation().add(v.scale(j));
     if(l.noCollision(p,p.getBoundingBox().move(a.subtract(p.position())))){warp(p,a);reward(p,i);return;}
    }return;
   }
   case 10->{for(var f:history)l.sendParticles(ParticleTypes.END_ROD,f.pos.x,f.pos.y,f.pos.z,1,0,0,0,0);}
   case 11->{var a=l.findNearestMapStructure(net.minecraft.tags.StructureTags.VILLAGE,p.blockPosition(),32,false);if(a==null)return;msg(p,a.toShortString());}
   case 12->{for(var item:l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(24)))if(!item.hasPickUpDelay())item.playerTouch(p);}
   case 13->{if(!x.has(DataComponents.FOOD))return;x.shrink(1);p.heal(10);p.getFoodData().eat(6,.5f);}
   case 14->{for(var m:l.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(20)))if(m.getTarget()==p)m.hurtServer(l,p.damageSources().playerAttack(p),14);}
  }
  reward(p,i);
 }
}
