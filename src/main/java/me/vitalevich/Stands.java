package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.server.network.Filterable;
import net.minecraft.network.chat.ClickEvent;
import com.mojang.brigadier.arguments.StringArgumentType;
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
 static final String[] names=StandGuide.ALL.stream().map(StandGuide.Entry::name).toArray(String[]::new);
 static final int[] weights={10,10,10,4,15,15,15,15,3,20,20,20,20,20,3};
 static final String ON="stand_active",V="nadya_vamp",U="nadya_ultimate";
 static final Map<ServerPlayer,Stands> states=new WeakHashMap<>();
 static final String COOLDOWN="nadya.stand.until:";
 static final String CURE_PENDING="nadya.vamp.cure:";
 static final int CURE_TICKS=1200;
 static long clock(ServerPlayer p){return p.getServer().overworld().getGameTime();}
 static int cooldownTicks(boolean tea){return tea?140:200;}
 static int remaining(ServerPlayer p){
  long now=clock(p);
  for(String tag:p.getTags())if(tag.startsWith(COOLDOWN)){
   try{return (int)Math.clamp(Long.parseLong(tag.substring(COOLDOWN.length()))-now,0L,1200L);}
   catch(NumberFormatException ignored){}
  }
  return 0;
 }
 static void setCooldown(ServerPlayer p,int n){
  p.getTags().removeIf(t->t.startsWith(COOLDOWN));
  if(n>0)p.addTag(COOLDOWN+(clock(p)+n));
  state(p).cd=n;
 }
 // The common overworld game clock avoids duration resets on reconnect,
 // dimensions and death. No extra item can extend a pending treatment.
 static long cureDeadline(Iterable<String> tags,long now){
  long best=0;for(String tag:tags)if(tag.startsWith(CURE_PENDING)){
   try{long n=Long.parseLong(tag.substring(CURE_PENDING.length()));if(n>0&&n<=now+CURE_TICKS&&(best==0||n<best))best=n;}
   catch(NumberFormatException ignored){}
  }return best;
 }
 static long cureDeadline(ServerPlayer p){return cureDeadline(p.getTags(),clock(p));}
 static boolean startCure(ServerPlayer p,ItemStack apple){
  if(!p.getTags().contains(V)||!apple.is(Items.GOLDEN_APPLE)||apple.isEmpty()||!p.hasEffect(MobEffects.WEAKNESS)||cureDeadline(p)>0)return false;
  p.getTags().removeIf(t->t.startsWith(CURE_PENDING));
  if(!p.addTag(CURE_PENDING+(clock(p)+CURE_TICKS)))return false;
  apple.shrink(1);p.removeEffect(MobEffects.WEAKNESS);p.getInventory().setChanged();msg(p,"Лечение вампиризма: 60 секунд.");return true;
 }
 static void finishCure(ServerPlayer p){
  long deadline=cureDeadline(p);
  if(!p.getTags().contains(V)||deadline==0){p.getTags().removeIf(t->t.startsWith(CURE_PENDING));return;}
  if(deadline<=clock(p)){
   p.getTags().removeIf(t->t.startsWith(CURE_PENDING));p.removeTag(V);p.removeTag(U);msg(p,"Вы снова человек.");
  }
 }
 static Stands state(ServerPlayer p){return states.computeIfAbsent(p,x->new Stands());}
 static final long REWIND_TICKS=1200L;
 static final int MAX_REWIND_PLAYERS=64;
 static final String REWIND_CHECKPOINT="nadya.rewind.v1:";
 static final String BOMB_PENDING="nadya.bomb.pending:";
 static final Map<UUID,ArrayDeque<Frame>> histories=new LinkedHashMap<>(16,.75f,true);
 static final int FREEZE_TICKS=100, FREEZE_LIMIT=128, FAST_TICKS=200;
 static final String BOMB_OWNER="nadya_bomb_owner",BOMB_TOKEN="nadya_bomb_token",PEARL="nadya_pearl_meal";
 static final String DOOR_CONSENT="nadya_door_consent";
 static final Map<ServerLevel,FreezeField> freezes=new WeakHashMap<>();
 static final Map<ServerLevel,FastField> fastFields=new WeakHashMap<>();
 static final Map<ServerLevel,LinkedHashMap<BlockPos,Placed>> placed=new WeakHashMap<>();
 static final Map<ServerLevel,ArrayDeque<ReplayFrame>> replays=new WeakHashMap<>();
 static final String ZIPPER_KEY="nadya.zipper.v1:";
 static final int REPLAY_BREAK=4,REPLAY_PLACE=8,REPLAY_HIT=16,REPLAY_SPRINT=32,REPLAY_AIR=64;
 static final int REPLAY_INTERVAL=5,REPLAY_LIMIT=4096,REPLAY_PLAYBACK_LIMIT=128;
 static final ThreadLocal<UUID> STAND_ATTACKER=new ThreadLocal<>();
 int cd,phase;
 final long[] lastInput={Long.MIN_VALUE,Long.MIN_VALUE,Long.MIN_VALUE,Long.MIN_VALUE};
 int lastAction=-1,lastResult;
 UUID doorTarget,aggressor;
 long doorUntil,aggressorUntil;
 BlockPos route;
 long routeUntil;
 boolean replayAwarded;long playbackStart,playbackOrigin;
 ArrayDeque<Broken> broken=new ArrayDeque<>();
 ArrayDeque<ReplayFrame> playback=new ArrayDeque<>();
 record Frame(long tick,String dimension,Vec3 pos,float hp,List<ItemStack> inventory){}
 record Placed(UUID owner,BlockState state){}
 record Broken(BlockPos pos,BlockState state,long tick){}
 record FrozenAnchor(Vec3 pos,Vec3 velocity,float yaw,float pitch){}
 record ReplayFrame(UUID player,long tick,Vec3 pos,int action,float yaw,float pitch,Vec3 target){}
 record Zipper(String dimension,Vec3 a,Vec3 b,BlockPos wall,boolean open){}
 static final class FreezeField {
  final UUID owner; final Vec3 center; final long until; boolean awarded;
  final LinkedHashMap<UUID,FrozenAnchor> anchors=new LinkedHashMap<>();
  FreezeField(ServerPlayer p){owner=p.getUUID();center=p.position();until=p.level().getGameTime()+FREEZE_TICKS;}
 }
 static final class FastField {final UUID owner;final long until;boolean awarded;FastField(UUID owner,long until){this.owner=owner;this.until=until;}UUID owner(){return owner;}long until(){return until;}}
 static int id(ServerPlayer p){
  for(int i=0;i<15;i++)if(p.getTags().contains("ability"+i))return i;
  return -1;
 }
 /** The request contains only a button id, never a stand, target or player id. */
 public record Input(int action) implements CustomPacketPayload {
  public static final Type<Input> TYPE=new Type<>(Core.id("stand_input"));
  @Override public Type<Input> type(){return TYPE;}
 }
 /** Owner-only status, independent of the visible GeckoLib model. */
 public record Status(int standId,int active,int cooldown,int flags,int lastAction,int lastResult) implements CustomPacketPayload {
  public static final Type<Status> TYPE=new Type<>(Core.id("stand_status"));
  @Override public Type<Status> type(){return TYPE;}
 }
 static boolean request(ServerPlayer p,int action){
  String op=StandGuide.actionName(action);if(op==null)return false;
  var st=state(p);long now=clock(p);if(st.lastInput[action]==now)return false;st.lastInput[action]=now;
  boolean accepted=st.cast(p,op);st.lastAction=action;st.lastResult=accepted?1:0;sendStatus(p);return accepted;
 }
 static void showGuide(ServerPlayer p){msg(p,StandGuide.guide(id(p),p.getTags().contains(ON),remaining(p)));}
 static int statusFlags(ServerPlayer p,int power){
  var st=state(p);int flags=0;
  if(power==3){long target=clock(p)-REWIND_TICKS;String dim=dimension(p);Frame f=bestCheckpoint(p,target,dim);var h=histories.get(p.getUUID());
   if(h!=null)for(Frame candidate:h)if(eligibleFrame(candidate,target,dim)&&(f==null||candidate.tick>=f.tick))f=candidate;
   if(eligibleFrame(f,target,dim)&&safePosition(p,f.pos))flags|=StandGuide.READY_REWIND;
  }
  if(power==2&&pendingBomb(p)!=null)flags|=StandGuide.BOMB_ARMED;
  if(power==9){var z=getZipper(p);if(z!=null&&z.dimension.equals(dimension(p)))flags|=z.open?StandGuide.ZIPPER_OPEN:StandGuide.ZIPPER_CLOSED;}
  if(power==11&&st.route!=null&&p.level().getGameTime()<st.routeUntil)flags|=StandGuide.ROUTE_ACTIVE;
  if(power==7&&st.doorTarget!=null&&clock(p)<=st.doorUntil)flags|=StandGuide.DOOR_PENDING;
  return flags;
 }
 static void sendStatus(ServerPlayer p){
  if(p.connection==null||!ServerPlayNetworking.canSend(p,Status.TYPE))return;int power=id(p);var st=state(p);
  ServerPlayNetworking.send(p,new Status(power,power>=0&&p.getTags().contains(ON)&&p.isAlive()?1:0,remaining(p),statusFlags(p,power),st.lastAction,st.lastResult));
 }
 public record Visual(int entityId,int standId,int action,int cooldown) implements CustomPacketPayload {
  public static final Type<Visual> TYPE=new Type<>(Core.id("stand_visual"));
  @Override public Type<Visual> type(){return TYPE;}
 }
 static final String VISIBLE="stand_active";
 static void visual(ServerPlayer owner,int action){
  sendStatus(owner);
  int power=id(owner);
  boolean active=owner.getTags().contains(ON)&&power>=0&&owner.isAlive();
  for(ServerPlayer viewer:owner.level().players()){
   if(!ServerPlayNetworking.canSend(viewer,Visual.TYPE))continue;
   boolean visible=active&&viewer.distanceTo(owner)<=64&&(owner==viewer||id(viewer)>=0||Drinks.teaBoost(viewer));
   // Other players only receive an explicitly hidden id, never a hidden power's identity.
   ServerPlayNetworking.send(viewer,new Visual(owner.getId(),visible?power:-1,visible?action:4,owner==viewer?remaining(owner):0));
  }
 }
 static void msg(ServerPlayer p,String s){p.sendSystemMessage(Component.literal(s));}
 static void loot(LootTable.Builder b,String key,float chance){
  if(chance>0)b.withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(chance)).add(LootItem.lootTableItem(Core.item(key))));
 }
 public static void init(){
  PayloadTypeRegistry.playC2S().register(Input.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Input::action,Input::new));
  PayloadTypeRegistry.playS2C().register(Status.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Status::standId,ByteBufCodecs.INT,Status::active,ByteBufCodecs.INT,Status::cooldown,ByteBufCodecs.INT,Status::flags,ByteBufCodecs.INT,Status::lastAction,ByteBufCodecs.INT,Status::lastResult,Status::new));
  ServerPlayNetworking.registerGlobalReceiver(Input.TYPE,(packet,ctx)->request(ctx.player(),packet.action()));
  PayloadTypeRegistry.playS2C().register(Visual.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Visual::entityId,ByteBufCodecs.INT,Visual::standId,ByteBufCodecs.INT,Visual::action,ByteBufCodecs.INT,Visual::cooldown,Visual::new));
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
   for(int i=0;i<4;i++){final int action=i;root.then(literal(StandGuide.actionName(action)).executes(c->request(c.getSource().getPlayerOrException(),action)?1:0));}
   root.then(literal("door").then(literal("consent").executes(c->{
    var p=c.getSource().getPlayerOrException();
    boolean allowing=!p.removeTag(DOOR_CONSENT);if(allowing)p.addTag(DOOR_CONSENT);
    msg(p,allowing?"Heaven's Door: разрешено":"Heaven's Door: запрещено");return 1;
   })).then(literal("rule").then(net.minecraft.commands.Commands.argument("rule",StringArgumentType.word()).executes(c->{
    var p=c.getSource().getPlayerOrException();boolean ok=state(p).doorRule(p,StringArgumentType.getString(c,"rule"));if(!ok)msg(p,"Heaven's Door: правило недоступно, снова выбери живую цель и проверь согласие.");sendStatus(p);return ok?1:0;
   }))));
   root.then(literal("bomb").then(literal("cancel").executes(c->{var p=c.getSource().getPlayerOrException();if(!activePower(p,2))return 0;String token=pendingBomb(p);if(!consumeBombRight(p,token)){msg(p,"Killer Queen: активной метки нет.");return 0;}msg(p,"Killer Queen: метка обезврежена.");sendStatus(p);return 1;})));
  root.then(literal("locate").then(net.minecraft.commands.Commands.argument("target",StringArgumentType.word()).executes(c->{
    var p=c.getSource().getPlayerOrException();boolean ok=state(p).locate(p,StringArgumentType.getString(c,"target"));sendStatus(p);return ok?1:0;
   })));
   d.register(root);
  });
  net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
   for(String tag:old.getTags())if(tag.startsWith("ability")||tag.startsWith(COOLDOWN)||tag.startsWith(CURE_PENDING)||tag.startsWith(BOMB_PENDING)||tag.startsWith(ZIPPER_KEY)||(alive&&tag.startsWith(REWIND_CHECKPOINT))||tag.startsWith("cast")||tag.equals(V)||tag.equals(U))next.addTag(tag);
  });
  ServerTickEvents.START_WORLD_TICK.register(Stands::freezeStart);
  ServerTickEvents.END_WORLD_TICK.register(l->{
   freezeEnd(l);accelerate(l);recordReplay(l);
   for(var p:l.players())if(p.isAlive())state(p).tick(p);
  });
  ServerLifecycleEvents.SERVER_STOPPED.register(server->{freezes.clear();fastFields.clear();placed.clear();replays.clear();states.clear();histories.clear();});
  PlayerBlockBreakEvents.AFTER.register((world,player,pos,prior,be)->{
   if(!(player instanceof ServerPlayer p)||!(world instanceof ServerLevel l))return;
   var claims=placed.get(l);if(claims!=null)claims.remove(pos);
   recordReplayAction(p,REPLAY_BREAK,Vec3.atCenterOf(pos));
   if(id(p)!=4||be!=null||prior.hasBlockEntity()||prior.isAir()||prior.getBlock().asItem()==Items.AIR)return;
   var st=state(p);st.broken.addLast(new Broken(pos.immutable(),prior,l.getGameTime()));
   while(st.broken.size()>128)st.broken.removeFirst();
  });
  AttackBlockCallback.EVENT.register((p,l,h,pos,side)->frozen(p)?InteractionResult.FAIL:InteractionResult.PASS);
  AttackEntityCallback.EVENT.register((p,l,h,e,r)->frozen(p)?InteractionResult.FAIL:InteractionResult.PASS);
  UseBlockCallback.EVENT.register((p,l,h,r)->frozen(p)?InteractionResult.FAIL:InteractionResult.PASS);
  UseEntityCallback.EVENT.register((p,l,h,e,r)->frozen(p)?InteractionResult.FAIL:InteractionResult.PASS);
  ServerLivingEntityEvents.ALLOW_DAMAGE.register((e,d,a)->{
   if(frozen(d.getEntity())||frozen(d.getDirectEntity()))return false;
   return !(e instanceof ServerPlayer p&&id(p)==1&&p.getTags().contains(ON)&&state(p).phase>0);
  });
  ServerLivingEntityEvents.AFTER_DAMAGE.register((e,d,a,b,c)->{
   if(d.getEntity() instanceof ServerPlayer attacker&&b>0&&!c&&attacker!=e)recordReplayAction(attacker,REPLAY_HIT,e.position());
   if(e instanceof ServerPlayer p&&b>0&&!c&&p.getItemBySlot(EquipmentSlot.HEAD).is(Core.item("mask"))){
    p.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);p.addTag(V);Core.win(p,121);
   }
   if(e instanceof ServerPlayer p&&b>0&&!c&&d.getEntity() instanceof LivingEntity attacker&&attacker!=p){
    var st=state(p);st.aggressor=attacker.getUUID();st.aggressorUntil=clock(p)+200;
   }
   if(d.getEntity() instanceof ServerPlayer p&&p.getTags().contains(V)&&p.getMainHandItem().isEmpty()&&b>0&&!c&&e instanceof LivingEntity)p.getFoodData().eat(2,.5f);
  });
  ServerLivingEntityEvents.ALLOW_DEATH.register((e,d,a)->{
   if(e instanceof ServerPlayer p&&id(p)==3&&p.getTags().contains(ON)&&remaining(p)==0&&!p.isSpectator())
    return !state(p).rewind(p);
   return true;
  });
  ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{
   if(e instanceof ServerPlayer player)clearRewind(player);
   UUID owner=STAND_ATTACKER.get();
   if(owner!=null&&e.getTags().contains(BossSystem.K)&&e.level() instanceof ServerLevel l){
    var p=l.getServer().getPlayerList().getPlayer(owner);if(p!=null)Core.win(p,174);
   }
  });
  UseItemCallback.EVENT.register((player,l,h)->{
   if(!(player instanceof ServerPlayer p)||p.isSpectator())return InteractionResult.PASS;
   if(frozen(p))return InteractionResult.FAIL;
   var x=p.getItemInHand(h);int i=id(p);
   if(x.is(Core.item("disc"))){
    int j=x.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getIntOr("power",-1);
    if(j==-1&&i>=0){
     CustomData.update(DataComponents.CUSTOM_DATA,x,t->t.putInt("power",i));
     x.set(DataComponents.CUSTOM_NAME,Component.literal(names[i]));
     p.removeTag("ability"+i);p.removeTag(ON);if(i==3)clearRewind(p);if(i==9)clearZipper(p);state(p).clearTransient();visual(p,4);msg(p,"Стенд сохранён на диске: "+names[i]);
    }else if(j>=0&&j<15&&i<0){
     p.addTag("ability"+j);x.remove(DataComponents.CUSTOM_DATA);x.remove(DataComponents.CUSTOM_NAME);state(p).clearTransient();Core.win(p,120);sendStatus(p);showGuide(p);
    }else{msg(p,i>=0?"Сначала извлеки свой стенд на пустой диск.":"Этот диск пуст: сначала получи стенд стрелой.");return InteractionResult.FAIL;}
   }else if(x.is(Core.item("red_stone"))&&p.getTags().contains(V)&&p.addTag(U)){
    x.shrink(1);Core.win(p,123);
   }else if(p.getTags().contains(V)&&x.has(DataComponents.FOOD)){
    if(x.is(Items.GOLDEN_APPLE)&&cureDeadline(p)>0){msg(p,"Лечение уже идёт.");return InteractionResult.FAIL;}
    if(x.is(Items.GOLDEN_APPLE)&&p.hasEffect(MobEffects.WEAKNESS)){if(!startCure(p,x))return InteractionResult.FAIL;}
    else if(!p.getTags().contains(U))return InteractionResult.FAIL;
    else return InteractionResult.PASS;
   }else return InteractionResult.PASS;
   return InteractionResult.SUCCESS;
  });
 }
 static LivingEntity aim(ServerPlayer p,int range){
  return ProjectileUtil.getHitResultOnViewVector(p,e->e instanceof LivingEntity&&e!=p,range) instanceof EntityHitResult h?(LivingEntity)h.getEntity():null;
 }
 static void warp(Entity e,Vec3 v){
  if(e instanceof ServerPlayer p)p.connection.teleport(v.x,v.y,v.z,p.getYRot(),p.getXRot());
  else e.teleportTo(v.x,v.y,v.z);
 }
 ServerLevel world;
 void clearTransient(){broken.clear();playback.clear();route=null;doorTarget=null;phase=0;}
 void tick(ServerPlayer p){
  var l=p.level();
  if(world!=l){world=l;clearTransient();}
  cd=remaining(p);
  if(phase>0)phase--;
  finishCure(p);
  if(p.getTags().contains(ON)&&id(p)==10&&!playback.isEmpty())replayTick(p);
  if(route!=null&&l.getGameTime()%10==0)routeTick(p);
  if(p.tickCount%20!=0)return;
  visual(p,0);
  automaticStand(p);
  if(id(p)==3&&!p.isSpectator()&&!p.isPassenger())recordRewind(p);
  else if(id(p)!=3)clearRewind(p);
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
   p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING,65));
   if(a==0&&l.isBrightOutside()&&l.canSeeSky(p.blockPosition()))p.igniteForSeconds(3);
  }else attr.removeModifier(key);
 }
 // The only rewindable state is the owner, in the same loaded world. Components/counts
 // must balance exactly before a snapshot inventory is restored; transferred or consumed
 // goods never reappear. The spatial/health rewind remains useful if inventory differs.
 static List<ItemStack> snapshotInventory(ServerPlayer p){
  List<ItemStack> copy=new ArrayList<>();var inv=p.getInventory();
  for(int n=0;n<inv.getContainerSize();n++)copy.add(inv.getItem(n).copy());return List.copyOf(copy);
 }
 static boolean sameInventory(List<ItemStack> expected,List<ItemStack> current){
  if(expected.size()!=current.size())return false;
  int[] remaining=current.stream().mapToInt(ItemStack::getCount).toArray();
  for(ItemStack item:expected){
   if(item.isEmpty())continue;int needed=item.getCount();
   for(int n=0;n<current.size()&&needed>0;n++)if(remaining[n]>0&&ItemStack.isSameItemSameComponents(item,current.get(n))){
    int take=Math.min(needed,remaining[n]);needed-=take;remaining[n]-=take;
   }
   if(needed!=0)return false;
  }
  return Arrays.stream(remaining).allMatch(n->n==0);
 }
 static boolean safePosition(ServerPlayer p,Vec3 pos){
  var l=p.level();var box=p.getBoundingBox().move(pos.subtract(p.position()));
  if(!Double.isFinite(pos.x)||!Double.isFinite(pos.y)||!Double.isFinite(pos.z))return false;
  return l.hasChunkAt(BlockPos.containing(box.minX,box.minY,box.minZ))&&l.hasChunkAt(BlockPos.containing(box.maxX,box.maxY,box.maxZ))&&
    l.getWorldBorder().isWithinBounds(BlockPos.containing(pos))&&p.mayInteract(l,BlockPos.containing(pos))&&l.noCollision(p,box);
 }
 static String dimension(ServerPlayer p){return p.level().dimension().location().toString();}
 static boolean eligibleFrame(Frame candidate,long target,String dimension){
  return candidate!=null&&candidate.dimension.equals(dimension)&&candidate.tick<=target&&target-candidate.tick<=40&&candidate.hp>0&&Float.isFinite(candidate.hp)&&Double.isFinite(candidate.pos.x)&&Double.isFinite(candidate.pos.y)&&Double.isFinite(candidate.pos.z);
 }
 static String encodeCheckpoint(Frame f){return REWIND_CHECKPOINT+f.tick+"|"+f.dimension+"|"+f.pos.x+"|"+f.pos.y+"|"+f.pos.z+"|"+f.hp;}
 static Frame parseCheckpoint(String tag){
  if(tag==null||!tag.startsWith(REWIND_CHECKPOINT)||tag.length()>240)return null;
  try{String[] a=tag.substring(REWIND_CHECKPOINT.length()).split("\\|",-1);if(a.length!=6||a[1].isBlank())return null;
   long tick=Long.parseLong(a[0]);String dimension=a[1];Vec3 pos=new Vec3(Double.parseDouble(a[2]),Double.parseDouble(a[3]),Double.parseDouble(a[4]));float hp=Float.parseFloat(a[5]);
   if(tick<0||!Float.isFinite(hp)||hp<=0||!Double.isFinite(pos.x)||!Double.isFinite(pos.y)||!Double.isFinite(pos.z))return null;
   return new Frame(tick,dimension,pos,hp,null);
  }catch(NumberFormatException ignored){return null;}
 }
 static Frame bestCheckpoint(ServerPlayer p,long target,String dim){
  Frame best=null;for(String tag:p.getTags()){Frame candidate=parseCheckpoint(tag);if(eligibleFrame(candidate,target,dim)&&(best==null||candidate.tick>best.tick))best=candidate;}return best;
 }
 static void clearRewind(ServerPlayer p){histories.remove(p.getUUID());p.getTags().removeIf(t->t.startsWith(REWIND_CHECKPOINT));}
 static void recordRewind(ServerPlayer p){
  long now=clock(p);var history=histories.computeIfAbsent(p.getUUID(),x->new ArrayDeque<>());
  while(histories.size()>MAX_REWIND_PLAYERS)histories.remove(histories.keySet().iterator().next());
  history.removeIf(f->now-f.tick>REWIND_TICKS+40||f.tick>now);
  String dim=dimension(p);history.addLast(new Frame(now,dim,p.position(),p.getHealth(),snapshotInventory(p)));
  while(history.size()>63)history.removeFirst();
  // Retain a bounded ring of position/HP-only checkpoints in ordinary player
  // save data so a normal server restart does not invent or erase recent facts.
  // Inventory stacks remain memory-only and can never be recreated after restart.
  p.getTags().removeIf(t->{if(!t.startsWith(REWIND_CHECKPOINT))return false;Frame f=parseCheckpoint(t);return f==null||f.tick>=now||now-f.tick>REWIND_TICKS+40;});
  var ordered=p.getTags().stream().filter(t->t.startsWith(REWIND_CHECKPOINT)).sorted(Comparator.comparingLong(t->parseCheckpoint(t).tick)).toList();
  for(int n=0;n<ordered.size()-62;n++)p.removeTag(ordered.get(n));
  p.addTag(encodeCheckpoint(history.getLast()));
 }
 boolean rewind(ServerPlayer p){
  if(p.isPassenger())return false;
  long target=clock(p)-REWIND_TICKS;String dim=dimension(p);Frame f=bestCheckpoint(p,target,dim);
  var history=histories.get(p.getUUID());if(history!=null)for(Frame candidate:history)if(eligibleFrame(candidate,target,dim)&&(f==null||candidate.tick>=f.tick))f=candidate;
  if(!eligibleFrame(f,target,dim)||!safePosition(p,f.pos))return false;
  if(f.inventory!=null&&sameInventory(f.inventory,snapshotInventory(p))){
   var inv=p.getInventory();for(int n=0;n<f.inventory.size();n++)inv.setItem(n,f.inventory.get(n).copy());inv.setChanged();
  }else msg(p,"Bites the Dust: предметы изменились; инвентарь сохранён без дублирования.");
  warp(p,f.pos);p.setHealth(Math.min(f.hp,p.getMaxHealth()));p.clearFire();p.fallDistance=0;p.setDeltaMovement(Vec3.ZERO);
  clearRewind(p);award(p,3,true);setCooldown(p,cooldownTicks(Drinks.teaBoost(p))*6);return true;
 }
 static boolean activePower(ServerPlayer p,int i){return p.isAlive()&&!p.isSpectator()&&!frozen(p)&&id(p)==i&&p.getTags().contains(ON);}
 static ServerPlayer owner(ServerLevel l,UUID id){var p=l.getServer().getPlayerList().getPlayer(id);return p!=null&&p.level()==l?p:null;}
 public static boolean frozen(Entity e){
  if(e==null||!(e.level() instanceof ServerLevel l))return false;
  var f=freezes.get(l);return f!=null&&f.until>l.getGameTime()&&f.anchors.containsKey(e.getUUID())&&!e.isRemoved();
 }
 public static void lockFrozenPlayer(ServerPlayer p){
  var f=freezes.get(p.level());if(f==null)return;var a=f.anchors.get(p.getUUID());
  if(a!=null&&p.position().distanceToSqr(a.pos)>.0001)p.connection.teleport(a.pos.x,a.pos.y,a.pos.z,a.yaw,a.pitch);
 }
 static void capture(ServerLevel l,FreezeField f){
  var center=f.center;var bounds=new AABB(center,center).inflate(20);
  for(var e:l.getEntities((Entity)null,bounds,x->!x.isRemoved()&&!x.isSpectator()&&!x.getUUID().equals(f.owner))){
   if(f.anchors.size()>=FREEZE_LIMIT)break;
   if(e.position().distanceToSqr(center)>400||f.anchors.containsKey(e.getUUID()))continue;
   f.anchors.put(e.getUUID(),new FrozenAnchor(e.position(),e.getDeltaMovement(),e.getYRot(),e.getXRot()));
  }
 }
 static void releaseFreeze(ServerLevel l,FreezeField f){
  for(var entry:f.anchors.entrySet()){
   var e=l.getEntity(entry.getKey());if(e==null||!e.isAlive())continue;
   e.setDeltaMovement(entry.getValue().velocity);
  }
  freezes.remove(l);
 }
 static void recordTimeStop(ServerLevel l,FreezeField f){
  if(f.awarded||f.anchors.isEmpty())return;var p=owner(l,f.owner);if(p==null)return;f.awarded=true;recordCast(p,0,true);
  if(BossSystem.frogsNear(p))Core.win(p,154);
 }
 static void freezeStart(ServerLevel l){
  var f=freezes.get(l);if(f==null)return;var p=owner(l,f.owner);
  if(f.until<=l.getGameTime()||p==null||!p.isAlive()||id(p)!=0||!p.getTags().contains(ON)){releaseFreeze(l,f);return;}
  capture(l,f);recordTimeStop(l,f);
 }
 static void freezeEnd(ServerLevel l){
  var f=freezes.get(l);if(f==null)return;
  for(var entry:f.anchors.entrySet()){
   var e=l.getEntity(entry.getKey());if(e==null||!e.isAlive())continue;
   var a=entry.getValue();e.setDeltaMovement(Vec3.ZERO);
   if(e instanceof ServerPlayer p)lockFrozenPlayer(p);
   else if(e.position().distanceToSqr(a.pos)>.0001)e.setPos(a.pos.x,a.pos.y,a.pos.z);
  }
 }
 boolean freezeWorld(ServerPlayer p){
  if(freezes.containsKey(p.level()))return false;
  var f=new FreezeField(p);freezes.put(p.level(),f);capture(p.level(),f);freezeEnd(p.level());
  recordTimeStop(p.level(),f);p.level().sendParticles(ParticleTypes.END_ROD,p.getX(),p.getY()+1,p.getZ(),36,1.8,.6,1.8,.02);msg(p,"The World: время остановлено на 5 секунд!");return true;
 }
 void prediction(ServerPlayer p){
  var l=p.level();var motion=p.getDeltaMovement();var step=motion.lengthSqr()<.01?p.getLookAngle().scale(.2):motion;
  Vec3 end=p.position();int clear=0;boolean threat=false;
  // Conservative four-second projection in 1/5-second steps based on current
  // measured motion and drag, not a claim about unpredictable player input.
  for(int i=1;i<=20;i++){
   Vec3 candidate=end.add(step.scale(4));
   if(!safePosition(p,candidate))break;end=candidate;clear++;
   if(i%2==0){
    final Vec3 sample=candidate;
    boolean nearby=!l.getEntitiesOfClass(Mob.class,new AABB(sample,sample).inflate(3),m->m.getTarget()==p).isEmpty();
    threat|=nearby;l.sendParticles(nearby?ParticleTypes.CRIT:ParticleTypes.END_ROD,candidate.x,candidate.y+.4,candidate.z,1,0,0,0,0);
   }
   step=step.multiply(.86,.95,.86);
  }
  msg(p,"King Crimson: приблизительный прогноз на 4 сек., "+(clear==20?"путь свободен":"возможна преграда")+(threat?"; преследователь рядом":"")+"; "+BlockPos.containing(end).toShortString());
 }
 static boolean standDamage(ServerPlayer p,LivingEntity t,float damage){
  if(t==p||!t.isAlive()||t instanceof ServerPlayer other&&!p.canHarmPlayer(other))return false;
  UUID old=STAND_ATTACKER.get();STAND_ATTACKER.set(p.getUUID());
  try{return t.hurtServer(p.level(),p.damageSources().playerAttack(p),damage);}
  finally{if(old==null)STAND_ATTACKER.remove();else STAND_ATTACKER.set(old);}
 }
 static boolean ownsBomb(ServerPlayer p,ItemStack x,String token){
  if(x.isEmpty()||token==null)return false;
  var tag=x.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
  return tag.getStringOr(BOMB_TOKEN,"").equals(token)&&tag.getStringOr(BOMB_OWNER,"").equals(p.getUUID().toString());
 }
 static String pendingBomb(ServerPlayer p){
  for(String tag:p.getTags())if(tag.startsWith(BOMB_PENDING)){
   try{String token=tag.substring(BOMB_PENDING.length());return UUID.fromString(token).toString();}
   catch(IllegalArgumentException ignored){}
  }return null;
 }
 static boolean consumeBombRight(ServerPlayer p,String token){
  if(token==null||!token.equals(pendingBomb(p)))return false;
  // Invalidate all copied/split matching stacks before performing any world effect.
  return p.getTags().removeIf(t->t.startsWith(BOMB_PENDING));
 }
 boolean armBomb(ServerPlayer p){
  var x=p.getMainHandItem();if(x.isEmpty()||pendingBomb(p)!=null)return false;
  var token=UUID.randomUUID().toString();
  if(!p.addTag(BOMB_PENDING+token))return false;
  CustomData.update(DataComponents.CUSTOM_DATA,x,t->{t.putString(BOMB_OWNER,p.getUUID().toString());t.putString(BOMB_TOKEN,token);});
  recordCast(p,2,true);msg(p,"Killer Queen: предмет помечен. X — взорвать." );visual(p,2);return true;
 }
 boolean detonateBomb(ServerPlayer p){
  String token=pendingBomb(p);if(token==null)return false;var l=p.level();ItemStack charge=null;Vec3 at=null;ItemEntity drop=null;
  for(int n=0;n<p.getInventory().getContainerSize();n++){
   var x=p.getInventory().getItem(n);if(ownsBomb(p,x,token)){charge=x;at=p.position().add(p.getLookAngle().scale(3));break;}
  }
  if(charge==null)for(var e:l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(64),e->ownsBomb(p,e.getItem(),token))){
   if(e.distanceToSqr(p)>4096)continue;drop=e;charge=e.getItem();at=e.position();break;
  }
  if(charge==null||at==null||!l.hasChunkAt(BlockPos.containing(at)))return false;
  if(!p.mayInteract(l,BlockPos.containing(at)))return false;
  if(!consumeBombRight(p,token))return false;
  CustomData.update(DataComponents.CUSTOM_DATA,charge,t->{t.remove(BOMB_OWNER);t.remove(BOMB_TOKEN);});
  charge.shrink(1);if(drop!=null){if(charge.isEmpty())drop.discard();else drop.setItem(charge);}else p.getInventory().setChanged();
  UUID old=STAND_ATTACKER.get();STAND_ATTACKER.set(p.getUUID());
  try{l.explode(p,at.x,at.y,at.z,4,Level.ExplosionInteraction.NONE);}
  finally{if(old==null)STAND_ATTACKER.remove();else STAND_ATTACKER.set(old);}
  return true;
 }
 public static void recordPlacement(ServerPlayer p,BlockPos pos){
  var l=p.level();if(!l.hasChunkAt(pos))return;
  var map=placed.computeIfAbsent(l,x->new LinkedHashMap<>());var b=l.getBlockState(pos);
  map.remove(pos);if(b.isAir()||b.hasBlockEntity())return;
  map.put(pos.immutable(),new Placed(p.getUUID(),b));
  recordReplayAction(p,REPLAY_PLACE,Vec3.atCenterOf(pos));
  while(map.size()>4096)map.remove(map.keySet().iterator().next());
 }
 static boolean mayChange(ServerPlayer p,BlockPos pos){
  return p.level().hasChunkAt(pos)&&p.level().getWorldBorder().isWithinBounds(pos)&&p.mayInteract(p.level(),pos)&&
    p.mayUseItemAt(pos,Direction.UP,p.getMainHandItem());
 }
 static boolean ownBlock(ServerPlayer p,BlockPos pos){var map=placed.get(p.level());var mark=map==null?null:map.get(pos);
  return mark!=null&&mark.owner.equals(p.getUUID())&&mark.state.equals(p.level().getBlockState(pos))&&mayChange(p,pos)&&!mark.state.hasBlockEntity();}
 static boolean consumeBlock(ServerPlayer p,BlockState b){
  if(p.isCreative())return true;var item=b.getBlock().asItem();if(item==Items.AIR)return false;
  var inv=p.getInventory();for(int n=0;n<inv.getContainerSize();n++){var x=inv.getItem(n);if(x.is(item)&&ItemStack.isSameItemSameComponents(x,new ItemStack(item))){x.shrink(1);inv.setChanged();return true;}}
  return false;
 }
 boolean restoreBlock(ServerPlayer p,Vec3 aim){
  var l=p.level();long now=l.getGameTime();broken.removeIf(b->now-b.tick>1200);
  var candidate=broken.stream().filter(b->b.pos.closerToCenterThan(aim,4)&&mayChange(p,b.pos)&&l.getBlockState(b.pos).isAir()&&b.state.canSurvive(l,b.pos))
    .min(Comparator.comparingDouble(b->Vec3.atCenterOf(b.pos).distanceToSqr(aim))).orElse(null);
  if(candidate==null||!consumeBlock(p,candidate.state))return false;
  if(!l.setBlockAndUpdate(candidate.pos,candidate.state)){
   if(!p.isCreative())p.getInventory().placeItemBackInInventory(new ItemStack(candidate.state.getBlock().asItem()));return false;
  }
  broken.remove(candidate);recordPlacement(p,candidate.pos);return true;
 }
 boolean restoreAimedBlock(ServerPlayer p){
  var l=p.level();long now=l.getGameTime();broken.removeIf(b->now-b.tick>1200);
  Vec3 eye=p.getEyePosition(),dir=p.getLookAngle();double obstruction=p.pick(12,0,false).getLocation().distanceTo(eye);
  Broken candidate=null;double score=Double.POSITIVE_INFINITY;
  for(Broken b:broken){Vec3 center=Vec3.atCenterOf(b.pos),delta=center.subtract(eye);double along=delta.dot(dir);
   if(along<0||along>12||along>obstruction+.85||delta.subtract(dir.scale(along)).lengthSqr()>1.5||!mayChange(p,b.pos)||!l.getBlockState(b.pos).isAir()||!b.state.canSurvive(l,b.pos))continue;
   double rank=delta.subtract(dir.scale(along)).lengthSqr()*12+along*.12;
   if(rank<score){candidate=b;score=rank;}
  }
  return candidate!=null&&restoreBlock(p,Vec3.atCenterOf(candidate.pos));
 }
 boolean goldExperience(ServerPlayer p,BlockPos pos){
  if(!ownBlock(p,pos))return false;var l=p.level();var original=l.getBlockState(pos);
  if(!l.getBlockState(pos.above()).isAir()||!l.destroyBlock(pos,false))return false;
  placed.get(l).remove(pos);boolean success=false;
  int first=l.random.nextInt(4);
  for(int attempt=0;attempt<4&&!success;attempt++){
   int kind=(first+attempt)%4;
   if(kind==0||kind==1){BlockState plant=(kind==0?Blocks.POPPY:Blocks.DANDELION).defaultBlockState();if(plant.canSurvive(l,pos))success=l.setBlockAndUpdate(pos,plant);}
   else if(kind==2)success=EntityType.CHICKEN.spawn(l,pos,EntitySpawnReason.EVENT)!=null;
   else success=EntityType.RABBIT.spawn(l,pos,EntitySpawnReason.EVENT)!=null;
  }
  if(!success&&l.getBlockState(pos).isAir()){l.setBlockAndUpdate(pos,original);recordPlacement(p,pos);}
  return success;
 }
 boolean eraseOwnBlock(ServerPlayer p,BlockPos pos){
  if(!ownBlock(p,pos))return false;
  if(!p.level().destroyBlock(pos,false))return false;
  placed.get(p.level()).remove(pos);return true;
 }
 boolean shortStep(ServerPlayer p){
  Vec3 start=p.position(),dir=p.getLookAngle().multiply(1,0,1).normalize(),best=start;
  for(int i=1;i<=8;i++){var next=start.add(dir.scale(i*.5));if(!safePosition(p,next))break;best=next;}
  if(best.distanceToSqr(start)<1)return false;warp(p,best);return true;
 }
 boolean doorPreview(ServerPlayer p,LivingEntity target){
  if(target==null||target==p||target instanceof ServerPlayer other&&!other.getTags().contains(DOOR_CONSENT))return false;
  doorTarget=target.getUUID();doorUntil=clock(p)+200;
  Component stats=Component.literal(target.getName().getString()+"\nHP "+target.getHealth()+" / "+target.getMaxHealth()+"\nВыбери правило:\n");
  var page=stats.copy();for(String rule:List.of("calm","weak","slow"))page.append(Component.literal("["+rule+"]\n").withStyle(style->style.withClickEvent(new ClickEvent.RunCommand("/stand door rule "+rule))));
  var hand=p.getMainHandItem();if(hand.is(Items.WRITABLE_BOOK)){
   ItemStack book=new ItemStack(Items.WRITTEN_BOOK);
   book.set(DataComponents.WRITTEN_BOOK_CONTENT,new WrittenBookContent(Filterable.passThrough("Heaven's Door"),p.getGameProfile().getName(),0,List.of(Filterable.<Component>passThrough(page)),true));
   hand.shrink(1);if(hand.isEmpty()){p.setItemInHand(InteractionHand.MAIN_HAND,book);p.openItemGui(book,InteractionHand.MAIN_HAND);}else p.getInventory().placeItemBackInInventory(book);
  }
  p.sendSystemMessage(page);return true;
 }
 boolean doorRule(ServerPlayer p,String rule){
  if(!activePower(p,7)||remaining(p)>0||doorTarget==null||clock(p)>doorUntil||!List.of("calm","weak","slow").contains(rule))return false;
  var e=p.level().getEntity(doorTarget);if(!(e instanceof LivingEntity target)||!target.isAlive()||target.distanceToSqr(p)>256)return false;
  if(target instanceof ServerPlayer other&&!other.getTags().contains(DOOR_CONSENT))return false;
  if(rule.equals("calm")){
   if(!(target instanceof Mob mob))return false;
   mob.setTarget(null);mob.getNavigation().stop();mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,200,4));
  }else target.addEffect(new MobEffectInstance(rule.equals("weak")?MobEffects.WEAKNESS:MobEffects.SLOWNESS,400,2));
  doorTarget=null;award(p,7,true);return true;
 }
 boolean startFast(ServerPlayer p){
  if(fastFields.containsKey(p.level()))return false;fastFields.put(p.level(),new FastField(p.getUUID(),p.level().getGameTime()+FAST_TICKS));return true;
 }
 static void accelerate(ServerLevel l){
  var f=fastFields.get(l);if(f==null)return;var p=owner(l,f.owner());
  long now=l.getGameTime();if(p==null||!p.isAlive()||id(p)!=8||!p.getTags().contains(ON)||now>=f.until()){fastFields.remove(l);return;}
  l.setDayTime(l.getDayTime()+1+(FAST_TICKS-(f.until()-now))/20);
  if(!f.awarded){f.awarded=true;recordCast(p,8,true);}
  if(now%4==0){
   p.addEffect(new MobEffectInstance(MobEffects.SPEED,10,0));
   for(var e:l.getEntities(p,p.getBoundingBox().inflate(12),x->!(x instanceof ServerPlayer)&&!frozen(x))){
    var v=e.getDeltaMovement();if(v.lengthSqr()>.001&&v.lengthSqr()<2.25)e.setDeltaMovement(v.scale(1.12));
   }
  }
  if(now%10==0){
   var center=p.blockPosition();int grown=0;
   for(var pos:BlockPos.betweenClosed(center.offset(-4,-2,-4),center.offset(4,2,4))){
    if(grown>=12)break;if(!l.hasChunkAt(pos)||!p.mayInteract(l,pos))continue;
    var b=l.getBlockState(pos);var block=b.getBlock();
    if((block instanceof CropBlock||block instanceof SaplingBlock||block instanceof SweetBerryBushBlock)&&b.isRandomlyTicking()){
     b.randomTick(l,pos,l.random);grown++;
    }
   }
  }
  int worked=0;var center=p.blockPosition();int cx=p.chunkPosition().x,cz=p.chunkPosition().z;
  for(int x=cx-1;x<=cx+1;x++)for(int z=cz-1;z<=cz+1;z++){
   var chunk=l.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
   for(var be:new ArrayList<>(chunk.getBlockEntities().values())){
    if(worked>=8)break;var pos=be.getBlockPos();
    if(be instanceof AbstractFurnaceBlockEntity furnace&&!be.isRemoved()&&pos.closerToCenterThan(p.position(),12)&&p.mayInteract(l,pos)){
     AbstractFurnaceBlockEntity.serverTick(l,pos,l.getBlockState(pos),furnace);worked++;
    }
   }
  }
 }
 static String encodeZipper(Zipper door){return ZIPPER_KEY+door.dimension+"|"+door.a.x+"|"+door.a.y+"|"+door.a.z+"|"+door.b.x+"|"+door.b.y+"|"+door.b.z+"|"+door.wall.getX()+"|"+door.wall.getY()+"|"+door.wall.getZ()+"|"+(door.open?"1":"0");}
 static boolean finiteZipperPoint(Vec3 pos){return Double.isFinite(pos.x)&&Double.isFinite(pos.y)&&Double.isFinite(pos.z)&&Math.abs(pos.x)<=30_000_000&&Math.abs(pos.z)<=30_000_000&&Math.abs(pos.y)<2048;}
 static boolean zipperGeometry(Zipper door){
  if(door==null||door.dimension.isBlank()||!finiteZipperPoint(door.a)||!finiteZipperPoint(door.b))return false;
  Vec3 delta=door.b.subtract(door.a);double dist=delta.lengthSqr();if(dist<1||dist>64||Math.abs(delta.y)>1.5)return false;
  double dx=delta.x,dz=delta.z,length=dx*dx+dz*dz;if(length<1)return false;
  double wx=door.wall.getX()+.5-door.a.x,wz=door.wall.getZ()+.5-door.a.z;
  double along=(wx*dx+wz*dz)/length;
  return along>.03&&along<.97&&Math.pow(wx-along*dx,2)+Math.pow(wz-along*dz,2)<=2.25&&door.wall.getY()+.5>=Math.min(door.a.y,door.b.y)&&door.wall.getY()+.5<=Math.max(door.a.y,door.b.y)+2.5;
 }
 static Zipper parseZipper(String tag){
  if(tag==null||!tag.startsWith(ZIPPER_KEY)||tag.length()>400)return null;
  try{String[] a=tag.substring(ZIPPER_KEY.length()).split("\\|",-1);if(a.length!=11||!List.of("0","1").contains(a[10]))return null;
   var door=new Zipper(a[0],new Vec3(Double.parseDouble(a[1]),Double.parseDouble(a[2]),Double.parseDouble(a[3])),new Vec3(Double.parseDouble(a[4]),Double.parseDouble(a[5]),Double.parseDouble(a[6])),new BlockPos(Integer.parseInt(a[7]),Integer.parseInt(a[8]),Integer.parseInt(a[9])),a[10].equals("1"));
   return zipperGeometry(door)?door:null;
  }catch(NumberFormatException ignored){return null;}
 }
 static Zipper getZipper(ServerPlayer p){for(String tag:p.getTags()){Zipper door=parseZipper(tag);if(door!=null)return door;}return null;}
 static void clearZipper(ServerPlayer p){p.getTags().removeIf(t->t.startsWith(ZIPPER_KEY));}
 static boolean saveZipper(ServerPlayer p,Zipper door){if(!zipperGeometry(door))return false;clearZipper(p);return p.addTag(encodeZipper(door));}
 static int zipperSide(Zipper door,Vec3 from){double a=door.a.distanceToSqr(from),b=door.b.distanceToSqr(from);return Math.min(a,b)>6.25?-1:a<=b?0:1;}
 static boolean zipperValid(ServerPlayer p,Zipper door){
  if(!zipperGeometry(door)||!dimension(p).equals(door.dimension)||!safePosition(p,door.a)||!safePosition(p,door.b)||!mayChange(p,door.wall))return false;
  var l=p.level();if(l.getBlockState(door.wall).getCollisionShape(l,door.wall).isEmpty())return false;
  Vec3 delta=door.b.subtract(door.a);int steps=(int)Math.ceil(Math.sqrt(delta.lengthSqr())*2);
  boolean obstructed=false;for(int n=0;n<=steps;n++){
   Vec3 sample=door.a.add(delta.scale((double)n/steps));BlockPos at=BlockPos.containing(sample);
   if(!l.hasChunkAt(at)||!l.hasChunkAt(at.above())||!p.mayInteract(l,at)||!p.mayInteract(l,at.above()))return false;
   if(!l.noCollision(p,p.getBoundingBox().move(sample.subtract(p.position()))))obstructed=true;
  }return obstructed;
 }
 void showZipper(ServerPlayer p,Zipper door){var l=p.level();Vec3 center=Vec3.atCenterOf(door.wall);for(int n=-3;n<=3;n++)l.sendParticles(door.open?ParticleTypes.END_ROD:ParticleTypes.SMOKE,center.x,center.y+n*.23,center.z,1,0,0,0,0);}
 boolean toggleZipper(ServerPlayer p){
  Zipper door=getZipper(p);if(door==null||!dimension(p).equals(door.dimension)||zipperSide(door,p.position())<0||!zipperValid(p,door))return false;
  var changed=new Zipper(door.dimension,door.a,door.b,door.wall,!door.open);if(!saveZipper(p,changed))return false;showZipper(p,changed);msg(p,changed.open?"Sticky Fingers: проход открыт.":"Sticky Fingers: проход закрыт.");return true;
 }
 boolean traverseZipper(ServerPlayer p,Zipper door){
  if(!door.open||!zipperValid(p,door))return false;int side=zipperSide(door,p.position());if(side<0)return false;
  Vec3 destination=side==0?door.b:door.a;if(destination.distanceToSqr(p.position())<1)return false;
  showZipper(p,door);warp(p,destination);return true;
 }
 boolean zipper(ServerPlayer p,HitResult hit){
  Zipper existing=getZipper(p);
  if(existing!=null&&dimension(p).equals(existing.dimension)&&zipperSide(existing,p.position())>=0){
   if(!existing.open){msg(p,"Sticky Fingers: проход закрыт; X — открыть.");return false;}
   if(traverseZipper(p,existing))return true;
  }
  if(hit.getType()!=HitResult.Type.BLOCK||!(hit instanceof BlockHitResult block))return false;
  var l=p.level();var start=block.getBlockPos();if(block.getDirection()==Direction.UP||block.getDirection()==Direction.DOWN||!mayChange(p,start)||l.getBlockState(start).getCollisionShape(l,start).isEmpty()||hit.getLocation().distanceToSqr(p.getEyePosition())>9)return false;
  Direction through=block.getDirection().getOpposite();Vec3 dir=new Vec3(through.getStepX(),0,through.getStepZ());boolean wall=false;
  for(int i=1;i<=12;i++){
   var next=hit.getLocation().add(dir.scale(i*.5)).add(0,-p.getEyeHeight(),0);
   var pos=BlockPos.containing(next);if(!l.hasChunkAt(pos)||!p.mayInteract(l,pos))return false;
   if(!l.getBlockState(pos).getCollisionShape(l,pos).isEmpty()||!l.noCollision(p,p.getBoundingBox().move(next.subtract(p.position())))){wall=true;continue;}
   if(wall&&safePosition(p,next)){
    var door=new Zipper(dimension(p),p.position(),next,start,true);
    if(!zipperValid(p,door)||!saveZipper(p,door))return false;
    return traverseZipper(p,door);
   }
  }return false;
 }
 static boolean replayNearby(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&p.level().players().stream().anyMatch(v->v!=p&&id(v)==10&&v.isAlive()&&!v.isSpectator()&&v.distanceToSqr(p)<=1024);}
 static int observedAction(ServerPlayer p){return (p.isShiftKeyDown()?1:0)|(p.getAttackAnim(0f)>0?2:0)|(p.isSprinting()?REPLAY_SPRINT:0)|(!p.onGround()?REPLAY_AIR:0);}
 static void pruneReplay(ArrayDeque<ReplayFrame> tape,long now){while(!tape.isEmpty()&&(now-tape.getFirst().tick>1200||tape.size()>REPLAY_LIMIT))tape.removeFirst();}
 static void recordReplayAction(ServerPlayer p,int action,Vec3 target){
  if(!replayNearby(p))return;var l=p.level();long now=l.getGameTime();var tape=replays.computeIfAbsent(l,x->new ArrayDeque<>());
  tape.addLast(new ReplayFrame(p.getUUID(),now,p.position(),observedAction(p)|action,p.getYRot(),p.getXRot(),target));pruneReplay(tape,now);
 }
 static void recordReplay(ServerLevel l){
  if(l.getGameTime()%REPLAY_INTERVAL!=0)return;
  var viewers=l.players().stream().filter(p->id(p)==10&&p.isAlive()&&!p.isSpectator()).toList();if(viewers.isEmpty()){replays.remove(l);return;}
  var tape=replays.computeIfAbsent(l,x->new ArrayDeque<>());long now=l.getGameTime();
  for(var p:l.players())if(p.isAlive()&&!p.isSpectator()&&viewers.stream().anyMatch(v->v!=p&&v.distanceToSqr(p)<=1024))tape.addLast(new ReplayFrame(p.getUUID(),now,p.position(),observedAction(p),p.getYRot(),p.getXRot(),null));
  pruneReplay(tape,now);
 }
 void replayTick(ServerPlayer p){
  var l=p.level();long elapsed=l.getGameTime()-playbackStart;int played=0;
  while(!playback.isEmpty()&&played<8&&playback.getFirst().tick-playbackOrigin<=elapsed){
   played++;var f=playback.removeFirst();if(!l.hasChunkAt(BlockPos.containing(f.pos)))continue;
   if(!replayAwarded){replayAwarded=true;recordCast(p,10,true);}
   l.sendParticles((f.action&2)!=0?ParticleTypes.CRIT:(f.action&1)!=0?ParticleTypes.CLOUD:ParticleTypes.END_ROD,f.pos.x,f.pos.y+.7,f.pos.z,3,.12,.18,.12,0);
   double yaw=Math.toRadians(f.yaw),pitch=Math.toRadians(f.pitch);Vec3 direction=new Vec3(-Math.sin(yaw)*Math.cos(pitch),-Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
   Vec3 face=f.pos.add(0,(f.action&1)!=0?1.2:1.55,0);
   for(int segment=0;segment<=3;segment++){Vec3 point=face.add(direction.scale(segment*.25));l.sendParticles(ParticleTypes.END_ROD,point.x,point.y,point.z,1,0,0,0,0);}
   if((f.action&REPLAY_SPRINT)!=0||(f.action&REPLAY_AIR)!=0)l.sendParticles(ParticleTypes.CLOUD,f.pos.x,f.pos.y+.1,f.pos.z,2,.15,.06,.15,0);
   if(f.target!=null&&l.hasChunkAt(BlockPos.containing(f.target)))l.sendParticles((f.action&REPLAY_HIT)!=0?ParticleTypes.CRIT:(f.action&REPLAY_BREAK)!=0?ParticleTypes.SMOKE:ParticleTypes.END_ROD,f.target.x,f.target.y,f.target.z,7,.2,.2,.2,0);
  }
 }
 static List<ReplayFrame> replayWindow(Collection<ReplayFrame> tape,ReplayFrame anchor){
  var same=tape.stream().filter(f->f.player.equals(anchor.player)&&f.tick>=anchor.tick-100&&f.tick<=anchor.tick+100).toList();
  int pivot=same.lastIndexOf(anchor);if(pivot<0)return List.of();int left=pivot,right=pivot;
  while(right-left+1<REPLAY_PLAYBACK_LIMIT){
   boolean before=left>0&&same.get(left).tick-same.get(left-1).tick<=REPLAY_INTERVAL;
   boolean after=right+1<same.size()&&same.get(right+1).tick-same.get(right).tick<=REPLAY_INTERVAL;
   if(!before&&!after)break;
   long back=before?anchor.tick-same.get(left-1).tick:Long.MAX_VALUE,forward=after?same.get(right+1).tick-anchor.tick:Long.MAX_VALUE;
   if(before&&(!after||back<forward||(back==forward&&pivot-left<=right-pivot)))left--;else right++;
  }return List.copyOf(same.subList(left,right+1));
 }
 boolean replay(ServerPlayer p,Vec3 place){
  var tape=replays.get(p.level());if(tape==null)return false;
  var candidates=tape.stream().filter(f->!f.player.equals(p.getUUID())&&f.pos.distanceToSqr(place)<=64).toList();if(candidates.isEmpty())return false;
  ReplayFrame anchor=candidates.getLast();UUID who=anchor.player;playback.clear();replayAwarded=false;
  playback.addAll(replayWindow(tape,anchor));
  if(playback.isEmpty())return false;playbackStart=p.level().getGameTime();playbackOrigin=playback.getFirst().tick;
  msg(p,"Moody Blues: воспроизведение "+playback.size()+" исторических кадров игрока, движения и действия отмечены частицами.");return true;
 }
 boolean locate(ServerPlayer p,String target){
  if(!activePower(p,11)){msg(p,"Paisley Park: сначала призови стенд.");return false;}if(remaining(p)>0){msg(p,"Paisley Park: перезарядка "+((remaining(p)+19)/20)+" сек.");return false;}if(!p.isHolding(Core.item("phone"))){msg(p,"Paisley Park: возьми телефон в руку.");return false;}var l=p.level();BlockPos pos=null;
  switch(target){
   case "teiku","dodo","club"->pos=Places.locate(p,target);
   case "item"->{var held=p.getOffhandItem();var e=l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(48),x->held.isEmpty()||x.getItem().is(held.getItem())).stream().min(Comparator.comparingDouble(x->x.distanceToSqr(p))).orElse(null);if(e!=null)pos=e.blockPosition();}
   case "village"->pos=l.findNearestMapStructure(net.minecraft.tags.StructureTags.VILLAGE,p.blockPosition(),16,false);
   default->{return false;}
  }
  if(pos==null){msg(p,"Paisley Park: цель не найдена в доступном радиусе.");return false;}route=pos.immutable();routeUntil=l.getGameTime()+2400;msg(p,"Paisley Park: маршрут "+route.toShortString());routeTick(p);award(p,11,!target.equals("item"));return true;
 }
 void routeTick(ServerPlayer p){
  if(id(p)!=11||!p.getTags().contains(ON)||p.level().getGameTime()>=routeUntil){route=null;return;}
  Vec3 to=Vec3.atCenterOf(route).subtract(p.position());if(to.lengthSqr()<9){msg(p,"Paisley Park: вы на месте");route=null;return;}
  Vec3 at=p.position();var l=p.level();
  // Short collision-aware guidance only; never loads chunks or pretends to
  // compute a global path. Test adjacent feet/head space and walkable support.
  for(int n=0;n<8;n++){
   BlockPos here=BlockPos.containing(at);BlockPos best=null;double score=Double.POSITIVE_INFINITY;
   for(Direction direction:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST))for(int rise:new int[]{0,1,-1}){
    BlockPos next=here.relative(direction).offset(0,rise,0);Vec3 center=Vec3.atBottomCenterOf(next);
    if(!l.hasChunkAt(next)||!l.hasChunkAt(next.below())||!l.hasChunkAt(next.above())||!safePosition(p,center)||l.getBlockState(next.below()).getCollisionShape(l,next.below()).isEmpty())continue;
    double distance=next.distSqr(route);if(distance>=here.distSqr(route)||distance>=score)continue;
    score=distance;best=next;
   }
   if(best==null)break;at=Vec3.atBottomCenterOf(best);l.sendParticles(ParticleTypes.END_ROD,at.x,at.y+.5,at.z,1,0,0,0,0);
  }
  p.displayClientMessage(Component.literal("Paisley Park: "+(int)to.length()+" блоков • "+route.toShortString()),true);
 }
 void automaticStand(ServerPlayer p){
  if(remaining(p)>0)return;
  if(activePower(p,12)&&harvest(p))award(p,12,false);
  else if(activePower(p,14)&&calamity(p))award(p,14,true);
 }
 boolean harvest(ServerPlayer p){
  int before=Core.balance(p);boolean collected=false;var l=p.level();
  var candidates=l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(24),x->!x.isRemoved()&&!x.hasPickUpDelay()&&x.distanceToSqr(p)<=576).stream()
    .sorted(Comparator.comparingInt((ItemEntity item)->item.getItem().is(Core.item("money"))?0:1).thenComparingDouble(item->item.distanceToSqr(p))).limit(64).toList();
  // Use native pickup semantics: item ownership reservation, inventory capacity
  // and pickup delay remain authoritative. Never move or discard denied drops.
  for(var e:candidates){
   if(e.isRemoved()||e.hasPickUpDelay())continue;int count=e.getItem().getCount();Vec3 pos=e.position();e.playerTouch(p);
   if(e.isRemoved()||e.getItem().getCount()<count){collected=true;l.sendParticles(ParticleTypes.END_ROD,pos.x,pos.y+.25,pos.z,2,.15,.15,.15,0);}
  }
  if(Core.balance(p)>before)Core.win(p,140);return collected;
 }
 boolean prepareMeal(ServerPlayer p){
  var x=p.getMainHandItem();var base=x.get(DataComponents.CONSUMABLE);
  if(x.isEmpty()||!x.has(DataComponents.FOOD)||base==null||x.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr(PEARL,false))return false;
  var meal=x.copyWithCount(1);List<ConsumeEffect> effects=new ArrayList<>(base.onConsumeEffects());
  effects.add(new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(MobEffects.INSTANT_HEALTH,1,1),new MobEffectInstance(MobEffects.REGENERATION,200,1))));
  // Exactly one deterministic side-effect profile per prepared serving; no
  // permanent attributes, forced teleport, or block/world changes.
  int oddity=p.level().random.nextInt(4);
  var odd=switch(oddity){case 0->new MobEffectInstance(MobEffects.NAUSEA,100);case 1->new MobEffectInstance(MobEffects.GLOWING,400);case 2->new MobEffectInstance(MobEffects.SLOWNESS,100,1);default->new MobEffectInstance(MobEffects.BLINDNESS,40);};
  effects.add(new ApplyStatusEffectsConsumeEffect(odd,.35f));
  meal.set(DataComponents.CONSUMABLE,new Consumable(base.consumeSeconds(),base.animation(),base.sound(),base.hasConsumeParticles(),effects));
  CustomData.update(DataComponents.CUSTOM_DATA,meal,t->t.putBoolean(PEARL,true));
  meal.set(DataComponents.CUSTOM_NAME,Component.literal("Pearl Jam • "+x.getHoverName().getString()));
  x.shrink(1);if(x.isEmpty())p.setItemInHand(InteractionHand.MAIN_HAND,meal);else p.getInventory().placeItemBackInInventory(meal);
  return true;
 }
 boolean calamity(ServerPlayer p){
  var l=p.level();var targets=new LinkedHashSet<LivingEntity>();
  for(var m:l.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(20),m->m.getTarget()==p&&m.isAlive()&&m.distanceToSqr(p)<=400).stream().sorted(Comparator.comparingDouble(m->m.distanceToSqr(p))).limit(16).toList())targets.add(m);
  if(aggressor!=null&&clock(p)<aggressorUntil&&l.getEntity(aggressor) instanceof LivingEntity a&&a.distanceToSqr(p)<=400)targets.add(a);
  boolean hurt=false;for(var t:targets.stream().sorted(Comparator.comparingDouble(t->t.distanceToSqr(p))).limit(16).toList()){
   // Distinct server-side outcomes with no block destruction or real falling
   // blocks: a stumbling accident, a brief burning accident, or direct impact.
   int incident=l.random.nextInt(3);float damage=incident==0?8:incident==1?10:14;
   if(standDamage(p,t,damage)){
    hurt=true;
    if(t.isAlive())switch(incident){
     case 0->{t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,80,2));l.sendParticles(ParticleTypes.CLOUD,t.getX(),t.getY()+.2,t.getZ(),10,.3,.1,.3,0);}
     case 1->{t.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,80,1));l.sendParticles(ParticleTypes.FLAME,t.getX(),t.getY()+1,t.getZ(),12,.3,.5,.3,.02);}
     default->l.sendParticles(ParticleTypes.CRIT,t.getX(),t.getY()+1,t.getZ(),16,.3,.5,.3,.1);
    }
   }
  }
  return hurt;
 }
 static void recordCast(ServerPlayer p,int i,boolean specific){
  if(specific)Core.win(p,128+i);p.addTag("cast"+i);
  for(int j=0;j<15;j++)if(!p.getTags().contains("cast"+j))return;
  Core.win(p,143);
 }
 void award(ServerPlayer p,int i,boolean specific){setCooldown(p,cooldownTicks(Drinks.teaBoost(p)));visual(p,2);recordCast(p,i,specific);}
 boolean cast(ServerPlayer p,String op){
  if(op.equals("info")){showGuide(p);return true;}
  int i=id(p);if(i<0){msg(p,StandGuide.noStand());return false;}
  if(!p.isAlive()||p.isSpectator()){msg(p,"Стенд недоступен в этом состоянии.");return false;}
  if(frozen(p)){msg(p,"Ты заморожен остановкой времени.");return false;}
  if(op.equals("summon")){
   boolean dismissed=p.removeTag(ON);if(!dismissed)p.addTag(ON);else{phase=0;route=null;doorTarget=null;playback.clear();}
   Core.sound(p,"stand.summon");visual(p,dismissed?4:1);
   msg(p,names[i]+(dismissed?": отозван.":": призван! "+StandGuide.get(i).shortText()+". C — подробности."));return true;
  }
  boolean extra=op.equals("extra");if(!extra&&!op.equals("use"))return false;
  if(!p.getTags().contains(ON)){msg(p,"Сначала призови "+names[i]+" (по умолчанию R или /stand summon). C — справка.");return false;}
  if(i==3){msg(p,"Bites the Dust: снимок 60 секунд назад нужен для автоматического возврата после смертельного урона. "+StandGuide.statusHint(i,statusFlags(p,i)));return false;}
  if(extra&&!StandGuide.extraAvailable(i)){msg(p,names[i]+": дополнительной способности нет. C — справка.");return false;}
  if(i==9&&extra){boolean toggled=toggleZipper(p);if(!toggled)msg(p,"Sticky Fingers: рядом нет доступного прохода.");return toggled;}
  cd=remaining(p);if(cd>0){msg(p,names[i]+": перезарядка "+((cd+19)/20)+" сек.");return false;}
  var l=p.level();var t=aim(p,16);var x=p.getMainHandItem();
  var hit=p.pick(12,0,false);var pos=hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK?b.getBlockPos():BlockPos.containing(hit.getLocation());
  boolean success=false,specific=true;
  switch(i){
   case 0->success=freezeWorld(p);
   case 1->{prediction(p);if(extra)return true;phase=80;p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,80));msg(p,"King Crimson: 4 секунды пропущенного времени — обычный урон не действует.");success=true;}
   case 2->{String token=pendingBomb(p);if(!extra){if(token!=null){msg(p,"Метка уже поставлена. X — взорвать, /stand bomb cancel — отменить.");return false;}if(!armBomb(p)){msg(p,"Killer Queen: нужен предмет в главной руке.");return false;}return true;}if(token==null){msg(p,"Сначала пометь предмет с помощью Z.");return false;}success=detonateBomb(p);specific=false;}
   case 4->{if(extra||(!x.isDamaged()&&t==null))success=restoreAimedBlock(p);
    if(!success&&!extra){specific=false;if(t!=null&&t!=p&&t.getHealth()<t.getMaxHealth()){t.heal(12);success=true;}
     else if(x.isDamaged()){x.setDamageValue(0);success=true;}}
   }
   case 5->success=hit.getType()==HitResult.Type.BLOCK&&goldExperience(p,pos);
   case 6->{if(extra){success=shortStep(p);specific=false;}
    else{success=hit.getType()==HitResult.Type.BLOCK&&eraseOwnBlock(p,pos);if(!success&&t!=null&&t!=p){if(t instanceof ServerPlayer other&&!p.canHarmPlayer(other))break;specific=false;t.setDeltaMovement(p.position().subtract(t.position()).normalize().scale(2));t.hurtMarked=true;success=true;}}}
   case 7->{boolean preview=doorPreview(p,t);if(!preview)msg(p,StandGuide.failure(i));return preview;}
   case 8->{success=startFast(p);if(success){p.level().sendParticles(ParticleTypes.END_ROD,p.getX(),p.getY()+1,p.getZ(),32,1.6,.6,1.6,.03);msg(p,"Made in Heaven: ускорение началось на 10 секунд.");}}
   case 9->success=zipper(p,hit);
   case 10->success=replay(p,hit.getLocation());
   case 11->{return locate(p,extra?"item":"village");}
   case 12->{success=harvest(p);specific=false;}
   case 13->success=prepareMeal(p);
   case 14->success=calamity(p);
   default->{return false;}
  }
  if(success){if(i==0||i==8||i==10){setCooldown(p,cooldownTicks(Drinks.teaBoost(p)));visual(p,2);}else award(p,i,specific);if(extra)visual(p,3);p.displayClientMessage(Component.literal(names[i]+": способность применена"),true);}
  else msg(p,names[i]+": "+StandGuide.failure(i));
  return success;
 }
}
