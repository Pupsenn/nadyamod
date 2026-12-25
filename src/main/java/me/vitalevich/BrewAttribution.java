package me.vitalevich;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;

/** Attribution is tied to actual server menu changes and an unchanged vanilla brewing input snapshot.
 * Both stages must be manually initiated by the same player; hopper-only or mixed-owner brews work
 * normally but cannot grant the personal brewing achievement. */
public final class BrewAttribution {
    private static final String OWNER="nadya_brewer", FINAL="nadya_brewed";
    private static final Set<String> FINAL_DRINKS=Set.of("matcha","cocoa","bubble_tea","tea");
    private record Claim(UUID owner,List<ItemStack> inputs){}
    private record InFlight(BrewingStandBlockEntity stand,Claim claim){}
    private static final Map<BrewingStandBlockEntity,Claim> claims=new WeakHashMap<>();
    private static final ThreadLocal<InFlight> active=new ThreadLocal<>();
    private BrewAttribution(){}
    public static List<ItemStack> snapshot(Container c){
        List<ItemStack> out=new ArrayList<>(4);for(int i=0;i<4;i++)out.add(c.getItem(i).copy());return List.copyOf(out);
    }
    public static boolean same(ItemStack a,ItemStack b){return a.isEmpty()&&b.isEmpty()||a.getCount()==b.getCount()&&ItemStack.isSameItemSameComponents(a,b);}
    public static boolean sameInputs(List<ItemStack> a,List<ItemStack> b){
        if(a.size()!=4||b.size()!=4)return false;for(int i=0;i<4;i++)if(!same(a.get(i),b.get(i)))return false;return true;
    }
    public static void changed(BrewingStandBlockEntity stand,List<ItemStack> before,ServerPlayer p){
        List<ItemStack> after=snapshot(stand);if(sameInputs(before,after))return;
        boolean inserted=false;for(int i=0;i<4;i++){
            ItemStack old=before.get(i),now=after.get(i);
            if(!now.isEmpty()&&(old.isEmpty()||!ItemStack.isSameItemSameComponents(old,now)||now.getCount()>old.getCount()))inserted=true;
        }
        claims.remove(stand);
        if(inserted&&!after.get(3).isEmpty()&&!p.isSpectator()&&p.isAlive())claims.put(stand,new Claim(p.getUUID(),after));
    }
    public static void begin(BrewingStandBlockEntity stand){
        active.remove();if(stand==null)return;Claim claim=claims.remove(stand);
        if(claim!=null&&sameInputs(claim.inputs,snapshot(stand)))active.set(new InFlight(stand,claim));
    }
    /** Mark only actual expected output of the real recipe. A final drink requires matching owner on its first stage. */
    public static boolean markOutput(ItemStack before,ItemStack ingredient,ItemStack result,UUID owner){
        String name=Drinks.result(before,ingredient);
        if(name==null||result.isEmpty()||!result.is(Core.item(name)))return false;
        boolean last=FINAL_DRINKS.contains(name);
        if(last&&!owner.toString().equals(before.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getStringOr(OWNER,"")))return false;
        CustomData.update(DataComponents.CUSTOM_DATA,result,t->{t.putString(OWNER,owner.toString());if(last)t.putBoolean(FINAL,true);else t.remove(FINAL);});
        return last;
    }
    public static void complete(ServerLevel l,BrewingStandBlockEntity stand){
        InFlight pending=active.get();active.remove();if(pending==null||pending.stand!=stand)return;
        var owner=pending.claim.owner;var inputs=pending.claim.inputs;
        var player=l.getServer().getPlayerList().getPlayer(owner);
        for(int i=0;i<3;i++){
            ItemStack result=stand.getItem(i);
            if(markOutput(inputs.get(i),inputs.get(3),result,owner)&&player!=null)credit(player,result);
        }
        stand.setChanged();
    }
    public static boolean credit(ServerPlayer p,ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        if(!tag.getBooleanOr(FINAL,false)||!p.getUUID().toString().equals(tag.getStringOr(OWNER,"")))return false;
        for(String name:FINAL_DRINKS)if(stack.is(Core.item(name))){
            p.addTag("brewed_"+name);if(FINAL_DRINKS.stream().allMatch(n->p.getTags().contains("brewed_"+n)))Core.win(p,18);
            CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.remove(FINAL));return true;
        }
        return false;
    }
}
