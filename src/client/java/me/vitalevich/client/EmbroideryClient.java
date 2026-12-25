package me.vitalevich.client;

import me.vitalevich.*;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.item.DyeColor;

public final class EmbroideryClient {
    public static void init(){
        UseItemCallback.EVENT.register((p,l,h)->{
            if(l.isClientSide()&&h==InteractionHand.MAIN_HAND&&!p.isSpectator()
                &&p.getMainHandItem().is(Core.item("embroidery"))){
                Minecraft.getInstance().setScreen(new Loom());
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }
    private static class Loom extends Screen {
        int x,y,size,color=1,last=-1,zoom,dragButton=-1;
        EditBox name;
        Loom(){super(Component.literal("Вышивание"));}
        public boolean isPauseScreen(){return false;}
        protected void init(){
            size=Math.max(4,Math.min((height-74)/16,(width-24)/16)-zoom);
            x=width/2-size*8;y=(height-size*16-62)/2+12;
            int bottom=y+size*17+6;
            name=addRenderableWidget(new EditBox(font,width/2-101,bottom,104,18,Component.literal("Название")));
            name.setHint(Component.literal("Название"));
            name.setMaxLength(32);
            addRenderableWidget(Button.builder(Component.literal("Завершить"),b->{
                ClientPlayNetworking.send(new Embroidery.Action(-1,0,name.getValue()));
                minecraft.setScreen(null);
            }).bounds(width/2+8,bottom,94,18).build());
        }
        public void onClose(){
            ClientPlayNetworking.send(new Embroidery.Action(-2,0,""));
            super.onClose();
        }
        public void tick(){
            if(minecraft.player==null||!minecraft.player.getMainHandItem().is(Core.item("embroidery")))minecraft.setScreen(null);
        }
        int rgb(int c){return c==0?0xffefe3cc:DyeColor.byId(c-1).getTextureDiffuseColor()|0xff000000;}
        public void render(GuiGraphics g,int mx,int my,float delta){
            super.render(g,mx,my,delta);
            var held=minecraft.player.getMainHandItem();
            byte[] cells=Embroidery.grid(held);
            g.drawCenteredString(font,"16 × 16   "+Embroidery.stitches(held)+"/256",width/2,y-11,-1);
            for(int i=0;i<272;i++){
                int a=x+i%16*size,b=y+i/16*size;
                boolean palette=i>=256;
                int c=palette?i-255:cells[i];
                g.fill(a,b,a+size,b+size,palette&&c==color?-1:0xff61442e);
                g.fill(a+1,b+1,a+size,b+size,palette?rgb(c):rgb(0));
                if(!palette&&c!=0)for(int j=1;j<size-1;j++){
                    g.fill(a+j,b+j,a+j+2,b+j+2,rgb(c));
                    g.fill(a+j,b+size-j-1,a+j+2,b+size-j+1,rgb(c));
                }
            }
            g.drawCenteredString(font,"ЛКМ шить • ПКМ распустить • СКМ цвет • Shift линия",width/2,y+size*17+28,-1);
        }
        public boolean mouseScrolled(double a,double b,double dx,double dy){
            zoom=Math.clamp(zoom-(int)Math.signum(dy),0,4);
            String title=name.getValue();
            rebuildWidgets();name.setValue(title);return true;
        }
        public boolean mouseClicked(double a,double b,int button){
            if(super.mouseClicked(a,b,button))return true;
            if(a<x||a>=x+size*16||b<y||b>=y+size*17)return false;
            int previous=hasShiftDown()?last:-1;
            dragButton=-1;
            setFocused(null);
            if(b>=y+size*16){color=1+(int)(a-x)/size;last=-1;return true;}
            if(button==0||button==1)dragButton=button;
            return paint(a,b,button,hasShiftDown()?previous:-1);
        }
        public boolean mouseReleased(double a,double b,int button){dragButton=-1;return super.mouseReleased(a,b,button);}
        public boolean mouseDragged(double a,double b,int button,double dx,double dy){
            return button==dragButton&&paint(a,b,button,last);
        }
        boolean paint(double a,double b,int button,int previous){
            if(a<x||a>=x+size*16||b<y||b>=y+size*16)return false;
            int u=(int)(a-x)/size,v=(int)(b-y)/size,i=u+v*16;
            if(button==2){
                int pick=Embroidery.grid(minecraft.player.getMainHandItem())[i];
                if(pick>0)color=pick;
                return true;
            }
            if(button!=0&&button!=1)return false;
            if(previous==i)return true;
            if(!ClientPlayNetworking.canSend(Embroidery.Action.TYPE))return false;
            for(int cell:VisualState.cells(previous,i,previous>=0)){
                if(cell!=previous)ClientPlayNetworking.send(new Embroidery.Action(cell,button==1?0:color,""));
            }
            last=i;return true;
        }
    }
}
