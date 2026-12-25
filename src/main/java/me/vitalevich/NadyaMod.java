package me.vitalevich;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.network.chat.Component;
import java.util.*;
import static me.vitalevich.Core.*;

public class NadyaMod implements ModInitializer {
    static boolean done(ServerPlayer p,int n){
        var a=p.getServer().getAdvancements().get(id("a"+n));
        return a!=null&&p.getAdvancements().getOrStartProgress(a).isDone();
    }
    static boolean glasses(ServerPlayer p){return p.getItemBySlot(EquipmentSlot.HEAD).is(item("glasses"));}
    static final Map<ServerPlayer,Integer> blurry=new WeakHashMap<>();
    static final int[] goals={72,93,9,33,111,18,47,35,162,67,104,120,164};

    @Override public void onInitialize(){
        Core.init();
        Drinks.init();
        Pets.init();
        BossSystem.init();
        Economy.fighting=p->BossSystem.active.keySet().stream().anyMatch(m->m.level()==p.level()&&m.getTags().contains(BossSystem.K)&&p.distanceTo(m)<40);
        Economy.init();
        Embroidery.init();
        Stands.init();
        Places.init();
        Gallery.init();
        Literature.init();
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(e->Core.items.values().forEach(e::accept));
        BiomeModifications.addFeature(BiomeSelectors.includeByKey(Biomes.PLAINS),GenerationStep.Decoration.VEGETAL_DECORATION,
            ResourceKey.create(Registries.PLACED_FEATURE,id("raspberries")));
        ServerPlayConnectionEvents.JOIN.register((h,s,server)->{
            var p=h.player;
            if(!done(p,1)){
                give(p,"glasses",1);
                win(p,1);
                p.sendSystemMessage(Component.literal("Надень очки в слот шлема"));
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{
            if(e.getType()==EntityType.ENDER_DRAGON&&d.getEntity() instanceof ServerPlayer p){
                p.addTag("nadya_dragon");
                if(!glasses(p))win(p,8);
            }
            if(e instanceof ServerPlayer p&&Set.of("sweetBerryBush","flyIntoWall","cramming","stalagmite","fallingAnvil","cactus","freezing").contains(d.getMsgId())){
                p.level().getServer().getPlayerList().broadcastSystemMessage(Component.literal("Это работа вражеского стенда!"),false);
                win(p,152);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(s->{
            if(s.getTickCount()%20!=0)return;
            for(var p:s.getPlayerList().getPlayers()){
                Drinks.tick(p);
                if(glasses(p)){win(p,2);blurry.remove(p);}
                else if(blurry.merge(p,1,Integer::sum)>=1200)win(p,3);
                if(p.getInventory().countItem(item("raspberry"))>0)win(p,4);
                if(p.getInventory().countItem(item("photo"))>0)win(p,73);
                if(p.getTags().contains("nadya_dragon")&&!done(p,180)&&Arrays.stream(goals).allMatch(n->done(p,n)))win(p,180);
            }
        });
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(Commands.literal("nadya_trigger")
            .then(Commands.argument("id",IntegerArgumentType.integer(1,180)).executes(ctx->{
                int n=IntegerArgumentType.getInteger(ctx,"id");
                if(!Set.of(146,147,148,150,151,153,155).contains(n))return 0;
                win(ctx.getSource().getPlayerOrException(),n);
                return 1;
            }))));
    }
}
