package me.vitalevich;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import java.util.*;

public final class Core {
    public static final Map<String, Item> items = new LinkedHashMap<>();
    public static final List<String> SFX=List.of("embroidery.stitch","boss.ram","boss.stun","boss.wake","boss.chat_attack","player.vomit","stand.summon","stand.pose","mge.golem_hurt","mge.golem_attack","mge.golem_death","stand.joseph_react","economy.bet","economy.win","economy.loss","economy.error","pizza.bite");
    private static final Map<String,SoundEvent> sfx=new HashMap<>();
    public static SoundEvent effect(String event){return Objects.requireNonNull(sfx.get(event),event);}
    public static void sound(ServerPlayer p,String event){
        var sound=sfx.get(event);
        if(sound!=null)p.level().playSound(null,p.blockPosition(),sound,SoundSource.PLAYERS,1f,1f);
    }
    public static ResourceLocation id(String key){return ResourceLocation.fromNamespaceAndPath("nadyamod",key);}
    public static Item item(String name){return Objects.requireNonNull(items.get(name), name);}
    public static void win(ServerPlayer p,int n){
        var a=p.getServer().getAdvancements().get(id("a"+n));
        if(a!=null && !p.getAdvancements().getOrStartProgress(a).isDone())
            p.getAdvancements().award(a,"done");
    }
    public static int balance(ServerPlayer p){return p.getInventory().countItem(item("money"));}
    public static boolean pay(ServerPlayer p,int n){
        if(n<0||balance(p)<n)return false;
        int left=n;
        for(int i=0;i<p.getInventory().getContainerSize()&&left>0;i++){
            var stack=p.getInventory().getItem(i);
            if(stack.is(item("money"))){
                int amount=Math.min(left,stack.getCount());
                stack.shrink(amount);
                left-=amount;
            }
        }
        p.getInventory().setChanged();
        return left==0;
    }
    public static void give(ServerPlayer p,String name,int n){
        var type=item(name);
        while(n>0){
            int count=Math.min(type.getDefaultInstance().getMaxStackSize(),n);
            ItemStack s=new ItemStack(type,count);
            p.getInventory().add(s);
            if(!s.isEmpty())p.drop(s,false,true);
            n-=count;
        }
        if(name.equals("money")){
            win(p,6);
            if(balance(p)>=67)win(p,7);
        }
    }
    public static Item add(String name,Item.Properties props,java.util.function.Function<Item.Properties,Item> factory){
        var key=ResourceKey.create(Registries.ITEM,id(name));
        var it=Registry.register(BuiltInRegistries.ITEM,key,factory.apply(props.setId(key)));
        items.put(name,it);
        return it;
    }
    static void init(){
        for(String event:SFX)sfx.put(event,Registry.register(BuiltInRegistries.SOUND_EVENT,id(event),SoundEvent.createVariableRangeEvent(id(event))));
        for(String name:"money phone needle hoop canvas embroidery tapestry photo femboy arrow disc mask red_stone ball".split(" ")){
            var b=new Item.Properties();
            if("needle".equals(name)) b.durability(2048);
            else if("ball".equals(name)) b.durability(512);
            else if(!Set.of("money","photo","femboy","canvas","arrow").contains(name)) b.stacksTo(1);
            if(name.equals("mask")) b.equippable(EquipmentSlot.HEAD);
            if(name.equals("arrow"))add(name,b,StandArtifacts.Arrow::new);
            else if(name.equals("ball"))add(name,b,StandArtifacts.Ball::new);
            else if(name.equals("hoop")||name.equals("canvas"))add(name,b,props->new Item(props){
                @Override public void onCraftedBy(ItemStack stack,net.minecraft.world.entity.player.Player player){
                    super.onCraftedBy(stack,player);
                    if(player instanceof ServerPlayer p)win(p,name.equals("hoop")?44:45);
                }
            });
            else add(name,b,Item::new);
        }
        add("glasses",new Item.Properties().stacksTo(1).equippable(EquipmentSlot.HEAD),Item::new);
        for(int i=0;i<16;i++) add("thread_"+i,new Item.Properties(),Item::new);
        for(String name:"judas bad_romance say_so red blood night dream giraffes".split(" "))
            add("record_"+name,new Item.Properties().stacksTo(1).jukeboxPlayable(ResourceKey.create(Registries.JUKEBOX_SONG,id(name))),Item::new);
    }
}
