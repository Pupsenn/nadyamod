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
    public static class Account {
        public int asset, stake, direction, streak, cash;
        public long due, net, signedAt;
        int books, royalties, profits, fee, reservedFee;
        boolean royaltyAtBet;
        boolean all;
        public String history="";
        void save(ServerPlayer p){
            p.getTags().removeIf(t->t.startsWith(PREFIX));
            p.addTag(PREFIX+JSON.toJson(this));
        }
        void send(ServerPlayer p, boolean open){
            cash=balance(p);
            ServerPlayNetworking.send(p,new Update((open?"1":"0")+JSON.toJson(this)));
        }
        // Attribute spending to ordinary funds before earned funds on losses of cash.
        void cap(int amount){
            royalties=Math.min(royalties,amount);
            profits=Math.min(profits,amount-royalties);
        }
    }
    public static Account decode(String s){return JSON.fromJson(s,Account.class);}
    static Account get(ServerPlayer p){
        for(String t:p.getTags()) if(t.startsWith(PREFIX)) return decode(t.substring(PREFIX.length()));
        return new Account();
    }

    public static void signed(ServerPlayer p,int slot){
        var b=p.getInventory().getItem(slot).get(DataComponents.WRITTEN_BOOK_CONTENT);
        if(b==null)return;
        Account a=get(p);
        a.cap(balance(p));
        a.fee=!nick.isBlank()&&nick.equals(p.getGameProfile().getName())?500:5;
        a.signedAt=System.currentTimeMillis();
        a.royalties+=a.fee;
        a.books++;
        a.save(p);
        give(p,"money",a.fee);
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

    public static void purchase(ServerPlayer p,int cost){
        Account a=get(p);
        a.cap(balance(p)+cost);
        if(cost>0 && a.profits>=cost){
            a.profits-=cost;win(p,117);
        }else if(cost>0 && a.royalties>=cost){
            a.royalties-=cost;win(p,116);
        }
        a.cap(balance(p));
        a.save(p);
    }

    static int payout(int stake,boolean success){return success?Math.multiplyExact(stake,2):0;}
    static int trade(ServerPlayer p,int choice,int size){
        if(!p.isAlive()||p.isSpectator()||!p.isHolding(item("phone"))||choice<-ASSETS.length||choice>ASSETS.length)return 0;
        Account a=get(p);
        if(choice==0){win(p,24);a.send(p,false);return 1;}
        int total=balance(p);
        if(size==0)size=total;
        if(a.stake!=0||size<=0||size>total||p.getTags().size()>=1024||!pay(p,size)){Core.sound(p,"economy.error");return 0;}
        a.cap(total);
        a.stake=size;
        a.asset=Math.abs(choice)-1;
        a.direction=Integer.signum(choice);
        a.all=size==total;
        long started=System.currentTimeMillis();
        a.royaltyAtBet=a.fee>0&&a.royalties>=a.fee&&size>=a.fee&&started-a.signedAt>=0&&started-a.signedAt<=60000;
        a.reservedFee=a.royaltyAtBet?a.fee:0;
        a.due=started+10000;
        a.save(p);
        win(p,25);
        Core.sound(p,"economy.bet");
        if(a.all)win(p,30);
        if(fighting.test(p))win(p,170);
        a.send(p,false);
        return 1;
    }

    static void settle(ServerPlayer p,Account a){
        int n=a.stake;
        boolean success=ThreadLocalRandom.current().nextBoolean();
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
            if(a.royaltyAtBet&&a.reservedFee>0&&n>=a.reservedFee)win(p,32);
            a.profits=Math.max(0,a.profits-Math.max(0,n-a.royalties));
            a.royalties=Math.max(0,a.royalties-n);
            win(p,27);
            Core.sound(p,"economy.loss");
            if(a.streak<=-3)win(p,29);
            if(a.all)win(p,31);
        }
        String result=ASSETS[a.asset]+(a.direction>0?" ↑ ":" ↓ ")+(success?"+":"")+delta;
        p.sendSystemMessage(Component.literal(result));
        a.history=result+"   "+a.history.split("   ")[0];
        a.stake=0;
        a.royaltyAtBet=false;a.reservedFee=0;
        a.save(p);
        a.send(p,false);
    }

    public static void init(){
        var path=FabricLoader.getInstance().getConfigDir().resolve("nadyamod-author.txt");
        try{
            if(!Files.exists(path))Files.writeString(path,"");
            nick=Files.readString(path).strip();
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        PayloadTypeRegistry.playS2C().register(Update.TYPE,StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,Update::data,Update::new));
        UseItemCallback.EVENT.register((player,level,hand)->{
            if(!player.getItemInHand(hand).is(item("phone"))||player.isSpectator())return InteractionResult.PASS;
            if(player instanceof ServerPlayer p){win(p,23);get(p).send(p,true);}
            return InteractionResult.SUCCESS;
        });
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(Commands.literal("nadyabet")
            .then(Commands.argument("choice",IntegerArgumentType.integer(-5,5))
            .then(Commands.argument("size",IntegerArgumentType.integer(0,Integer.MAX_VALUE/2))
            .executes(c->trade(c.getSource().getPlayerOrException(),
                IntegerArgumentType.getInteger(c,"choice"),IntegerArgumentType.getInteger(c,"size")))))));
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%5!=0)return;
            for(ServerPlayer p:server.getPlayerList().getPlayers()){
                if(!p.isAlive())continue;
                Account a=get(p);
                if(a.stake>0&&System.currentTimeMillis()>=a.due)settle(p,a);
                if(p.getInventory().contains(item("phone").getDefaultInstance()))win(p,23);
                int cash=balance(p);
                if(cash>0)win(p,6);
                if(cash>=67)win(p,7);
            }
        });
    }
}

