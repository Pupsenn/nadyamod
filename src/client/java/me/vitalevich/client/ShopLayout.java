package me.vitalevich.client;
/** Presentation only: a side panel must never cover real inventory slots or lie outside the screen. */
public final class ShopLayout {
    private ShopLayout(){}
    public record Panel(int x,int width){}
    public static boolean validRole(int role){return role==0||role==1;}
    public static Panel panel(int left,int imageWidth,int screenHeight,int screenWidth){
        if(screenHeight<160)return new Panel(-1,0);
        int right=left+imageWidth+6;
        int available=screenWidth-right-4;
        if(available>=138)return new Panel(right,Math.min(148,available));
        available=left-10;
        if(available>=138){int width=Math.min(148,available);return new Panel(left-6-width,width);}
        return new Panel(-1,0);
    }
}
