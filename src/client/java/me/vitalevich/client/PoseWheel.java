package me.vitalevich.client;
import me.vitalevich.PlayerPose;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
/** Three provisional visual styles, not new gameplay abilities. */
final class PoseWheel extends Screen {
    PoseWheel(){super(Component.literal("Позы ДжоДжо"));}
    @Override public boolean isPauseScreen(){return false;}
    private void select(int pose){
        if(ClientPlayNetworking.canSend(PlayerPose.Request.TYPE))ClientPlayNetworking.send(new PlayerPose.Request(pose));
        onClose();
    }
    private void choice(int pose,String label,int x,int y){
        addRenderableWidget(Button.builder(Component.literal(label),b->select(pose)).bounds(x,y,90,20).build());
    }
    @Override protected void init(){
        int x=width/2,y=height/2;
        choice(0,"Поза 1",x-45,y-55);
        choice(1,"Поза 2",x-102,y+15);
        choice(2,"Поза 3",x+12,y+15);
        choice(-1,"Прекратить",x-45,y+46);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(width/2-110,height/2-74,width/2+110,height/2+75,0xdd271735);
        g.drawCenteredString(font,title,width/2,height/2-68,0xffe6c6ff);
        g.drawCenteredString(font,"Выбери позу",width/2,height/2-9,0xffffffff);
        super.render(g,mx,my,delta);
    }
}
