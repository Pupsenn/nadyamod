package me.vitalevich;

import com.google.gson.Gson;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import java.nio.file.Files;
import java.util.concurrent.ThreadLocalRandom;
import java.security.SecureRandom;
import java.util.WeakHashMap;
import java.util.Map;
import java.util.function.Predicate;
import static me.vitalevich.Core.*;

public final class Economy {
    public static final String[] ASSETS={"NVDA","EUTR","GAS","MLNA","LETO"};
    private static String nick="";
    public static Predicate<ServerPlayer> fighting = p -> false;
    private static final String PREFIX="nadya.econ:";
    static final Gson JSON=new Gson();

    public record Update(String data) implements CustomPacketPayload {
        public static final Type<Update> TYPE=new Type<>(Core.id("phone"));
        public Type<Update> type(){return TYPE;}
    }
    /** Separate packet prevents a seed or future price sample from leaving the server. */
    public record MarketUpdate(String data) implements CustomPacketPayload {
        public static final Type<MarketUpdate> TYPE=new Type<>(Core.id("phone_market"));
        public Type<MarketUpdate> type(){return TYPE;}
    }
    private static final Map<ServerPlayer,MarketPath.Board> BOARDS=new WeakHashMap<>();
    private static final SecureRandom MARKET_RANDOM=new SecureRandom();
    private static MarketPath.Board board(ServerPlayer p,long now){
        return BOARDS.computeIfAbsent(p,key->new MarketPath.Board(MARKET_RANDOM.nextLong(),now));
    }
    private static void market(ServerPlayer p,Account a,long now,boolean send){
        var b=board(p,now);
        b.update(now,a.asset,a.due,a.marketBase,a.marketSeed,a.stake>0&&a.marketTicket);
        if(send&&ServerPlayNetworking.canSend(p,MarketUpdate.TYPE))
            ServerPlayNetworking.send(p,new MarketUpdate(JSON.toJson(b.view())));
    }
    public static MarketPath.View decodeMarket(String data){return JSON.fromJson(data,MarketPath.View.class);}
    public static class Account {
        public int asset, stake, direction, streak, cash;
        public long due, net, signedAt;
        long marketSeed;
        int marketBase;
        boolean marketTicket;
        int books, royalties, profits, fee, reservedFee,recentFeeRemaining,reservedRoyalties,reservedProfits;
        long reservedFeeSignedAt;
        boolean ledgerReserved;
        boolean royaltyAtBet;
        boolean all;
        public String history="";
        void save(ServerPlayer p){
            p.getTags().removeIf(t->t.startsWith(PREFIX));
            p.addTag(PREFIX+JSON.toJson(this));
        }
        void send(ServerPlayer p, boolean open){
            cash=balance(p);
            if(ServerPlayNetworking.canSend(p,Update.TYPE)){
                var visible=JSON.toJsonTree(this).getAsJsonObject();
                visible.remove("marketSeed");visible.remove("marketBase");visible.remove("marketTicket");
                ServerPlayNetworking.send(p,new Update((open?"1":"0")+JSON.toJson(visible)));
            }
        }
        // Attribute spending to ordinary funds before earned funds on losses of cash.
        void cap(int amount){
            amount=Math.max(0,amount);
            royalties=Math.max(0,Math.min(royalties,amount));
            profits=Math.max(0,Math.min(profits,amount-royalties));
            recentFeeRemaining=Math.max(0,Math.min(recentFeeRemaining,royalties));
        }
    }
    public static Account decode(String s){return JSON.fromJson(s,Account.class);}
    static Account get(ServerPlayer p){
        for(String t:p.getTags()) if(t.startsWith(PREFIX)) return decode(t.substring(PREFIX.length()));
        return new Account();
    }

    static int honorarium(String authenticatedName){
        return "dina_what".equalsIgnoreCase(authenticatedName)||(!nick.isBlank()&&nick.equals(authenticatedName))?500:5;
    }
    private static final String PAID_BOOK="nadya_honorarium_paid";
    public static void signed(ServerPlayer p,int slot){
        if(slot<0||slot>=p.getInventory().getContainerSize())return;
        var stack=p.getInventory().getItem(slot);
        var b=stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        String authenticatedName=p.getGameProfile().getName();
        if(!stack.is(net.minecraft.world.item.Items.WRITTEN_BOOK)||b==null||b.generation()!=0||!authenticatedName.equals(b.author())
            ||stack.getOrDefault(DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getBooleanOr(PAID_BOOK,false))return;
        // Vanilla's signBook hook writes a newly signed server-authored book; stamp once before payment.
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putBoolean(PAID_BOOK,true));
        p.getInventory().setChanged();
        Account a=get(p);
        a.cap(balance(p));
        a.fee=honorarium(authenticatedName);
        a.signedAt=System.currentTimeMillis();
        a.royalties+=a.fee;
        a.recentFeeRemaining=a.fee;
        a.books++;
        give(p,"money",a.fee);
        a.cap(balance(p));a.save(p);
        p.sendSystemMessage(Component.literal("Гонорар +"+a.fee));
        win(p,34);win(p,35);
        if(a.books>=10)win(p,36);
        if(a.books>=100)win(p,37);
        String s=String.join("",b.pages().stream().map(page->page.raw().getString()).toList());
        if(s.codePointCount(0,s.length())==1)win(p,38);
        if(a.fee==500)win(p,39);
        if(p.isOnFire())win(p,41);
        if("Ерохина".equals(b.title().raw())){
            win(p,42);
            BossSystem.summon(p);
        }
    }

    /** Assign known physical funds once, before a new transaction can alter attribution. */
    public static void purchase(ServerPlayer p,int cost){purchase(p,cost,true);}
    public static void purchase(ServerPlayer p,int cost,boolean pizza){
        if(cost<=0)return;
        Account a=get(p);a.cap(balance(p)+cost);
        int profitSpent=0,royaltySpent=0;
        if(a.profits>=cost){profitSpent=cost;if(pizza)win(p,117);}
        else if(a.royalties>=cost){royaltySpent=cost;if(pizza)win(p,116);}
        else {royaltySpent=Math.min(a.royalties,cost);profitSpent=Math.min(a.profits,cost-royaltySpent);}
        a.royalties-=royaltySpent;a.profits-=profitSpent;
        a.recentFeeRemaining=Math.max(0,a.recentFeeRemaining-royaltySpent);
        a.cap(balance(p));a.save(p);
    }

    static int payout(int stake,boolean success){return success?Math.multiplyExact(stake,2):0;}
    static int trade(ServerPlayer p,int choice,int size){
        if(!p.isAlive()||p.isSpectator()||Stands.frozen(p)||!p.isHolding(item("phone"))||choice<-ASSETS.length||choice>ASSETS.length)return 0;
        Account a=get(p);
        if(choice==0){win(p,24);a.send(p,false);market(p,a,System.currentTimeMillis(),true);return 1;}
        int total=balance(p);
        if(size==0)size=total;
        if(a.stake!=0||size<=0||size>total||p.getTags().size()>=1024||!pay(p,size)){Core.sound(p,"economy.error");return 0;}
        a.cap(total);
        a.stake=size;
        a.asset=Math.abs(choice)-1;
        a.direction=Integer.signum(choice);
        a.all=size==total;
        long started=System.currentTimeMillis();
        a.reservedRoyalties=Math.min(size,a.royalties);
        a.reservedProfits=Math.min(size-a.reservedRoyalties,a.profits);
        a.reservedFee=Math.min(a.recentFeeRemaining,a.reservedRoyalties);
        a.reservedFeeSignedAt=a.signedAt;
        a.royaltyAtBet=a.fee>0&&a.reservedFee==a.fee&&started-a.signedAt>=0&&started-a.signedAt<=50000;
        a.royalties-=a.reservedRoyalties;a.profits-=a.reservedProfits;
        a.recentFeeRemaining-=a.reservedFee;
        a.ledgerReserved=true;
        a.due=started+10000;
        var marketBoard=board(p,started);
        marketBoard.update(started,-1,0,0,0,false);
        a.marketBase=marketBoard.latest(a.asset);
        a.marketSeed=MARKET_RANDOM.nextLong();
        a.marketTicket=true;
        a.save(p);
        win(p,25);
        Core.sound(p,"economy.bet");
        if(a.all)win(p,30);
        if(fighting.test(p))win(p,170);
        a.send(p,false);market(p,a,started,true);
        return 1;
    }

    static boolean settle(ServerPlayer p,Account a){
        boolean success=a.marketTicket&&a.asset>=0&&a.asset<ASSETS.length&&a.marketBase>MarketPath.MIN+1&&a.marketBase<MarketPath.MAX-1
            ?MarketPath.won(a.marketSeed,a.asset,a.marketBase,a.direction):ThreadLocalRandom.current().nextBoolean();
        return settle(p,a,success);
    }
    /** Accept only the still-pending persisted ticket, so stale calls cannot double-pay. */
    static boolean settle(ServerPlayer p,Account ticket,boolean success){
        Account a=get(p);
        if(ticket.stake<=0||a.stake<=0||ticket.stake!=a.stake||ticket.due!=a.due||a.asset<0||a.asset>=ASSETS.length)return false;
        int n=a.stake;
        if(a.ledgerReserved&&success){
            a.royalties+=a.reservedRoyalties;a.profits+=a.reservedProfits;
            if(a.signedAt==a.reservedFeeSignedAt)a.recentFeeRemaining+=a.reservedFee;
        }
        int delta=success?n:-n;
        a.net+=delta;
        a.streak=success?Math.max(0,a.streak)+1:Math.min(0,a.streak)-1;
        if(success){
            a.profits+=n;
            give(p,"money",payout(n,true));
            win(p,26);
            Core.sound(p,"economy.win");
            if(a.streak>=3)win(p,28);
        }else{
            long signed=a.ledgerReserved?a.reservedFeeSignedAt:a.signedAt;
            long elapsed=System.currentTimeMillis()-signed;
            if(a.royaltyAtBet&&a.reservedFee>0&&n>=a.reservedFee&&elapsed>=0&&elapsed<=60000)win(p,32);
            if(!a.ledgerReserved){ // migrate a pending ticket created before this version
                a.profits=Math.max(0,a.profits-Math.max(0,n-a.royalties));
                a.royalties=Math.max(0,a.royalties-n);
                a.recentFeeRemaining=Math.min(a.recentFeeRemaining,a.royalties);
            }
            win(p,27);
            Core.sound(p,"economy.loss");
            if(a.streak<=-3)win(p,29);
            if(a.all)win(p,31);
        }
        String result=ASSETS[a.asset]+(a.direction>0?" ↑ ":" ↓ ")+(success?"+":"")+delta;
        p.sendSystemMessage(Component.literal(result));
        a.history=result+"   "+a.history.split("   ")[0];
        a.stake=0;
        a.marketTicket=false;a.marketSeed=0;a.marketBase=0;
        a.royaltyAtBet=false;a.reservedFee=0;a.reservedRoyalties=0;a.reservedProfits=0;a.reservedFeeSignedAt=0;a.ledgerReserved=false;
        a.cap(balance(p));a.save(p);a.send(p,false);return true;
    }

    public static void init(){
        var path=FabricLoader.getInstance().getConfigDir().resolve("nadyamod-author.txt");
        try{
            if(!Files.exists(path))Files.writeString(path,"");
            nick=Files.readString(path).strip();
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        PayloadTypeRegistry.playS2C().register(Update.TYPE,StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,Update::data,Update::new));
        PayloadTypeRegistry.playS2C().register(MarketUpdate.TYPE,StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,MarketUpdate::data,MarketUpdate::new));
        UseItemCallback.EVENT.register((player,level,hand)->{
            if(!player.getItemInHand(hand).is(item("phone"))||player.isSpectator())return InteractionResult.PASS;
            if(player instanceof ServerPlayer p){win(p,23);var a=get(p);a.send(p,true);market(p,a,System.currentTimeMillis(),true);}
            return InteractionResult.SUCCESS;
        });
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(Commands.literal("nadyabet")
            .then(Commands.argument("choice",IntegerArgumentType.integer(-5,5))
            .then(Commands.argument("size",IntegerArgumentType.integer(0,Integer.MAX_VALUE/2))
            .executes(c->trade(c.getSource().getPlayerOrException(),
                IntegerArgumentType.getInteger(c,"choice"),IntegerArgumentType.getInteger(c,"size")))))));
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
            Account a=get(old);a.save(next);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h,server)->BOARDS.remove(h.player));
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%5!=0)return;
            for(ServerPlayer p:server.getPlayerList().getPlayers()){
                if(!p.isAlive())continue;
                Account a=get(p);
                long now=System.currentTimeMillis();
                boolean phone=p.isHolding(item("phone"));
                if(phone||a.stake>0)market(p,a,now,phone);
                if(a.stake>0&&now>=a.due)settle(p,a);
                else {int before=a.royalties+a.profits;a.cap(balance(p));if(a.royalties+a.profits!=before)a.save(p);}
                if(p.getInventory().contains(item("phone").getDefaultInstance()))win(p,23);
                int cash=balance(p);
                if(cash>0)win(p,6);
                if(cash>=67)win(p,7);
            }
        });
    }
}

