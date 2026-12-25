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
    private static int clock,readyAt,replyDeadline;
    private static boolean awaiting;
    public static int visiblePalette(Screen screen){return screen instanceof Loom loom?loom.paletteMask:0;}
    public static void init(){
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc->{
            clock++;if(awaiting&&clock>=replyDeadline)awaiting=false;
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{clock=readyAt=replyDeadline=0;awaiting=false;});
        ClientPlayNetworking.registerGlobalReceiver(Embroidery.StitchResult.TYPE,(msg,ctx)->{
            awaiting=false;readyAt=clock+Math.clamp(msg.remaining(),0,160);
            if(ctx.client().screen instanceof Loom loom&&loom.pendingAnchor>=0){
                if(msg.accepted()&&msg.anchor()>=0&&msg.anchor()<256)loom.anchor=msg.anchor();
                loom.pendingAnchor=-1;
            }
        });
        UseItemCallback.EVENT.register((p,l,h)->{
            if(l.isClientSide()&&h==InteractionHand.MAIN_HAND&&!p.isSpectator()
                &&p.getMainHandItem().is(Core.item("embroidery"))){
                Minecraft.getInstance().setScreen(new Loom());
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }
    static final class Loom extends Screen {
        int x,y,size,color=0,last=-1,zoom,dragButton=-1,paletteMask,anchor=-1,pendingAnchor=-1;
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
            if(minecraft.player==null||!minecraft.player.getMainHandItem().is(Core.item("embroidery"))){minecraft.setScreen(null);return;}
            updatePalette();
        }
        void updatePalette(){
            var p=minecraft.player;
            if(p==null)return;
            paletteMask=Embroidery.availableColors(p,p.getMainHandItem());
            if(color<=0||(paletteMask&(1<<(color-1)))==0)color=paletteMask==0?0:Integer.numberOfTrailingZeros(paletteMask)+1;
        }
        int paletteColor(int slot){
            for(int c=1;c<=16;c++)if((paletteMask&(1<<(c-1)))!=0&&slot--==0)return c;
            return 0;
        }
        int rgb(int c){return c==0?0xffefe3cc:DyeColor.byId(c-1).getTextureDiffuseColor()|0xff000000;}
        public void render(GuiGraphics g,int mx,int my,float delta){
            super.render(g,mx,my,delta);
            var held=minecraft.player.getMainHandItem();
            updatePalette();
            byte[] cells=Embroidery.grid(held);
            g.drawCenteredString(font,"16 × 16   "+Embroidery.stitches(held)+"/256",width/2,y-11,-1);
            for(int i=0;i<272;i++){
                int a=x+i%16*size,b=y+i/16*size;
                boolean palette=i>=256;
                int c=palette?paletteColor(i-256):cells[i];
                if(palette&&c==0)continue;
                g.fill(a,b,a+size,b+size,palette&&c==color?-1:0xff61442e);
                g.fill(a+1,b+1,a+size,b+size,palette?rgb(c):rgb(0));
                if(!palette&&c!=0)for(int j=1;j<size-1;j++){
                    g.fill(a+j,b+j,a+j+2,b+j+2,rgb(c));
                    g.fill(a+j,b+size-j-1,a+j+2,b+size-j+1,rgb(c));
                }
            }
            g.drawCenteredString(font,paletteMask==0?"Нет доступных ниток":"ЛКМ шить • ПКМ распустить • СКМ цвет • Shift линия",width/2,y+size*17+28,-1);
        }
        public boolean mouseScrolled(double a,double b,double dx,double dy){
            zoom=Math.clamp(zoom-(int)Math.signum(dy),0,4);
            String title=name.getValue();
            rebuildWidgets();name.setValue(title);return true;
        }
        public boolean mouseClicked(double a,double b,int button){
            if(super.mouseClicked(a,b,button))return true;
            if(a<x||a>=x+size*16||b<y||b>=y+size*17)return false;
            boolean line=button==0&&hasShiftDown()&&anchor>=0;
            int previous=line?anchor:-1;
            dragButton=-1;
            setFocused(null);
            if(b>=y+size*16){updatePalette();int chosen=paletteColor((int)(a-x)/size);if(chosen>0)color=chosen;last=-1;return true;}
            if(button==0||button==1)dragButton=button;
            return paint(a,b,button,previous,line);
        }
        public boolean mouseReleased(double a,double b,int button){dragButton=-1;return super.mouseReleased(a,b,button);}
        public boolean mouseDragged(double a,double b,int button,double dx,double dy){
            return button==dragButton&&paint(a,b,button,last,false);
        }
        boolean paint(double a,double b,int button,int previous,boolean line){
            if(a<x||a>=x+size*16||b<y||b>=y+size*16)return false;
            int u=(int)(a-x)/size,v=(int)(b-y)/size,i=u+v*16;
            if(button==2){
                int pick=Embroidery.grid(minecraft.player.getMainHandItem())[i];
                updatePalette();if(pick>0&&(paletteMask&(1<<(pick-1)))!=0)color=pick;
                return true;
            }
            if(button!=0&&button!=1)return false;
            if(previous==i)return true;
            updatePalette();
            if(button==0&&color==0)return true;
            if(!ClientPlayNetworking.canSend(Embroidery.Action.TYPE))return false;
            // Every input is evaluated once. While the previous stitch is pending or cooling down,
            // consume the UI event without filling gaps or retaining any delayed path.
            if(awaiting||clock<readyAt){last=i;return true;}
            if(line){
                if(!ClientPlayNetworking.canSend(Embroidery.Line.TYPE))return false;
                ClientPlayNetworking.send(new Embroidery.Line(previous,i,color));
            }else ClientPlayNetworking.send(new Embroidery.Action(i,button==1?0:color,""));
            pendingAnchor=i;awaiting=true;replyDeadline=clock+40;
            last=i;return true;
        }
    }
}
