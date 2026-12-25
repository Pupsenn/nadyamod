package me.vitalevich.client;
import java.util.ArrayList;
import java.util.List;
/** Pure helpers for HUD countdown and canvas gesture; server remains authoritative. */
public final class VisualState {
    private VisualState(){}
    public static boolean validPose(int pose){return pose>=0&&pose<3;}
    public static int secondsLeft(int remaining,int received,int now){
        return (int)((Math.max(0L,(long)remaining-Math.max(0L,(long)now-received))+19)/20);
    }
    public static List<Integer> cells(int previous,int next,boolean interpolate){
        if(next<0||next>=256)return List.of();
        if(!interpolate||previous<0||previous>=256||previous==next)return List.of(next);
        int x=previous%16,y=previous/16,tx=next%16,ty=next/16;
        int dx=Math.abs(tx-x),sx=x<tx?1:-1,dy=-Math.abs(ty-y),sy=y<ty?1:-1,err=dx+dy;
        List<Integer> points=new ArrayList<>(16);
        while(true){
            points.add(y*16+x);
            if(x==tx&&y==ty)return List.copyOf(points);
            int twice=2*err;if(twice>=dy){err+=dy;x+=sx;}if(twice<=dx){err+=dx;y+=sy;}
        }
    }
}
