package me.vitalevich;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.core.registries.Registries;
import java.util.*;

public class NadyaChecks {
    @GameTest public void pizzaAndSounds(GameTestHelper t){
        int[] totals={14,16,18,20,20,20};
        for(int i=0;i<totals.length;i++){
            var pizza=Core.item("pizza_"+i);
            t.assertTrue(pizza instanceof BlockItem,Component.literal("Pizza must be placeable: "+i));
            var block=((BlockItem)pizza).getBlock();
            t.assertTrue(block instanceof PizzaBlock,Component.literal("Pizza block: "+i));
            int sum=0;
            for(int bite=0;bite<8;bite++)sum+=PizzaBlock.portion(i,bite);
            t.assertTrue(sum==totals[i],Component.literal("Pizza nutrition: "+i));
            t.assertTrue(block.defaultBlockState().getValue(PizzaBlock.BITES)==0,Component.literal("Pizza starts at slice zero"));
            t.assertTrue(PizzaBlock.BITES.getPossibleValues().size()==8,Component.literal("Pizza has eight portions"));
        }
        t.assertTrue(StandArtifacts.damageFor(0)==4&&StandArtifacts.damageFor(19)==4&&StandArtifacts.damageFor(20)==8&&StandArtifacts.damageFor(39)==8&&StandArtifacts.damageFor(40)==12&&StandArtifacts.damageFor(59)==12&&StandArtifacts.damageFor(60)==16,Component.literal("Steel ball charge boundaries"));
        t.assertTrue(Core.item("arrow") instanceof StandArtifacts.Arrow&&Core.item("ball") instanceof StandArtifacts.Ball,Component.literal("Charged artifact items"));
        for(String event:Core.SFX)t.assertTrue(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(Core.id(event)),Component.literal("Registered sound: "+event));
        t.succeed();
    }

    @GameTest public void content(GameTestHelper t){
        var level=t.getLevel();
        var brewing=level.potionBrewing();
        var water=PotionContents.createItemStack(Items.POTION,Potions.WATER);
        var milk=new ItemStack(Core.item("milk"));
        var inputs=List.of(water,milk,milk,water);
        var first=List.of(Items.KELP,Items.COCOA_BEANS,Items.SUGAR,Items.PUFFERFISH);
        var last=List.of(Core.item("raspberry"),Items.SUGAR,Items.SLIME_BALL,Items.FERMENTED_SPIDER_EYE);
        for(int i=0;i<4;i++){
            ItemStack base=inputs.get(i).copy();
            for(Item ingredient:List.of(first.get(i),last.get(i))){
                var a=new ItemStack(ingredient);
                t.assertTrue(brewing.isIngredient(a)&&brewing.hasMix(base,a),Component.literal("Bad ingredient "+ingredient));
                base=brewing.mix(a,base);
            }
            t.assertTrue(base.is(Core.item(Drinks.names.get(i))),Component.literal("Bad drink "+i));
        }
        int count=0;
        for(int i=1;i<=180;i++)if(level.getServer().getAdvancements().get(Core.id("a"+i))!=null)count++;
        t.assertTrue(count==159,Component.literal("Advancements "+count));
        for(var registry:List.of(Registries.ENCHANTMENT,Registries.JUKEBOX_SONG,Registries.PAINTING_VARIANT)){
            long entries=level.registryAccess().lookupOrThrow(registry).keySet().stream().filter(id->id.getNamespace().equals("nadyamod")).count();
            t.assertTrue(entries==(registry.equals(Registries.ENCHANTMENT)?4:registry.equals(Registries.JUKEBOX_SONG)?8:6),Component.literal("Registry "+registry+" has "+entries));
        }
        t.succeed();
    }
}
