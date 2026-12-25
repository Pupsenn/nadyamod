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
    private String congratulation="";
    static final int[] goals={72,93,9,33,111,18,47,35,162,67,104,120,164};

    @Override public void onInitialize(){
        var messagePath=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("nadyamod-congratulation.txt");
        try{if(!java.nio.file.Files.exists(messagePath))java.nio.file.Files.writeString(messagePath,"");congratulation=java.nio.file.Files.readString(messagePath).strip();}
        catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        Core.init();
        StandArtifacts.init();
        VisualGestures.init();
        PlayerPose.init();
        Drinks.init();
        Pets.init();
        BossSystem.init();
        Economy.fighting=BossSystem::fighting;
        Economy.init();
        Embroidery.init();
        Stands.init();
        NadyaMoments.init();
        Places.init();
        Gallery.init();
        Literature.init();
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(e->Core.items.values().forEach(e::accept));
        BiomeModifications.addFeature(BiomeSelectors.includeByKey(Biomes.PLAINS,Biomes.SUNFLOWER_PLAINS,Biomes.FOREST,Biomes.FLOWER_FOREST,
            Biomes.BIRCH_FOREST,Biomes.OLD_GROWTH_BIRCH_FOREST,Biomes.DARK_FOREST,Biomes.MEADOW,
            Biomes.TAIGA,Biomes.OLD_GROWTH_PINE_TAIGA,Biomes.OLD_GROWTH_SPRUCE_TAIGA),GenerationStep.Decoration.VEGETAL_DECORATION,
            ResourceKey.create(Registries.PLACED_FEATURE,id("raspberries")));
        ServerPlayConnectionEvents.JOIN.register((h,s,server)->{
            var p=h.player;
            if(!done(p,1)){
                give(p,"glasses",1);
                win(p,1);
                p.sendSystemMessage(Component.literal("Надень очки в слот шлема"));
            }
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((old,next,alive)->{
            for(String tag:old.getTags())if(tag.equals("nadya_dragon")||tag.startsWith("berry_")||tag.startsWith("brewed_")||tag.startsWith("nadya_owned_")||tag.startsWith("nadya_hung_")||tag.startsWith("nadya_heard_")||tag.startsWith("nadya_club_")||tag.startsWith("nadya_drink_")||tag.startsWith("nadya_pizza_")||tag.startsWith("nadya.stitches:")||tag.startsWith("nadya_line")||tag.startsWith("got_"))next.addTag(tag);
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
                if(glasses(p)){win(p,2);blurry.remove(p);}
                else if(blurry.merge(p,1,Integer::sum)>=1200)win(p,3);
                if(p.getInventory().countItem(item("raspberry"))>0)win(p,4);

                if(p.getTags().contains("nadya_dragon")&&!done(p,180)&&Arrays.stream(goals).allMatch(n->done(p,n))){
                    win(p,180);if(!congratulation.isBlank())p.sendSystemMessage(Component.literal(congratulation));
                }
            }
        });
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(Commands.literal("nadya_trigger")
            .then(Commands.argument("id",IntegerArgumentType.integer(1,180)).executes(ctx->{
                int n=IntegerArgumentType.getInteger(ctx,"id");
                return n==147&&NadyaMoments.pose(ctx.getSource().getPlayerOrException())?1:0;
            }))));
    }
}
