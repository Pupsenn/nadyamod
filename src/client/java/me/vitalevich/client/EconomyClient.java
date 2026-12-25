package me.vitalevich.client;

import me.vitalevich.Economy;
import me.vitalevich.Core;
import me.vitalevich.client.geo.GeoRuntime;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class EconomyClient {
    public static void init(){
        ClientPlayNetworking.registerGlobalReceiver(Economy.Update.TYPE,(packet,c)->{
            var a=Economy.decode(packet.data().substring(1));
            if(packet.data().startsWith("1"))c.client().setScreen(new Phone(a));
            else if(c.client().screen instanceof Phone f)f.a=a;
        });
    }
    static class Phone extends Screen {
        Economy.Account a;
        boolean app,navigation,lastPaisley;
        int asset,x,y;
        EditBox amount;
        Phone(Economy.Account a){super(Component.literal("Телефон"));this.a=a;asset=a.asset;}
        public boolean isPauseScreen(){return false;}
        void button(String text,int i,int j,int w,Runnable action){
            addRenderableWidget(Button.builder(Component.literal(text),b->action.run())
                .bounds(x+i,y+j,w,18).build());
        }
        void bet(int d){
            if(d!=0&&(a.stake>0||amount.getValue().isEmpty()))return;
            minecraft.getConnection().sendCommand("nadyabet "+d*(asset+1)+" "+(d==0?"0":amount.getValue()));
        }
        boolean paisley(){
            if(minecraft==null||minecraft.player==null||!minecraft.player.isHolding(Core.item("phone")))return false;
            var stand=GeoRuntime.localVisual(minecraft.player.getId());
            return stand!=null&&stand.standId()==11&&stand.action()!=4;
        }
        void locate(String target){
            if(!paisley()||minecraft.getConnection()==null)return;
            // Fixed destination list; server independently validates stand, phone and cooldown.
            minecraft.getConnection().sendCommand("stand locate "+target);
            onClose();
        }
        @Override public void tick(){
            if(minecraft.player==null||!minecraft.player.isHolding(Core.item("phone"))){onClose();return;}
            boolean active=paisley();
            if(!app&&active!=lastPaisley){
                if(!active)navigation=false;
                rebuildWidgets();
            }
        }
        protected void init(){
            x=width/2-115;y=height/2-106;
            lastPaisley=paisley();
            if(!app){
                if(navigation&&lastPaisley){
                    button("Деревня",20,42,190,()->locate("village"));
                    button("Тейку",20,63,190,()->locate("teiku"));
                    button("Додо Пицца",20,84,190,()->locate("dodo"));
                    button("Клуб",20,105,190,()->locate("club"));
                    button("Предмет (левая рука)",20,126,190,()->locate("item"));
                    button("← Назад",20,168,190,()->{navigation=false;rebuildWidgets();});
                    return;
                }
                navigation=false;
                button("Бинарные опционы",20,80,190,()->{app=true;bet(0);rebuildWidgets();});
                if(lastPaisley)button("Paisley Park · Навигация",20,102,190,()->{navigation=true;rebuildWidgets();});
                return;
            }
            for(int i=0;i<5;i++){
                int k=i;
                button(Economy.ASSETS[i],i*46,17,45,()->{if(a.stake==0)asset=k;});
            }
            amount=addRenderableWidget(new EditBox(font,x+3,y+125,92,16,title));
            amount.setFilter(s->s.matches("[0-9]{0,8}"));
            amount.setValue("1");
            int i=0;
            for(String s:"1 5 10 25 50 67 100 250 500 Всё".split(" ")){
                button(s,i%5*46,83+i/5*19,45,()->amount.setValue(s.equals("Всё")?"0":s));
                i++;
            }
            button("↑ Рост",100,124,63,()->bet(1));
            button("↓ Спад",165,124,64,()->bet(-1));
        }
        void line(GuiGraphics g,String s,int h){g.drawCenteredString(font,s,x+115,y+h,-1);}
        public void render(GuiGraphics g,int mx,int my,float t){
            super.render(g,mx,my,t);
            line(g,"От Самого настоящего андерграунда",197);
            if(!app){
                if(navigation&&lastPaisley){
                    line(g,"Paisley Park · Выбрать цель",18);
                    line(g,"Предмет: фильтр по левой руке",148);
                    line(g,"Пустая рука — ближайший предмет",158);
                }
                return;
            }
            line(g,Economy.ASSETS[asset]+"   Баланс "+a.cash+"   Итог "+a.net,3);
            g.fill(x,y+36,x+230,y+80,0xff121927);
            for(int i=0;i<230;i++){
                double v=i+System.currentTimeMillis()/50+asset*222;
                int h=y+58+(int)(12*Math.sin(v/18)+6*Math.sin(v/7)+2*Math.cos(v));
                g.fill(x+i,h,x+i+1,h+3,0xff60efcb);
            }
            line(g,a.stake==0?"0 = всё   •   50%   •   10 сек.":"Ставка "+a.stake+"   "+Math.max(0,(a.due-System.currentTimeMillis()+999)/1000)+" сек.",149);
            line(g,a.history,165);
            line(g,"Серия "+a.streak,180);
        }
    }
}
