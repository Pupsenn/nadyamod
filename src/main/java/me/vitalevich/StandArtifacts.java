package me.vitalevich;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Server-authoritative hold duration and a physical, recoverable steel-ball projectile. */
public final class StandArtifacts {
    private static final String POWER="nadya_ball_power",ORIGIN="nadya_ball_origin",CREATIVE="nadya_ball_creative";
    private static final ResourceKey<EntityType<?>> BALL_KEY=ResourceKey.create(Registries.ENTITY_TYPE,Core.id("steel_ball"));
    public static final EntityType<SteelBall> BALL=Registry.register(BuiltInRegistries.ENTITY_TYPE,BALL_KEY,
        EntityType.Builder.<SteelBall>of(SteelBall::new,MobCategory.MISC).sized(.25f,.25f).clientTrackingRange(6).updateInterval(1).build(BALL_KEY));
    public static void init(){} // Forces entity registration during common mod initialization.
    public static int damageFor(int ticks){return 4+4*Math.clamp(ticks/20,0,3);}
    public static class Arrow extends Item {
        Arrow(Properties p){super(p);}
        @Override public int getUseDuration(ItemStack s,LivingEntity entity){return 60;}
        @Override public ItemUseAnimation getUseAnimation(ItemStack s){return ItemUseAnimation.BOW;}
        @Override public InteractionResult use(Level l,Player p,InteractionHand hand){
            if(hand!=InteractionHand.MAIN_HAND||p.isSpectator()||(p instanceof ServerPlayer server&&(Stands.id(server)>=0||Stands.frozen(server)))){
                if(p instanceof ServerPlayer server)server.sendSystemMessage(Component.literal(Stands.id(server)>=0?"Стенд уже есть. C — информация; пустой диск позволяет его сохранить.":"Стрела доступна из главной руки, без заморозки."));return InteractionResult.FAIL;
            }
            if(p instanceof ServerPlayer server)server.displayClientMessage(Component.literal("Удерживай ПКМ 3 секунды для пробуждения стенда…"),true);
            p.startUsingItem(hand);
            return InteractionResult.CONSUME;
        }
        @Override public ItemStack finishUsingItem(ItemStack s,Level level,LivingEntity entity){
            if(entity instanceof ServerPlayer p&&Stands.id(p)<0&&p.isAlive()&&!p.isSpectator()&&!Stands.frozen(p)&&s.is(Core.item("arrow"))&&!s.isEmpty()){
                // The Arrow is consumed on both outcomes; ordinary creative use also represents one attempt.
                s.shrink(1);
                if(p.getRandom().nextInt(100)<15)p.kill(p.level());
                else{
                    int n=p.getRandom().nextInt(200),j=0;
                    while(n>=Stands.weights[j])n-=Stands.weights[j++];
                    p.addTag("ability"+j);p.setHealth(p.getHealth()/2);
                    p.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING,p.getX(),p.getY()+1,p.getZ(),32,.4,.7,.4,.1);
                    p.sendSystemMessage(Component.literal("ゴゴゴゴ "+Stands.names[j]+"! Призови стенд (R), используй Z/X, нажми C для справки."));
                    Stands.sendStatus(p);Stands.showGuide(p);
                    Core.win(p,120);
                }
            }
            return s;
        }
    }
    public static class Ball extends Item {
        Ball(Properties p){super(p);}
        @Override public int getUseDuration(ItemStack s,LivingEntity entity){return 60;}
        @Override public ItemUseAnimation getUseAnimation(ItemStack s){return ItemUseAnimation.BOW;}
        @Override public InteractionResult use(Level l,Player p,InteractionHand hand){
            if(p.isSpectator())return InteractionResult.FAIL;
            p.startUsingItem(hand);
            return InteractionResult.CONSUME;
        }
        @Override public boolean releaseUsing(ItemStack s,Level l,LivingEntity entity,int remaining){
            return entity instanceof ServerPlayer p&&throwBall(p,s,60-remaining);
        }
        @Override public ItemStack finishUsingItem(ItemStack s,Level l,LivingEntity entity){
            if(entity instanceof ServerPlayer p)throwBall(p,s,60);
            return s;
        }
    }
    private static boolean throwBall(ServerPlayer p,ItemStack held,int ticks){
        if(held.isEmpty()||!held.is(Core.item("ball"))||p.isSpectator()||!p.isAlive())return false;
        ItemStack projectileStack=held.copyWithCount(1);
        projectileStack.setDamageValue(Math.min(projectileStack.getMaxDamage(),projectileStack.getDamageValue()+1));
        CustomData.update(DataComponents.CUSTOM_DATA,projectileStack,tag->{
            tag.putInt(POWER,damageFor(ticks));tag.putLong(ORIGIN,p.blockPosition().asLong());
            tag.putBoolean(CREATIVE,p.getAbilities().instabuild);
        });
        SteelBall projectile=new SteelBall(BALL,p.level());
        projectile.setOwner(p);projectile.setItem(projectileStack);
        projectile.setPos(p.getX(),p.getEyeY()-.1,p.getZ());
        projectile.shootFromRotation(p,p.getXRot(),p.getYRot(),0,3f,0f);
        if(!p.level().addFreshEntity(projectile))return false;
        if(!p.getAbilities().instabuild)held.shrink(1);
        return true;
    }
    public static final class SteelBall extends ThrowableItemProjectile {
        public SteelBall(EntityType<? extends SteelBall> t,Level l){super(t,l);}
        @Override protected Item getDefaultItem(){return Core.item("ball");}
        @Override public void tick(){
            super.tick();
            if(level() instanceof ServerLevel l&&isAlive()){
                var tag=getItem().getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
                var origin=Vec3.atCenterOf(BlockPos.of(tag.getLongOr(ORIGIN,blockPosition().asLong())));
                if(position().distanceTo(origin)>=80||tickCount>100){recover(l,false);discard();}
            }
        }
        @Override protected void onHit(HitResult result){
            if(!(level() instanceof ServerLevel l)||!isAlive())return;
            boolean hit=false;
            var data=getItem().getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
            double range=position().distanceTo(Vec3.atCenterOf(BlockPos.of(data.getLongOr(ORIGIN,blockPosition().asLong()))));
            if(range<=80&&result instanceof EntityHitResult e&&getOwner() instanceof ServerPlayer p&&e.getEntity()!=p){
                var tag=getItem().getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
                int damage=Math.clamp(tag.getIntOr(POWER,4),4,16);
                hit=e.getEntity().hurtServer(l,p.damageSources().playerAttack(p),damage);
                if(hit){Core.win(p,125);
                    if(range>50)Core.win(p,126);}
            }
            recover(l,hit);discard();
        }
        private void recover(ServerLevel l,boolean hit){
            ItemStack s=getItem().copy();
            if(s.isEmpty()||s.getDamageValue()>=s.getMaxDamage())return;
            if(s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr(CREATIVE,false))return;
            CustomData.update(DataComponents.CUSTOM_DATA,s,tag->{tag.remove(POWER);tag.remove(ORIGIN);tag.remove(CREATIVE);});
            if(hit&&getOwner() instanceof ServerPlayer p&&p.isAlive()&&p.level()==l){
                p.getInventory().add(s);
                if(!s.isEmpty())p.drop(s,false,true);
            }else spawnAtLocation(l,s);
        }
    }
}
