package me.vitalevich;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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

    public record ShopVisual(int containerId,int role) implements CustomPacketPayload {
        public static final Type<ShopVisual> TYPE=new Type<>(Core.id("shop_visual"));
        @Override public Type<ShopVisual> type(){return TYPE;}
    }
    private static final String GUIDE="nadya_teiku_compass", GUIDED="nadya_teiku_compass_granted";
    static ItemStack guide(BlockPos target){
        ItemStack compass=new ItemStack(Items.COMPASS);
        CustomData.update(DataComponents.CUSTOM_DATA,compass,t->t.putBoolean(GUIDE,true));
        compass.set(DataComponents.CUSTOM_NAME,Component.literal("Компас Тейку"));
        refreshGuide(compass,target);
        return compass;
    }
    static boolean isGuide(ItemStack stack){return stack.is(Items.COMPASS)&&stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr(GUIDE,false);}
    static void refreshGuide(ItemStack compass,BlockPos target){
        if(!isGuide(compass))return;
        var tracker=new LodestoneTracker(Optional.ofNullable(target).map(p->GlobalPos.of(Level.OVERWORLD,p)),false);
        if(!tracker.equals(compass.get(DataComponents.LODESTONE_TRACKER)))compass.set(DataComponents.LODESTONE_TRACKER,tracker);
    }
    static void grantGuide(ServerPlayer p,BlockPos target){
        if(!p.addTag(GUIDED))return;
        ItemStack compass=guide(target);
        p.getInventory().add(compass);
        if(!compass.isEmpty())p.drop(compass,false,true);
        p.sendSystemMessage(Component.literal(target==null?"Компас Тейку получен. Идёт поиск места рядом со спавном; стрелка привяжется, когда Тейку будет построен.":"Компас Тейку указывает на кафе в Верхнем мире."));
    }
    static void refreshGuides(ServerPlayer p,BlockPos target){
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            var stack=p.getInventory().getItem(i);
            if(!isGuide(stack))continue;
            var old=stack.get(DataComponents.LODESTONE_TRACKER);
            refreshGuide(stack,target);
            if(!java.util.Objects.equals(old,stack.get(DataComponents.LODESTONE_TRACKER))){
                p.getInventory().setChanged();
                if(target!=null)p.sendSystemMessage(Component.literal("Тейку найден! Компас теперь указывает на кафе."));
            }
        }
    }
    static BlockPos safeArrival(ServerPlayer p,BlockPos base,int kind){
        var l=p.level();
        if(base==null||kind<0||kind>1||!l.hasChunkAt(base)||!l.getBlockState(base).is(Blocks.BIRCH_PLANKS)
            ||!l.getBlockState(base.above(5)).is(kind==0?Blocks.LIME_CONCRETE:Blocks.ORANGE_CONCRETE))return null;
        for(int z:new int[]{3,2,4,0})for(int x:new int[]{0,-1,1,-2,2}){
            BlockPos feet=base.offset(x,1,z);
            if(!l.getWorldBorder().isWithinBounds(feet)||!l.getBlockState(feet.below()).is(Blocks.BIRCH_PLANKS)
                ||!l.getBlockState(feet).isAir()||!l.getBlockState(feet.above()).isAir())continue;
            var destination=Vec3.atBottomCenterOf(feet);
            if(l.noCollision(p,p.getBoundingBox().move(destination.subtract(p.position()))))return feet;
        }
        return null;
    }
    static boolean teleport(ServerPlayer p,int kind,Sites sites){
        if(kind<0||kind>1||p.level()!=p.getServer().overworld()||p.isSpectator()||!p.isAlive()||Stands.frozen(p)){
            p.sendSystemMessage(Component.literal("Телепортация доступна живому игроку в Верхнем мире."));return false;
        }
        BlockPos base=sites.position(kind);
        if(base==null||!p.level().getWorldBorder().isWithinBounds(base)){
            p.sendSystemMessage(Component.literal(kind==0?"Тейку ещё не найден. Компас привяжется после постройки.":"Додо ещё не найден. Исследуйте окрестности спавна."));return false;
        }
        // The saved site was already built in this chunk; load just that known chunk, never search/generate remote candidates.
        p.level().getChunkAt(base);
        BlockPos dest=safeArrival(p,base,kind);
        if(dest==null){p.sendSystemMessage(Component.literal("Точка назначения повреждена или небезопасна."));return false;}
        p.stopRiding();
        p.teleportTo(dest.getX()+.5,dest.getY(),dest.getZ()+.5);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.sendSystemMessage(Component.literal(kind==0?"Вы в Тейку.":"Вы в Додо."));
        return true;
    }
    private static int teleportCommand(ServerPlayer p,int kind){
        return teleport(p,kind,p.getServer().overworld().getDataStorage().computeIfAbsent(Sites.TYPE))?1:0;
    }
    public static void init(){
        PayloadTypeRegistry.playS2C().register(ShopVisual.TYPE,StreamCodec.composite(ByteBufCodecs.INT,ShopVisual::containerId,ByteBufCodecs.INT,ShopVisual::role,ShopVisual::new));
        ServerPlayConnectionEvents.JOIN.register((h,s,server)->{
            var sites=server.overworld().getDataStorage().computeIfAbsent(Sites.TYPE);
            grantGuide(h.player,sites.position(0));refreshGuides(h.player,sites.position(0));
        });
        ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{if(old.getTags().contains(GUIDED))next.addTag(GUIDED);});
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->dispatcher.register(Commands.literal("nadya")
            .then(Commands.literal("tp").then(Commands.literal("teiku").executes(c->teleportCommand(c.getSource().getPlayerOrException(),0)))
                .then(Commands.literal("dodo").executes(c->teleportCommand(c.getSource().getPlayerOrException(),1))))));
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%20!=0||server.getPlayerCount()==0)return;
            ServerLevel l=server.overworld();
            Sites sites=l.getDataStorage().computeIfAbsent(Sites.TYPE);
            sites.generate(l);
            for(ServerPlayer p:server.getPlayerList().getPlayers())refreshGuides(p,sites.position(0));
            for(ServerPlayer p:l.players()){
                if(!p.isAlive()||p.isSpectator())continue;
                for(int i=0;i<3;i++){
                    BlockPos pos=sites.position(i);
                    if(pos!=null&&pos.closerToCenterThan(p.position(),12)&&l.hasChunkAt(pos)&&l.getBlockState(pos).is(Blocks.BIRCH_PLANKS))win(p,i==0?9:i==1?111:33);
                }
                if(l.getEntitiesOfClass(Villager.class,p.getBoundingBox().inflate(12),v->v.isAlive()&&v.getTags().contains("nadya_papa")).stream().anyMatch(p::hasLineOfSight))win(p,10);
            }
        });
        UseEntityCallback.EVENT.register((player,l,hand,entity,hit)->{
            if(!(entity instanceof Villager v)||player.isSpectator()||!player.isAlive()||Stands.frozen(player))return InteractionResult.PASS;
            for(int i=0;i<NAMES.length;i++)if(v.getTags().contains("nadya_npc_"+i)){
                if(player instanceof ServerPlayer p && v.isAlive()&&p.distanceTo(v)<=6&&p.hasLineOfSight(v))talk(p,v,i);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }

    public static BlockPos locate(ServerPlayer p,String name){
        int index=switch(name.toLowerCase(java.util.Locale.ROOT)){case "teiku"->0;case "dodo"->1;case "club"->2;default->-1;};
        if(index<0||p.level()!=p.getServer().overworld())return null;
        var sites=p.level().getDataStorage().computeIfAbsent(Sites.TYPE);
        return sites.position(index);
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
        var opened=p.openMenu(new SimpleMenuProvider((id,inv,user)->new Shop(id,p,v,role*6),
            Component.literal(role==0?"Тейку • нажмите на товар":"Додо Пицца • меню")));
        if(opened.isPresent()&&ServerPlayNetworking.canSend(p,ShopVisual.TYPE))ServerPlayNetworking.send(p,new ShopVisual(opened.getAsInt(),role));
    }

    private static void count(ServerPlayer p,String key,int limit,int achievement){
        for(int i=1;i<=limit;i++){
            if(p.addTag(key+i)){
                if(i==limit)win(p,achievement);
                return;
            }
        }
    }

    static class Shop extends ChestMenu {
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
            return (start==0||start==6)&&seller.getTags().contains("nadya_npc_"+(start/6))&&seller.isAlive() && seller.level()==p.level() && seller.distanceTo(p)<=6 && !p.isSpectator() && p.isAlive() && !Stands.frozen(p);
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
            Economy.purchase(p,COST[n],n>=6);
            if(n<4){
                win(p,11);
                count(p,"nadya_drink_",50,19);
            }else if(n>=6){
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

    static final class Sites extends SavedData {
        static final SavedDataType<Sites> TYPE=new SavedDataType<>("nadyamod_sites",()->new Sites(List.of()),
            Codec.LONG.listOf().fieldOf("positions").codec().xmap(Sites::new,s->s.positions),null);
        private static final long MISSING=Long.MIN_VALUE;
        final List<Long> positions;
        final int[] attempts=new int[3];
        int cursor;
        Sites(List<Long> saved){positions=new ArrayList<>(saved);while(positions.size()<3)positions.add(MISSING);}
        BlockPos position(int index){return index>=0&&index<3&&positions.get(index)!=MISSING?BlockPos.of(positions.get(index)):null;}
        private long nextTeikuSearch;
        private java.util.Set<Long> searchPausedAt;
        private final int[] teikuRejected=new int[6];
        private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("NadyaSites");
        private void reject(int kind,int reason){if(kind==0)teikuRejected[reason]++;}
        void generate(ServerLevel l){
            // Fixed work budget; prioritize nearby Teiku, keep the other two searches progressing.
            int budget=6;
            if(searchPausedAt!=null&&!searchPausedAt.equals(playerChunks(l))){
                searchPausedAt=null;
                nextTeikuSearch=l.getGameTime();
            }
            if(position(0)==null&&searchPausedAt==null&&l.getGameTime()>=nextTeikuSearch){
                for(int i=0;i<4&&position(0)==null;i++){tryCandidate(l,0,attempts[0]++);budget--;}
                if(position(0)==null&&attempts[0]%224==0){
                    nextTeikuSearch=l.getGameTime()+300;
                    LOG.info("Teiku candidate cycle {} rejected (margin/unloaded/ground/slope/obstacle/entity): {}",attempts[0]/224,java.util.Arrays.toString(teikuRejected));
                    java.util.Arrays.fill(teikuRejected,0);
                    if(attempts[0]%448==0){
                        searchPausedAt=playerChunks(l);
                        for(ServerPlayer p:l.players())p.sendSystemMessage(Component.literal("Рядом со спавном пока нет безопасного места для Тейку. Поиск возобновится, когда вы исследуете новые чанки."));
                    }
                }
            }
            for(int i=0;i<budget;i++){
                int kind=1+Math.floorMod(cursor++,2);
                if(position(kind)==null)tryCandidate(l,kind,attempts[kind]++);
            }
        }
        private static java.util.Set<Long> playerChunks(ServerLevel l){
            var chunks=new java.util.HashSet<Long>();
            for(ServerPlayer p:l.players())chunks.add(p.chunkPosition().toLong());
            return chunks;
        }
        static BlockPos candidate(BlockPos spawn,int kind,int attempt){
            int dx,dz;
            if(kind==0){
                int n=Math.floorMod(attempt,224),r=1;
                while(n>=8*r){n-=8*r;r++;}
                int side=n/(2*r),step=n%(2*r);
                dx=switch(side){case 0->-r+step;case 1->r;case 2->r-step;default->-r;};
                dz=switch(side){case 0->-r;case 1->-r+step;case 2->r;default->r-step;};
            }else{
                int radius=new int[]{0,12,24}[kind]+Math.floorMod(attempt/32,3);
                double angle=kind*2.1+Math.floorMod(attempt,32)*(Math.PI*2/32);
                dx=(int)Math.round(radius*Math.cos(angle));dz=(int)Math.round(radius*Math.sin(angle));
            }
            return new BlockPos(((spawn.getX()>>4)+dx)*16+8,spawn.getY(),((spawn.getZ()>>4)+dz)*16+8);
        }
        void tryCandidate(ServerLevel l,int kind,int attempt){
            if(position(kind)!=null)return;
            BlockPos spawn=l.getSharedSpawnPos();
            BlockPos center=candidate(spawn,kind,attempt);
            if(l.getChunkSource().getChunkNow(center.getX()>>4,center.getZ()>>4)==null){reject(kind,1);return;}
            // Exactly one legacy center for Dodo/club. Three safe Teiku footprints per loaded chunk;
            // on a later pass try other offsets; even the neighbor-update margin stays within the loaded chunk.
            int[][] offsets=kind!=0?new int[][]{{0,0}}:Math.floorMod(attempt/224,2)==0?
                new int[][]{{0,0},{-2,-2},{1,0}}:new int[][]{{0,0},{-2,0},{1,-2}};
            for(int[] offset:offsets){
                if(position(kind)!=null)return;
                tryPosition(l,kind,spawn,center.getX()+offset[0],center.getZ()+offset[1]);
            }
        }
        private void tryPosition(ServerLevel l,int kind,BlockPos spawn,int x,int z){
            if(kind==0&&Math.hypot((double)x-spawn.getX(),(double)z-spawn.getZ())<20){reject(kind,0);return;}
            if(!l.getWorldBorder().isWithinBounds(new BlockPos(x-5,spawn.getY(),z-5))||!l.getWorldBorder().isWithinBounds(new BlockPos(x+5,spawn.getY(),z+6))){reject(kind,0);return;}
            int top=l.getMinY(),low=l.getMaxY();
            int[][] heights=new int[11][12];
            for(int a=-5;a<=5;a++)for(int b=-5;b<=6;b++){
                int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x+a,z+b);
                if(l.getBlockState(new BlockPos(x+a,y-1,z+b)).is(Blocks.SNOW))y--;
                if(!naturalGround(l.getBlockState(new BlockPos(x+a,y-1,z+b)))){reject(kind,2);return;}
                heights[a+5][b+5]=y;
                top=Math.max(top,y);low=Math.min(low,y);
                if(top-low>(kind==0?4:2)){reject(kind,3);return;}
            }
            if(top+7>l.getMaxY() || low<=l.getMinY()){reject(kind,3);return;}
            BlockPos base=new BlockPos(x,top,z);
            if(kind==0){
                // The raised platform has verified footing columns and a three-wide scaffold ramp.
                // Every intervening block must be empty or explicitly natural replaceable vegetation.
                for(int a=-5;a<=5;a++)for(int b=-5;b<=6;b++)if(teikuSupport(a,b)||b==6&&Math.abs(a)<=2){
                    for(int y=heights[a+5][b+5];y<top;y++){
                        BlockPos at=new BlockPos(x+a,y,z+b);
                        if(!replaceableNaturalPlant(l.getBlockState(at))||l.getBlockEntity(at)!=null){reject(kind,4);return;}
                    }
                }
            }
            for(int a=-5;a<=5;a++)for(int b=-5;b<=6;b++)for(int h=0;h<=6;h++){
                BlockPos at=base.offset(a,h,b);if(!replaceableNaturalPlant(l.getBlockState(at))||l.getBlockEntity(at)!=null){reject(kind,4);return;}
            }
            if(!l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new net.minecraft.world.phys.AABB(base.getX()-5,base.getY(),base.getZ()-5,base.getX()+6,base.getY()+7,base.getZ()+7),e->true).isEmpty()){reject(kind,5);return;}
            build(l,base,kind,heights);
            positions.set(kind,base.asLong());setDirty();
            if(kind==0)LOG.info("Teiku built at {} (spawn {}, checked chunks {}, prior rejections {})",base,spawn,attempts[0],java.util.Arrays.toString(teikuRejected));
        }
    }
    private static boolean replaceableNaturalPlant(net.minecraft.world.level.block.state.BlockState state){
        return state.isAir()||state.is(Blocks.SHORT_GRASS)||state.is(Blocks.TALL_GRASS)||state.is(Blocks.FERN)||state.is(Blocks.LARGE_FERN)||state.is(Blocks.SNOW)||state.is(net.minecraft.tags.BlockTags.FLOWERS);
    }
    private static boolean naturalGround(net.minecraft.world.level.block.state.BlockState state){
        return state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT)||state.is(Blocks.COARSE_DIRT)||state.is(Blocks.PODZOL)||state.is(Blocks.MYCELIUM)||state.is(Blocks.SAND)||state.is(Blocks.RED_SAND)||state.is(Blocks.GRAVEL)||state.is(Blocks.STONE)||state.is(Blocks.ANDESITE)||state.is(Blocks.DIORITE)||state.is(Blocks.GRANITE)||state.is(Blocks.SNOW_BLOCK);
    }

    private static void put(ServerLevel l,BlockPos pos,Block b){
        l.setBlock(pos,b.defaultBlockState(),3);
    }
    private static boolean teikuSupport(int x,int z){
        if(z>5)return false;
        boolean wall=Math.abs(x)==5||Math.abs(z)==5;
        return wall&&(Math.abs(x)==5||x%2==0)||(x==-3||x==0||x==3)&&(z==-3||z==0||z==3);
    }
    private static void teikuFooting(ServerLevel l,BlockPos floor,int ground){
        for(int y=ground;y<floor.getY();y++){
            BlockPos at=new BlockPos(floor.getX(),y,floor.getZ());
            // Caller verified the gap and natural ground; never replace nonwhitelisted material.
            if(replaceableNaturalPlant(l.getBlockState(at))&&l.getBlockEntity(at)==null)put(l,at,Blocks.STONE_BRICKS);
        }
    }
    private static void build(ServerLevel l,BlockPos o,int kind,int[][] heights){
        Block accent=new Block[]{Blocks.LIME_CONCRETE,Blocks.ORANGE_CONCRETE,Blocks.DARK_OAK_PLANKS}[kind];
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
            BlockPos floor=o.offset(x,0,z);
            boolean wall=Math.abs(x)==5||Math.abs(z)==5;
            if(kind==0&&teikuSupport(x,z))teikuFooting(l,floor,heights[x+5][z+5]);
            else if(kind!=0&&wall && (Math.abs(x)==5 || x%2==0)){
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
        if(kind==0){
            // A scaffold column from the verified natural footing through floor height permits
            // entering even on a four-block slope; side rails protect the doorway edges.
            for(int x=-1;x<=1;x++){
                BlockPos entry=o.offset(x,0,6);
                for(int y=heights[x+5][11];y<=entry.getY();y++){
                    BlockPos at=new BlockPos(entry.getX(),y,entry.getZ());
                    if(replaceableNaturalPlant(l.getBlockState(at))&&l.getBlockEntity(at)==null)
                        l.setBlock(at,Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE,0),3);
                }
            }
            for(int x:new int[]{-2,2}){
                BlockPos rail=o.offset(x,0,6);
                teikuFooting(l,rail,heights[x+5][11]);
                put(l,rail,Blocks.BIRCH_PLANKS);put(l,rail.above(),Blocks.SPRUCE_FENCE);
            }
        }else for(int x=-1;x<=1;x++){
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

