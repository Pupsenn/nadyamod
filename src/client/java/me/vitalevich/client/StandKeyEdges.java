package me.vitalevich.client;

import java.util.Objects;

/** A bounded button-edge queue, independent of vanilla's single-binding reverse map. */
final class StandKeyEdges {
    private final Object[] bindings=new Object[4];
    private int held,arm,pending;
    void bind(int action,Object key){
        if(!valid(action)||Objects.equals(bindings[action],key))return;
        int bit=1<<action;bindings[action]=key;held&=~bit;arm&=~bit;pending&=~bit;
    }
    void set(int action,boolean down){
        if(!valid(action)||bindings[action]==null)return;
        int bit=1<<action;
        if(down){if((held&bit)==0){held|=bit;arm|=bit;}}
        else{held&=~bit;arm&=~bit;}
    }
    void click(int action){
        if(!valid(action))return;int bit=1<<action;
        if((arm&bit)!=0){pending|=bit;arm&=~bit;}
    }
    int drain(){int result=pending;pending=0;return result;}
    void clear(){held=arm=pending=0;}
    private static boolean valid(int action){return action>=0&&action<4;}
}
