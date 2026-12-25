package me.vitalevich;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.food.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerLevel;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import java.util.*;
import static me.vitalevich.Core.*;

public class Drinks extends Item {
    final String name;
    static final List<String> names=List.of("matcha","cocoa","bubble_tea","tea","milk","kelp","chocolate","syrup","infusion");
    private static final String PREFIX="nadya.drink.";
    static long clock(ServerPlayer p){return p.getServer().overworld().getGameTime();}
    static long value(ServerPlayer p,String key,long fallback){
        String prefix=PREFIX+key+":";
        for(String tag:p.getTags())if(tag.startsWith(prefix))try{return Long.parseLong(tag.substring(prefix.length()));}catch(NumberFormatException ignored){}
        return fallback;
    }
    static void setValue(ServerPlayer p,String key,long value){String prefix=PREFIX+key+":";p.getTags().removeIf(t->t.startsWith(prefix));p.addTag(prefix+value);}
    static void clearValue(ServerPlayer p,String key){String prefix=PREFIX+key+":";p.getTags().removeIf(t->t.startsWith(prefix));}
    static boolean quick(ServerPlayer p){return value(p,"matcha",0)>clock(p);}
    public static boolean cocoaActive(ServerPlayer p){return value(p,"cocoa",0)>clock(p);}
    public static boolean teaBoost(ServerPlayer p){return value(p,"teaUntil",0)>clock(p)&&value(p,"teaPending",0)==0;}
    static final String[] lore={"0% железа будет усвоено","Хорошо размешали","Куплено на доходы от летописи","Приятного чаепития, Джорно"};
    Drinks(Properties p,String n){super(p);name=n;}
    static void init(){
        for(String n:names){
            var props=new Item.Properties().stacksTo(1).component(DataComponents.CONSUMABLE,Consumables.DEFAULT_DRINK).usingConvertsTo(Items.GLASS_BOTTLE);
            if(names.indexOf(n)<4) props.component(DataComponents.LORE,new ItemLore(List.of(Component.literal(lore[names.indexOf(n)]))));
            add(n,props,b->new Drinks(b,n));
        }
        var k=ResourceKey.create(Registries.BLOCK,id("raspberry_bush"));
        var bush=Registry.register(BuiltInRegistries.BLOCK,k,new SweetBerryBushBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SWEET_BERRY_BUSH).setId(k)){
            @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos pos,Player p,BlockHitResult h){
                int age=s.getValue(AGE);
                if(age<2)return InteractionResult.PASS;
                if(w instanceof ServerLevel l){
                    int count=age-1+l.random.nextInt(2);
                    popResource(l,pos,new ItemStack(item("raspberry"),count));
                    if(p instanceof ServerPlayer sp){
                        win(sp,4);
                        int harvested=0;
                        for(var tag:sp.getTags())if(tag.startsWith("berry_"))harvested=Integer.parseInt(tag.substring(6));
                        sp.removeTag("berry_"+harvested);
                        sp.addTag("berry_"+(harvested+count));
                        if(harvested+count>=1000)win(sp,5);
                    }
                    l.setBlockAndUpdate(pos,s.setValue(AGE,1));
                }
                return InteractionResult.SUCCESS;
            }
        });
        add("raspberry",new Item.Properties().food(Foods.SWEET_BERRIES),p->new BlockItem(bush,p));
        for(int i=0;i<6;i++){
            String name="pizza_"+i;
            var key=ResourceKey.create(Registries.BLOCK,id(name));
            var pizza=Registry.register(BuiltInRegistries.BLOCK,key,new PizzaBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CAKE).setId(key),i));
            add(name,new Item.Properties(),p->new BlockItem(pizza,p));
        }
        UseEntityCallback.EVENT.register((p,l,hand,e,hit)->{
            if(e instanceof net.minecraft.world.entity.animal.Cow cow&&!cow.isBaby()&&p.getItemInHand(hand).is(Items.GLASS_BOTTLE)&&!p.isSpectator()){
                if(!l.isClientSide())p.setItemInHand(hand,ItemUtils.createFilledResult(p.getItemInHand(hand),p,new ItemStack(item("milk"))));
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
        EntitySleepEvents.START_SLEEPING.register((entity,pos)->{
            if(entity instanceof ServerPlayer player&&cocoaActive(player)){
                long time=Math.floorMod(player.level().getDayTime(),24000L);
                if(Math.abs(time-6000)<=100)win(player,21);
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{for(var p:server.getPlayerList().getPlayers())if(p.isAlive())tick(p);});
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
            next.getTags().removeIf(t->t.startsWith(PREFIX));
            for(String tag:old.getTags())if(tag.startsWith(PREFIX)&&(alive||tag.startsWith(PREFIX+"last")||tag.startsWith(PREFIX+"day")))next.addTag(tag);
        });
        EntitySleepEvents.ALLOW_SLEEP_TIME.register((p,pos,v)->{
            if(p instanceof ServerPlayer sp&&cocoaActive(sp)){

                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }
    static void boost(ServerPlayer p,int duration){
        if(duration<=0)return;
        setValue(p,"teaUntil",clock(p)+duration);clearValue(p,"teaPending");
        for(var effect:List.of(MobEffects.STRENGTH,MobEffects.RESISTANCE))p.addEffect(new MobEffectInstance(effect,duration,1));
        p.removeEffect(MobEffects.POISON);
    }
    static void tick(ServerPlayer p){
        long now=clock(p),pending=value(p,"teaPending",0),until=value(p,"teaUntil",0);
        if(pending>0&&pending<=now){
            clearValue(p,"teaPending");
            if(until>now)boost(p,(int)Math.min(17700,until-now));
        }
        if(until>0&&until<=now){clearValue(p,"teaUntil");clearValue(p,"teaPending");}
        if(teaBoost(p))p.removeEffect(MobEffects.POISON);
    }
    @Override public ItemStack finishUsingItem(ItemStack s,Level l,LivingEntity e){
        if(e instanceof ServerPlayer p){
            int i=names.indexOf(name);
            if(i<4){
                win(p,14+i);
                long now=clock(p);
                setValue(p,"last"+i,now);
                if(java.util.stream.IntStream.range(0,4).allMatch(j->{long t=value(p,"last"+j,Long.MIN_VALUE);return t>=now-1200&&t<=now;}))win(p,20);
                switch(i){
                    case 0->{
                        setValue(p,"matcha",now+9600);
                        long day=Math.floorDiv(p.getServer().overworld().getDayTime(),24000L);
                        long count=value(p,"day",Long.MIN_VALUE)==day?Math.min(10,value(p,"dayCount",0)+1):1;
                        setValue(p,"day",day);setValue(p,"dayCount",count);if(count>=10)win(p,172);
                    }
                    case 1->setValue(p,"cocoa",now+12000);
                    case 2->{int before=BossSystem.cortisol(p);BossSystem.calm(p,35);if(before>0)win(p,90);}
                    case 3->{
                        if(p.getOffhandItem().is(Items.SPONGE)){
                            p.getOffhandItem().shrink(1);p.getInventory().placeItemBackInInventory(new ItemStack(Items.WET_SPONGE));clearValue(p,"teaPending");boost(p,18000);win(p,22);
                        }else{
                            for(var effect:List.of(MobEffects.NAUSEA,MobEffects.POISON,MobEffects.BLINDNESS))p.addEffect(new MobEffectInstance(effect,300,effect==MobEffects.NAUSEA?1:0));
                            setValue(p,"teaPending",now+300);setValue(p,"teaUntil",now+18000);
                            Core.sound(p,"player.vomit");
                        }
                    }
                }
            }
        }
        return super.finishUsingItem(s,l,e);
    }
    public static boolean ingredient(ItemStack a){
        return a.is(Items.KELP)||a.is(item("raspberry"))||a.is(Items.COCOA_BEANS)||a.is(Items.SLIME_BALL);
    }
    public static String result(ItemStack b,ItemStack a){
        if(b.is(Items.POTION)&&b.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY).is(Potions.WATER)){
            if(a.is(Items.KELP))return "kelp";
            if(a.is(Items.PUFFERFISH))return "infusion";
        }
        if(b.is(item("milk"))&&a.is(Items.COCOA_BEANS))return "chocolate";
        if(b.is(item("milk"))&&a.is(Items.SUGAR))return "syrup";
        if(b.is(item("kelp"))&&a.is(item("raspberry")))return "matcha";
        if(b.is(item("chocolate"))&&a.is(Items.SUGAR))return "cocoa";
        if(b.is(item("syrup"))&&a.is(Items.SLIME_BALL))return "bubble_tea";
        if(b.is(item("infusion"))&&a.is(Items.FERMENTED_SPIDER_EYE))return "tea";
        return null;
    }
}

