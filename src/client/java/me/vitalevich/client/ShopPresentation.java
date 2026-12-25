package me.vitalevich.client;

import me.vitalevich.Places;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

/** Metadata from the existing server ChestMenu. Never adds or changes an inventory slot. */
public final class ShopPresentation {
    private static ChestMenu shop;
    private static int role=-1;
    private ShopPresentation(){}
    static void init(){
        ClientPlayNetworking.registerGlobalReceiver(Places.ShopVisual.TYPE,(msg,ctx)->{
            var p=ctx.client().player;
            if(p==null||!(p.containerMenu instanceof ChestMenu menu)||menu.containerId!=msg.containerId()||menu.slots.size()!=63||!ShopLayout.validRole(msg.role()))return;
            shop=menu;role=msg.role();
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(mc.player==null||mc.level==null||mc.player.containerMenu!=shop)clear();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->clear());
    }
    private static void clear(){shop=null;role=-1;}
    public static int role(ChestMenu menu){
        var p=Minecraft.getInstance().player;
        return p!=null&&p.containerMenu==menu&&menu==shop?role:-1;
    }
    public static String label(ChestMenu menu,int index){
        if(index<0||index>=menu.slots.size())return "—";
        ItemStack stack=menu.getSlot(index).getItem();
        return stack.isEmpty()?"—":stack.getHoverName().getString();
    }
}
