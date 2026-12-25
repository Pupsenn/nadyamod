package me.vitalevich.client;

import me.vitalevich.Literature.Scent;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.List;

public final class LiteratureClient {
    private static List<BlockPos> points=List.of();
    private static long until;
    public static void init(){
        ClientPlayNetworking.registerGlobalReceiver(Scent.TYPE,(msg,ctx)->{
            points=msg.points();
            until=System.nanoTime()+1300000000L;
        });
        HudRenderCallback.EVENT.register((g,t)->{
            var mc=Minecraft.getInstance();
            if(mc.player==null||!mc.player.isShiftKeyDown()||System.nanoTime()>until)return;
            for(var pos:points){
                var v=mc.gameRenderer.projectPointToScreen(pos.getCenter());
                if(v.z<0||v.z>1||Math.abs(v.x)>1||Math.abs(v.y)>1)continue;
                int x=(int)((1+v.x)*g.guiWidth()/2),y=(int)((1-v.y)*g.guiHeight()/2);
                g.renderOutline(x-4,y-4,9,9,0xffffba45);
                g.fill(x-1,y-1,x+2,y+2,0xffffef9a);
            }
        });
    }
}
