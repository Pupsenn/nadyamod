package me.vitalevich;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.core.registries.Registries;
import java.util.*;

public class NadyaChecks {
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
