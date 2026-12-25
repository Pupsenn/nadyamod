package me.vitalevich;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.*;
import static me.vitalevich.Core.*;

public final class Places {
    private static final String[] NAMES={"Бариста Тейку","Кассир Додо","Мишель","Игорь","Леонид","Папа"};
    private static final String[] LINES={
        "У нас четыре напитка. Покажите малину или готовую вышивку!",
        "Сырная от 150. Посмотреть меню?",
        "Напиши что угодно в книге с пером и подпиши её. Гонорар получишь сразу.",
        "Шесть блоков шерсти в два ряда — канва. Четыре деревянные плиты ромбом — пяльцы.",
        "Соедини канву с пяльцами. Возьми иглу Елисея и окрашенные нитки, затем нажми ПКМ по заготовке.",
        "Если что, приводи его сюда."
    };
    private static final String[] GOODS={"matcha","cocoa","bubble_tea","tea","record_bad_romance","record_say_so",
        "pizza_0","pizza_1","pizza_2","pizza_3","pizza_4","pizza_5"};
    private static final String[] LABELS={"Матча с малиной","Какао","Бабл-ти","Чай Аббаккио","Bad Romance","Say So",
        "Сырная","Пепперони","Ветчина и грибы","Четыре сыра","Додо","Мясная"};
    private static final int[] COST={15,10,25,30,100,100,150,200,250,300,400,450};

    public static void init(){
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%20!=0||server.getPlayerCount()==0)return;
            ServerLevel l=server.overworld();
            Sites sites=l.getDataStorage().computeIfAbsent(Sites.TYPE);
            if(sites.positions.size()<3) sites.generate(l);
            for(ServerPlayer p:l.players()){
                for(int i=0;i<sites.positions.size();i++){
                    BlockPos pos=BlockPos.of(sites.positions.get(i));
                    if(pos.closerToCenterThan(p.position(),8))win(p,i==0?9:i==1?111:33);

                }
            }
        });
        UseEntityCallback.EVENT.register((player,l,hand,entity,hit)->{
            if(!(entity instanceof Villager v)||player.isSpectator())return InteractionResult.PASS;
            for(int i=0;i<NAMES.length;i++)if(v.getTags().contains("nadya_npc_"+i)){
                if(player instanceof ServerPlayer p && p.distanceTo(v)<=6)talk(p,v,i);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }

    public static BlockPos locate(ServerPlayer p,String name){
        int index=switch(name.toLowerCase(java.util.Locale.ROOT)){case "teiku"->0;case "dodo"->1;case "club"->2;default->-1;};
        if(index<0||p.level()!=p.getServer().overworld())return null;
        var sites=p.level().getDataStorage().computeIfAbsent(Sites.TYPE);
        return index<sites.positions.size()?BlockPos.of(sites.positions.get(index)):null;
    }
    private static void talk(ServerPlayer p,Villager v,int role){
        VisualGestures.emit(v,"talk");
        p.sendSystemMessage(Component.literal("<"+p.getGameProfile().getName()+"> Твоей следующей фразой будет… "+LINES[role]));
        p.sendSystemMessage(Component.literal("<"+NAMES[role]+"> "+LINES[role]));
        win(p,144);
        if(role==5){win(p,10);return;}
        if(role>=2){
            win(p,33);
            p.addTag("nadya_club_"+role);
            if(p.getTags().containsAll(List.of("nadya_club_2","nadya_club_3","nadya_club_4")))win(p,40);
            return;
        }
        win(p,role==0?9:111);
        if(role==1)win(p,112);
        p.openMenu(new SimpleMenuProvider((id,inv,user)->new Shop(id,p,v,role*6),
            Component.literal(role==0?"Тейку • нажмите на товар":"Додо Пицца • меню")));
    }

    private static void count(ServerPlayer p,String key,int limit,int achievement){
        for(int i=1;i<=limit;i++){
            if(p.addTag(key+i)){
                if(i==limit)win(p,achievement);
                return;
            }
        }
    }

    private static class Shop extends ChestMenu {
        final Villager seller;
        final int start;
        Shop(int id,ServerPlayer p,Villager seller,int start){
            super(MenuType.GENERIC_9x3,id,p.getInventory(),new SimpleContainer(27),3);
            this.seller=seller;
            this.start=start;
            for(int i=0;i<6;i++)icon(i,GOODS[start+i],LABELS[start+i]+" • −"+COST[start+i]);
            if(start==0){
                icon(9,"raspberry","Продать 1 малину • +1");
                icon(10,"raspberry","Продать до 64 ягод • +1 за ягоду");
                icon(12,"tapestry","Продать вышивку • нажмите на неё в инвентаре");
            }
            refresh(p);
        }
        void icon(int i,String name,String text){
            ItemStack s=new ItemStack(item(name));
            s.set(DataComponents.CUSTOM_NAME,Component.literal(text));
            getContainer().setItem(i,s);
        }
        void refresh(ServerPlayer p){
            icon(26,"money","Баланс • "+balance(p));
        }
        @Override public boolean stillValid(Player p){
            return seller.isAlive() && seller.level()==p.level() && seller.distanceTo(p)<=6 && !p.isSpectator();
        }
        @Override public ItemStack quickMoveStack(Player p,int i){return ItemStack.EMPTY;}
        @Override public void clicked(int i,int button,ClickType type,Player user){
            if(user instanceof ServerPlayer p && stillValid(p) && p.containerMenu==this &&
                type==ClickType.PICKUP && button==0 && getCarried().isEmpty()){
                if(i>=0 && i<6)buy(p,start+i);
                else if(start==0)sell(p,i);
                refresh(p);
            }
            sendAllDataToRemote();
        }
        void buy(ServerPlayer p,int n){
            if(!pay(p,COST[n])){
                p.sendSystemMessage(Component.literal("Не хватает денег. Нужно "+COST[n]));
                return;
            }
            give(p,GOODS[n],1);
            if(n<4){
                win(p,11);
                count(p,"nadya_drink_",50,19);
            }else if(n>=6){
                Economy.purchase(p,COST[n]);
                win(p,113);
                count(p,"nadya_pizza_",10,115);
            }
        }
        void sell(ServerPlayer p,int i){
            if(i==9 || i==10){
                int sold=0,limit=i==9?1:64;
                for(int j=27;j<slots.size()&&sold<limit;j++){
                    var s=getSlot(j);
                    if(s.getItem().is(item("raspberry")))sold+=s.remove(limit-sold).getCount();
                }
                if(sold>0){give(p,"money",sold);win(p,12);}
            }else if(i>=27 && i<slots.size()){
                var slot=getSlot(i);
                ItemStack stack=slot.getItem();
                if(!stack.is(item("tapestry")))return;
                int value=Embroidery.price(stack);
                boolean single=Embroidery.stitches(stack)==1;
                if(value<=0 || slot.remove(1).isEmpty())return;
                give(p,"money",value);
                win(p,13);
                if(single)win(p,56);
            }
        }
    }

    private static final class Sites extends SavedData {
        static final SavedDataType<Sites> TYPE=new SavedDataType<>("nadyamod_sites",()->new Sites(List.of()),
            Codec.LONG.listOf().fieldOf("positions").codec().xmap(Sites::new,s->s.positions),null);
        final List<Long> positions;
        int attempt;
        Sites(List<Long> saved){positions=new ArrayList<>(saved);}
        void generate(ServerLevel l){
            int kind=positions.size();
            BlockPos spawn=l.getSharedSpawnPos();
            int radius=new int[]{5,12,24}[kind];
            double angle=kind*2.1+attempt*2.4;
            int x=((spawn.getX()>>4)+(int)Math.round(radius*Math.cos(angle)))*16+8;
            int z=((spawn.getZ()>>4)+(int)Math.round(radius*Math.sin(angle)))*16+8;
            attempt++;
            if(!l.getWorldBorder().isWithinBounds(new BlockPos(x,spawn.getY(),z)))return;
            int top=l.getMinY(),low=l.getMaxY();
            for(int a=-5;a<=5;a++)for(int b=-5;b<=6;b++){
                int y=l.getHeight(Heightmap.Types.WORLD_SURFACE,x+a,z+b);
                top=Math.max(top,y);
                low=Math.min(low,y);
            }
            if(top+7>l.getMaxY() || low<=l.getMinY() || top-low>4)return;
            BlockPos base=new BlockPos(x,top,z);
            build(l,base,kind);
            positions.add(base.asLong());
            setDirty();
            attempt=0;
        }
    }

    private static void put(ServerLevel l,BlockPos pos,Block b){
        l.setBlock(pos,b.defaultBlockState(),3);
    }
    private static void build(ServerLevel l,BlockPos o,int kind){
        Block accent=new Block[]{Blocks.LIME_CONCRETE,Blocks.ORANGE_CONCRETE,Blocks.DARK_OAK_PLANKS}[kind];
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
            BlockPos floor=o.offset(x,0,z);
            boolean wall=Math.abs(x)==5||Math.abs(z)==5;
            if(wall && (Math.abs(x)==5 || x%2==0)){
                for(int h=1;h<=32 && l.getBlockState(floor.below(h)).isAir();h++)
                    put(l,floor.below(h),Blocks.STONE_BRICKS);
            }
            put(l,floor,Blocks.BIRCH_PLANKS);
            if(wall)for(int y=1;y<=4;y++){
                if(z==5 && Math.abs(x)<=1 && y<4)continue;
                put(l,floor.above(y),y==4?accent:Math.abs(x)==5&&Math.abs(z)==5?Blocks.STRIPPED_SPRUCE_LOG:
                    y==1?Blocks.WHITE_CONCRETE:Blocks.GLASS);
            }
            put(l,floor.above(5),Math.abs(x)==3&&Math.abs(z)==3?Blocks.SEA_LANTERN:accent);
        }
        for(int x=-1;x<=1;x++){
            BlockPos entry=o.offset(x,0,6);
            int h=1;
            while(h<=32 && l.getBlockState(entry.below(h)).isAir())h++;
            while(--h>0)put(l,entry.below(h),Blocks.SCAFFOLDING);
        }
        for(int x=-3;x<=3;x++)put(l,o.offset(x,1,-1),kind==2?Blocks.BOOKSHELF:Blocks.SMOOTH_QUARTZ);
        for(int x:new int[]{-3,3}){
            put(l,o.offset(x,1,3),Blocks.SPRUCE_FENCE);
            put(l,o.offset(x,2,3),Blocks.WHITE_CARPET);
            put(l,o.offset(x,1,2),Blocks.SPRUCE_STAIRS);
        }
        if(kind==2){
            put(l,o.offset(0,1,1),Blocks.LECTERN);
            BlockPos chest=o.offset(-3,1,0);
            put(l,chest,Blocks.CHEST);
            if(l.getBlockEntity(chest) instanceof Container c){
                c.setItem(11,new ItemStack(item("record_blood")));
                c.setItem(15,new ItemStack(item("record_night")));
            }
            for(int i=2;i<=4;i++)npc(l,o.offset((i-3)*3,1,-2),i);
        }else{
            npc(l,o.offset(0,1,-2),kind);
            put(l,o.offset(-3,1,-4),kind==0?Blocks.BREWING_STAND:Blocks.SMOKER);
            if(kind==0)npc(l,o.offset(3,1,1),5);
        }
    }
    private static void npc(ServerLevel l,BlockPos pos,int role){
        Villager v=new Villager(EntityType.VILLAGER,l);
        v.snapTo(pos,0,0);
        v.setNoAi(true);
        v.setInvulnerable(true);
        v.setPersistenceRequired();
        v.setCustomName(Component.literal(NAMES[role]));
        v.setCustomNameVisible(true);
        v.addTag("nadya_npc_"+role);
        if(role==5)v.addTag("nadya_papa");
        l.addFreshEntity(v);
    }
}

