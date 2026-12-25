package me.vitalevich;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.material.MapColor;
import static me.vitalevich.Core.*;

public final class Embroidery {
    public record Action(int cell,int color,String title) implements CustomPacketPayload {
        public static final Type<Action> TYPE=new Type<>(id("stitch"));
        public Type<Action> type(){return TYPE;}
    }
    public record Line(int from,int to,int color) implements CustomPacketPayload {
        public static final Type<Line> TYPE=new Type<>(id("stitch_line"));
        public Type<Line> type(){return TYPE;}
    }
    public record StitchResult(int remaining,boolean accepted,int anchor) implements CustomPacketPayload {
        public static final Type<StitchResult> TYPE=new Type<>(id("stitch_result"));
        public Type<StitchResult> type(){return TYPE;}
    }
    private static class Work {
        ItemStack held;
        long last=-1000, since;
        int anchor=-1;
    }
    private static final Map<ServerPlayer,Work> jobs=new WeakHashMap<>();
    private static final String GRID="nadya_grid", COOLDOWN="nadya.embroidery.cd:";
    private static byte[] read(ItemStack s,String key,int length){
        return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag()
            .getByteArray(key).filter(a->a.length==length).orElseGet(()->new byte[length]);
    }
    private static byte[] bounded(ItemStack s,String key,int length,int max){
        byte[] values=read(s,key,length);for(int i=0;i<values.length;i++)if(values[i]<0||values[i]>max)values[i]=0;return values;
    }
    public static byte[] grid(ItemStack s){return bounded(s,GRID,256,16);}
    /** Visible/usable palette. Consumed spools remain available while their bank has stitches. */
    public static int availableColors(net.minecraft.world.entity.player.Player p,ItemStack work){
        if(p.isCreative())return 0xffff;
        byte[] bank=bounded(work,"threads",16,63);int mask=0;
        for(int i=0;i<16;i++)if(bank[i]>0||!find(p,"thread_"+i).isEmpty())mask|=1<<i;
        return mask;
    }
    static int cooldownRemaining(ServerPlayer p){
        long now=Drinks.clock(p);
        for(String tag:p.getTags())if(tag.startsWith(COOLDOWN))try{return (int)Math.clamp(Long.parseLong(tag.substring(COOLDOWN.length()))-now,0,160);}catch(NumberFormatException ignored){}
        return 0;
    }
    private static void setCooldown(ServerPlayer p,int delay){
        p.getTags().removeIf(t->t.startsWith(COOLDOWN));
        if(delay>0)p.addTag(COOLDOWN+(Drinks.clock(p)+delay));
    }
    /** Runs on the server thread immediately. Invalid/early actions disappear, never queue. */
    static boolean accept(ServerPlayer p,Action a){
        if(a.cell==-2)return false; // close does not reset the player's cooldown
        ItemStack s=p.getMainHandItem();
        if(!s.is(item("embroidery"))||p.isSpectator()||!p.isAlive()||Stands.frozen(p)
            ||a.cell< -1||a.cell>=256||a.color<0||a.color>16)return false;
        Work w=jobs.computeIfAbsent(p,k->new Work());
        if(w.held!=s){w.held=s;w.anchor=-1;}
        if(a.cell==-1)return sew(p,w,a); // finish is not a stitch and cannot replay anything
        if(cooldownRemaining(p)>0)return false;
        if(!sew(p,w,a))return false;
        w.anchor=a.cell;
        setCooldown(p,Drinks.quick(p)?2:10);
        return true;
    }
    /** Intentional Shift-click is a single immediate stroke, with total accepted-stitch cooldown. */
    static int acceptLine(ServerPlayer p,Line line){
        ItemStack s=p.getMainHandItem();
        if(!s.is(item("embroidery"))||p.isSpectator()||!p.isAlive()||Stands.frozen(p)||cooldownRemaining(p)>0
            ||line.from<0||line.from>=256||line.to<0||line.to>=256||line.color<=0||line.color>16)return 0;
        Work w=jobs.computeIfAbsent(p,k->new Work());
        if(w.held!=s||w.anchor!=line.from)return 0;
        int accepted=0;
        for(int cell:lineCells(line.from,line.to)){
            if(grid(s)[cell]==line.color)continue;
            if(!p.isCreative()&&(availableColors(p,s)&(1<<(line.color-1)))==0)break;
            if(!sew(p,w,new Action(cell,line.color,""),accepted==0))break;
            accepted++;w.anchor=cell;
        }
        if(accepted>0)setCooldown(p,(Drinks.quick(p)?2:10)*accepted);
        return accepted;
    }
    public static List<Integer> lineCells(int from,int to){
        if(from<0||from>=256||to<0||to>=256)return List.of();
        var cells=new ArrayList<Integer>();int x=from%16,y=from/16,tx=to%16,ty=to/16;
        int dx=Math.abs(tx-x),sx=x<tx?1:-1,dy=-Math.abs(ty-y),sy=y<ty?1:-1,err=dx+dy;
        while(x!=tx||y!=ty){int e=2*err;if(e>=dy){err+=dy;x+=sx;}if(e<=dx){err+=dx;y+=sy;}cells.add(x+y*16);}
        return cells;
    }
    static int paletteSize(ItemStack s){int colors=0;for(byte b:grid(s))if(b>0)colors|=1<<(b-1);return Integer.bitCount(colors);}
    static long workTicks(ItemStack s){return Math.max(0,s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getLongOr("nadya_work_ticks",0L));}
    static long addWorkTicks(long existing,int step){return existing>Long.MAX_VALUE-step?Long.MAX_VALUE:Math.max(0,existing)+step;}
    /** Final metadata comes from valid actual cells, never a client-provided count or elapsed time. */
    static ItemStack finishDesign(ItemStack work,String rawTitle,String author,UUID authorId,long finishedAt){
        if(!work.is(item("embroidery"))||stitches(work)==0)return ItemStack.EMPTY;
        String title=rawTitle.strip();if(title.isBlank())title="Вышивка";
        title=title.substring(0,title.offsetByCodePoints(0,Math.min(32,title.codePointCount(0,title.length()))));
        int count=stitches(work),colors=paletteSize(work);long ticks=workTicks(work);
        ItemStack result=new ItemStack(item("tapestry"));
        // Do not carry reusable thread budgets or arbitrary untrusted item components into the finished gift.
        String name=title;
        CustomData.update(DataComponents.CUSTOM_DATA,result,t->{
            t.putByteArray(GRID,grid(work));t.putString("nadya_title",name);t.putString("nadya_author",author);
            t.putString("nadya_author_id",authorId.toString());t.putInt("nadya_stitches",count);t.putInt("nadya_colors",colors);
            t.putLong("nadya_work_ticks",ticks);t.putLong("nadya_finished_at",finishedAt);
        });
        result.set(DataComponents.CUSTOM_NAME,Component.literal(name+" — "+author));
        result.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("Автор: "+author),Component.literal("Размер: 16×16"),
            Component.literal("Крестиков: "+count+" • цветов: "+colors),Component.literal("Время работы: "+(ticks/20/60)+" мин "+(ticks/20%60)+" с"))));
        return result;
    }
    public static int stitches(ItemStack s){
        int n=0;
        for(byte b:grid(s)) if(b>0 && b<=16)n++;
        return n;
    }
    public static int price(ItemStack s){
        if(!s.is(item("tapestry")))return 0;
        int n=stitches(s);
        return n==256?128:n>=192?96:n>=128?64:n>=64?32:n>=32?16:n>=16?8:n>0?1:0;
    }
    public static void init(){
        PayloadTypeRegistry.playC2S().register(Action.TYPE,StreamCodec.composite(
            ByteBufCodecs.INT,Action::cell,ByteBufCodecs.INT,Action::color,
            ByteBufCodecs.stringUtf8(32),Action::title,Action::new));
        PayloadTypeRegistry.playC2S().register(Line.TYPE,StreamCodec.composite(ByteBufCodecs.INT,Line::from,ByteBufCodecs.INT,Line::to,ByteBufCodecs.INT,Line::color,Line::new));
        PayloadTypeRegistry.playS2C().register(StitchResult.TYPE,StreamCodec.composite(ByteBufCodecs.INT,StitchResult::remaining,ByteBufCodecs.BOOL,StitchResult::accepted,ByteBufCodecs.INT,StitchResult::anchor,StitchResult::new));
        ServerPlayNetworking.registerGlobalReceiver(Action.TYPE,(a,ctx)->{
            ServerPlayer p=ctx.player();
            boolean accepted=accept(p,a);
            if(a.cell>=0&&ServerPlayNetworking.canSend(p,StitchResult.TYPE))ServerPlayNetworking.send(p,new StitchResult(cooldownRemaining(p),accepted,a.cell));
        });
        ServerPlayNetworking.registerGlobalReceiver(Line.TYPE,(a,ctx)->{
            ServerPlayer p=ctx.player();int count=acceptLine(p,a);
            if(ServerPlayNetworking.canSend(p,StitchResult.TYPE))ServerPlayNetworking.send(p,new StitchResult(cooldownRemaining(p),count>0,count>0?jobs.get(p).anchor:-1));
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->setCooldown(next,cooldownRemaining(old)));
        ServerTickEvents.END_WORLD_TICK.register(level->{
            for(ServerPlayer p:level.players()){
                if(p.tickCount%20==0){
                    if(cooldownRemaining(p)==0)p.getTags().removeIf(t->t.startsWith(COOLDOWN));
                    ItemStack needle=find(p,"needle");
                    if(!needle.isEmpty()){
                        win(p,43);
                        if(needle.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr("nadya_elisey_needle",false))win(p,106);
                    }
                    int colors=0;
                    while(colors<16&&!find(p,"thread_"+colors).isEmpty())colors++;
                    if(colors==16)win(p,49);
                }
            }
        });
        UseBlockCallback.EVENT.register((player,world,hand,hit)->{
            ItemStack s=player.getItemInHand(hand);
            var side=hit.getDirection();
            var pos=hit.getBlockPos().relative(side);
            if(!s.is(item("tapestry"))||player.isSpectator()||side.getAxis().isVertical())return InteractionResult.PASS;
            if(!world.mayInteract(player,pos)||!player.mayUseItemAt(pos,side,s))return InteractionResult.FAIL;
            if(world instanceof ServerLevel level){
                ItemFrame frame=new ItemFrame(level,pos,side);
                if(!frame.survives())return InteractionResult.FAIL;
                ItemStack map=MapItem.create(level,0,0,(byte)0,false,false);
                var data=MapItem.getSavedData(map,level).locked();
                byte[] cells=grid(s);
                for(int y=0;y<128;y++)for(int x=0;x<128;x++){
                    int c=cells[x/8+y/8*16];
                    var dye=c==0?MapColor.SAND:DyeColor.byId(c-1).getMapColor();
                    boolean cross=Math.abs(x%8-y%8)<=1||Math.abs(x%8+y%8-7)<=1;
                    data.setColor(x,y,dye.getPackedId(cross?MapColor.Brightness.HIGH:MapColor.Brightness.NORMAL));
                }
                level.setMapData(map.get(DataComponents.MAP_ID),data);
                map.set(DataComponents.CUSTOM_DATA,s.get(DataComponents.CUSTOM_DATA));
                map.set(DataComponents.CUSTOM_NAME,s.getHoverName());
                if(s.has(DataComponents.LORE))map.set(DataComponents.LORE,s.get(DataComponents.LORE));
                frame.setItem(map);
                if(!level.addFreshEntity(frame))return InteractionResult.FAIL;
                s.consume(1,player);
            }
            return InteractionResult.SUCCESS;
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity,level)->{
            if(entity instanceof ItemEntity drop && drop.getItem().is(Items.FILLED_MAP)){
                ItemStack map=drop.getItem();
                if(stitches(map)==0)return;
                ItemStack finished=new ItemStack(item("tapestry"));
                finished.set(DataComponents.CUSTOM_DATA,map.get(DataComponents.CUSTOM_DATA));
                finished.set(DataComponents.CUSTOM_NAME,map.getHoverName());
                if(map.has(DataComponents.LORE))finished.set(DataComponents.LORE,map.get(DataComponents.LORE));
                drop.setItem(finished);
            }
        });
    }
    private static ItemStack find(net.minecraft.world.entity.player.Player p,String id){
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++)if(inv.getItem(i).is(item(id)))return inv.getItem(i);
        return ItemStack.EMPTY;
    }
    private static boolean sew(ServerPlayer p,Work w,Action action){return sew(p,w,action,true);}
    private static boolean sew(ServerPlayer p,Work w,Action action,boolean audible){
        ItemStack s=w.held;
        int i=action.cell,c=action.color;
        if(i==-1){
            var result=finishDesign(s,action.title,p.getGameProfile().getName(),p.getUUID(),Drinks.clock(p));
            if(result.isEmpty())return false;
            p.getInventory().setItem(p.getInventory().getSelectedSlot(),result);
            give(p,"hoop",1);
            win(p,47);
            if(Drinks.quick(p))win(p,52);
            if(BossSystem.fightingAny(p))win(p,175);
            return true;
        }
        byte[] cells=grid(s),bank=bounded(s,"threads",16,63),seen=bounded(s,"worked",256,1);
        int old=cells[i];
        if(old==c)return false;
        if(c>0){
            ItemStack needle=find(p,"needle"),thread=find(p,"thread_"+(c-1));
            if(!p.isCreative()){
                if(needle.isEmpty()||(bank[c-1]==0&&thread.isEmpty())){
                    p.displayClientMessage(Component.literal(needle.isEmpty()?"Нужна игла":"Нет ниток выбранного цвета"),true);
                    return false;
                }
                if(bank[c-1]==0){thread.shrink(1);bank[c-1]=64;}
                bank[c-1]--;
                needle.hurtAndBreak(1,p.level(),p,it->{});
            }
            win(p,46);
            if(audible)Core.sound(p,"embroidery.stitch");
            long now=Drinks.clock(p);
            if(now-w.last>200)w.since=now;
            w.last=now;
            long time=p.level().getDayTime()%24000;
            if(time>=23000&&time<=23200&&now-w.since>=10000)win(p,53);
            if(seen[i]==0){
                seen[i]=1;
                int total=0;
                for(String tag:p.getTags())if(tag.startsWith("nadya.stitches:")){
                    total=Integer.parseInt(tag.substring(15));break;
                }
                p.removeTag("nadya.stitches:"+total);
                p.addTag("nadya.stitches:"+(++total));
                if(total%64==0){
                    if(BossSystem.cortisol(p)>0)win(p,91);
                    BossSystem.calm(p,1);
                }
                if(total>=10000)win(p,54);
            }
        }
        if(!p.isCreative()&&old>0&&++bank[old-1]==64){bank[old-1]=0;give(p,"thread_"+(old-1),1);}
        cells[i]=(byte)c;
        int count=0,mask=0;
        for(byte b:cells)if(b>0){count++;mask|=1<<(b-1);}
        if(mask==65535)win(p,50);
        if(count==256)win(p,51);
        boolean full=count==256||s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr("full",false);
        if(full&&count==0)win(p,55);
        long elapsed=addWorkTicks(workTicks(s),Drinks.quick(p)?2:10);
        CustomData.update(DataComponents.CUSTOM_DATA,s,t->{
            t.putByteArray(GRID,cells);t.putByteArray("threads",bank);
            t.putByteArray("worked",seen);t.putBoolean("full",full);t.putLong("nadya_work_ticks",elapsed);
        });
        return true;
    }
}


