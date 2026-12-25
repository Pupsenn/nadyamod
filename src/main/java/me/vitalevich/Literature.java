package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import static me.vitalevich.Core.*;

public final class Literature {
    private static final String[] IDS={"spider_thread","grove","nose","rashomon"};
    public static EnchantmentInstance offer(RegistryAccess ra, ItemStack s,int seed){
        if(s.isEmpty()||s.isEnchanted()||s.is(Items.ENCHANTED_BOOK))return null;
        if(!s.is(item("glasses")) && Math.floorMod(seed,3)!=0)return null;
        var reg=ra.lookupOrThrow(Registries.ENCHANTMENT);
        for(String name:IDS){
            if(s.is(Items.BOOK)&&!name.equals(IDS[seed&3]))continue;
            var h=reg.get(id(name));
            if(h.isPresent()&&(s.is(Items.BOOK)||h.get().value().isSupportedItem(s)))
                return new EnchantmentInstance(h.get(),1);
        }
        return null;
    }
    private static boolean has(ItemStack s,int i){
        return !s.isEmpty()&&EnchantmentHelper.getEnchantmentsForCrafting(s).keySet()
            .stream().anyMatch(h->h.is(id(IDS[i])));
    }
    private static boolean wearing(ServerPlayer p,EquipmentSlot slot,int i){
        ItemStack s=p.getItemBySlot(slot);
        return !s.is(Items.ENCHANTED_BOOK)&&has(s,i);
    }

    private record Web(ServerLevel level, Vec3 point,long end,float damage){}
    private static final Map<ServerPlayer,Web> webs=new WeakHashMap<>();
    private static final String WEB_COOLDOWN="nadya.web.cooldown:";
    static long webCooldown(ServerPlayer p){
        for(String tag:p.getTags())if(tag.startsWith(WEB_COOLDOWN))try{return Math.max(0,Long.parseLong(tag.substring(WEB_COOLDOWN.length()))-p.getServer().overworld().getGameTime());}catch(NumberFormatException ignored){}
        return 0;
    }
    private static void setWebCooldown(ServerPlayer p){p.getTags().removeIf(t->t.startsWith(WEB_COOLDOWN));p.addTag(WEB_COOLDOWN+(p.getServer().overworld().getGameTime()+6000));}
    public static boolean catchFall(ServerPlayer p,DamageSource source,float amount){
        long now=p.level().getGameTime();
        if(!source.is(DamageTypes.FALL)||!wearing(p,EquipmentSlot.FEET,0)
                ||webCooldown(p)>0)return false;
        Vec3 point=p.position();
        if(p.level().noCollision(p,p.getBoundingBox().move(0,1,0)))point=point.add(0,1,0);
        webs.put(p,new Web(p.level(),point,now+100,amount));
        setWebCooldown(p);
        return true;
    }
    private static void webTick(ServerPlayer p){
        Web w=webs.get(p);
        if(w==null)return;
        if(!p.isAlive()||p.level()!=w.level||p.distanceToSqr(w.point)>9){
            webs.remove(p);return;
        }
        p.resetFallDistance();
        if(p.level().getGameTime()>=w.end){
            webs.remove(p);win(p,62);return;
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.teleportTo(w.point.x,w.point.y,w.point.z);
        for(int i=0;i<14;i++)p.level().sendParticles(ParticleTypes.END_ROD,
            p.getX(),p.getY()+1.9+i*.22,p.getZ(),1,0,0,0,0);
    }
    private static void snap(ServerPlayer p){
        Web w=webs.remove(p);
        if(w==null)return;
        p.invulnerableTime=0;
        p.hurtServer(p.level(),p.damageSources().fall(),w.damage);
        if(p.isDeadOrDying())win(p,66);
    }

    private static void hunger(ServerPlayer p){
        var attr=p.getAttribute(Attributes.ATTACK_DAMAGE);
        var key=id("rashomon_power");
        int food=p.getFoodData().getFoodLevel();
        double bonus=!wearing(p,EquipmentSlot.CHEST,3)||food>15?0:
            food>10?.1:food>5?.25:food>0?.5:1;
        var old=attr.getModifier(key);
        if((old==null?0:old.amount())==bonus)return;
        attr.removeModifier(key);
        if(bonus>0)attr.addTransientModifier(new AttributeModifier(key,bonus,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private static void kill(ServerPlayer p,LivingEntity victim){
        if(!(victim instanceof Mob))return;
        if(wearing(p,EquipmentSlot.CHEST,3)&&p.getFoodData().getFoodLevel()==0)win(p,65);
        if(!wearing(p,EquipmentSlot.MAINHAND,1))return;
        for(Mob m:p.level().getEntitiesOfClass(Mob.class,victim.getBoundingBox().inflate(16),
                m->m.isAlive()&&m.distanceToSqr(victim)<=256&&!BossSystem.boss(m))){
            boolean angry=m instanceof NeutralMob n&&p.getUUID().equals(n.getPersistentAngerTarget());
            if(!angry&&m.getTarget()!=p)continue;
            if(m instanceof NeutralMob n)n.stopBeingAngry();
            m.setTarget(null);
            m.setLastHurtByMob(null);
            m.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
            m.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ANGRY_AT);
            m.getNavigation().stop();
            win(p,63);
        }
    }

    public record Scent(List<BlockPos> points) implements CustomPacketPayload {
        public static final Type<Scent> TYPE=new Type<>(id("scent"));
        public Type<Scent> type(){return TYPE;}
    }
    private static boolean food(ItemStack s){
        if(s.isEmpty())return false;
        if(s.has(DataComponents.FOOD))return true;
        for(int i=0;i<6;i++)if(s.getItem()==Core.items.get("pizza_"+i))return true;
        return false;
    }
    private static void sniff(ServerPlayer p){
        var l=p.level();
        var vendors=l.getEntitiesOfClass(Villager.class,p.getBoundingBox().inflate(128),
            v->v.isAlive()&&v.getTags().contains("nadya_npc_1")&&p.distanceToSqr(v)<=16384);
        boolean dodo=!vendors.isEmpty();if(dodo)win(p,64);
        int r=dodo?128:32;
        Set<BlockPos> pts=new LinkedHashSet<>();vendors.forEach(v->pts.add(v.blockPosition()));
        for(var e:l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(r),
                e->e.distanceToSqr(p)<=r*r&&food(e.getItem())))pts.add(e.blockPosition());
        int cx=p.chunkPosition().x,cz=p.chunkPosition().z;
        for(int x=cx-r/16;x<=cx+r/16;x++)for(int z=cz-r/16;z<=cz+r/16;z++){
            var chunk=l.getChunkSource().getChunkNow(x,z);
            if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values()){
                if(!(be instanceof Container c)||!be.getBlockPos().closerToCenterThan(p.position(),r)
                    ||be instanceof RandomizableContainerBlockEntity loot&&loot.getLootTable()!=null)continue;
                for(int i=0;i<c.getContainerSize();i++)if(food(c.getItem(i))){
                    pts.add(be.getBlockPos());break;
                }
            }
        }
        if(ServerPlayNetworking.canSend(p,Scent.TYPE))ServerPlayNetworking.send(p,new Scent(pts.stream().limit(256).toList()));
    }
    private static void books(ServerPlayer p){
        var inv=p.getInventory();
        int mask=0;
        for(int j=0;j<inv.getContainerSize();j++){
            ItemStack s=inv.getItem(j);
            boolean book=s.is(Items.ENCHANTED_BOOK);
            if(!book&&!s.isEnchanted())continue;
            for(int i=0;i<4;i++)if(has(s,i)){
                win(p,57);
                if(!book)continue;
                mask|=1<<i;
                var lore=s.getOrDefault(DataComponents.LORE,ItemLore.EMPTY);
                String author="Рюноскэ Акутагава";
                if(lore.lines().size()<256&&lore.lines().stream().noneMatch(line->line.getString().equals(author)))
                    s.set(DataComponents.LORE,lore.withLineAdded(Component.literal(author)
                        .withStyle(ChatFormatting.GOLD,ChatFormatting.ITALIC)));
            }
        }
        if(mask==15)win(p,67);
    }
    public static void init(){
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
            for(String tag:old.getTags())if(tag.startsWith(WEB_COOLDOWN))next.addTag(tag);
        });
        PayloadTypeRegistry.playS2C().register(Scent.TYPE,BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(256))
            .map(Scent::new,Scent::points));
        ServerTickEvents.END_WORLD_TICK.register(l->{
            for(var p:l.players()){
                webTick(p);
                hunger(p);
                if(p.tickCount%20==0){
                    books(p);
                    if(p.isShiftKeyDown()&&wearing(p,EquipmentSlot.HEAD,2))sniff(p);
                }
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e,d,b,a,blocked)->{
            if(!blocked&&a>0&&d.getDirectEntity() instanceof ServerPlayer p)snap(p);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{
            if(d.getDirectEntity() instanceof ServerPlayer p){snap(p);kill(p,e);}
        });
    }
}

