package me.vitalevich.client.mixin;

import me.vitalevich.client.ShopLayout;
import me.vitalevich.client.ShopPresentation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Merchant presentation over vanilla inventory, using exclusively the existing server click protocol. */
@Mixin(ContainerScreen.class)
abstract class NadyaShopScreen extends AbstractContainerScreen<ChestMenu> {
    protected NadyaShopScreen(ChestMenu menu,Inventory inventory,Component title){super(menu,inventory,title);}
    private static final int CREAM=0xfffff1d0;
    @Inject(method="renderBg",at=@At("TAIL"))
    private void nadyaShopPanel(GuiGraphics g,float delta,int mouseX,int mouseY,CallbackInfo ci){
        int role=ShopPresentation.role(menu);
        if(!ShopLayout.validRole(role))return;
        var panel=ShopLayout.panel(leftPos,imageWidth,height,width);
        if(panel.width()==0)return; // Native chest tooltips remain available at every GUI scale.
        int x=panel.x(),y=Math.max(4,Math.min(topPos,height-154)),w=panel.width();
        int dark=role==0?0xff25352a:0xff512a17,accent=role==0?0xffb3d39b:0xfff6ad54;
        g.fill(x,y,x+w,y+150,0xff161418);g.fill(x+1,y+1,x+w-1,y+149,dark);
        g.fill(x+1,y+1,x+w-1,y+16,accent);
        g.drawCenteredString(font,role==0?"ТЕЙКУ · МЕНЮ":"ДОДО · МЕНЮ",x+w/2,y+5,0xff242019);
        g.drawString(font,"ЛКМ по товару сверху",x+5,y+20,CREAM,false);
        for(int i=0;i<6;i++){
            // The real server-synchronized item name contains the exact price; no duplicate price constants.
            String label=ShopPresentation.label(menu,i);
            int separator=label.lastIndexOf(" • ");
            if(separator>=0){
                String price=label.substring(separator+3);
                int priceWidth=font.width(price);
                int nameWidth=Math.max(0,w-16-priceWidth);
                g.drawString(font,font.plainSubstrByWidth(label.substring(0,separator),nameWidth),x+5,y+33+i*12,CREAM,false);
                g.drawString(font,price,x+w-5-priceWidth,y+33+i*12,accent,false);
            }else{
                g.drawString(font,font.plainSubstrByWidth(label,w-10),x+5,y+33+i*12,CREAM,false);
            }
        }
        g.fill(x+5,y+108,x+w-5,y+109,accent);
        g.drawString(font,font.plainSubstrByWidth(ShopPresentation.label(menu,26),w-10),x+5,y+113,accent,false);
        if(role==0){
            g.drawString(font,"Малина: слоты продажи",x+5,y+126,CREAM,false);
            g.drawString(font,"Вышивка: ЛКМ в инв.",x+5,y+137,CREAM,false);
        }else{
            g.drawString(font,"Оплата всеми стаками",x+5,y+126,CREAM,false);
            g.drawString(font,"Пицца: 8 порций",x+5,y+137,CREAM,false);
        }
    }
}
