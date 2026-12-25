package me.vitalevich;
import java.util.Arrays;
public final class MarketPathTest {
    private static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    public static void main(String[] args) {
        long floor=0,total=0;double[] speed=new double[5];int[] up=new int[5];
        for(int asset=0;asset<5;asset++){
            for(long seed=0;seed<5000;seed++){
                int entry=(int)(25000+seed%50000);
                var a=MarketPath.ticket(seed,asset,entry);
                var b=MarketPath.ticket(seed,asset,entry);
                check(Arrays.equals(a,b),"seed reproducibility");
                check(a.length==41&&a[0]==entry,"entry/10s");
                check(a[40]!=entry,"no tie");
                if(a[40]>entry)up[asset]++;
                for(int i=1;i<a.length;i++){check(a[i]>MarketPath.MIN&&a[i]<MarketPath.MAX,"never sticks to price floor");
                    speed[asset]+=Math.abs(a[i]-a[i-1]);if(a[i]<MarketPath.MIN+(MarketPath.MAX-MarketPath.MIN)*.1)floor++;total++;}
            }
            check(Math.abs(up[asset]-2500)<180,"profile endpoint fairness");
        }
        System.out.println("floor="+floor/(double)total+" speed="+Arrays.toString(speed)+" up="+Arrays.toString(up));check(floor/(double)total<.012,"rare floor observations");
        check(speed[0]>speed[4]*2.2,"fast NVDA vs slow LETO");
        check(speed[2]>speed[4]*1.3,"variable GAS vs slow LETO");
        // Original chart bottom decile: baseline 44 px chart, y>=76 of 36..80.
        int baselineFloor=0;
        for(int v=0;v<100000;v++){
            int y=58+(int)(12*Math.sin(v/18.0)+6*Math.sin(v/7.0)+2*Math.cos(v));
            if(y>=76)baselineFloor++;
        }
        check(floor/(double)total<baselineFloor/100000.0,"fewer extreme bottoms than old sine");
        // Extreme starting prices still have essentially fair outcomes; no mean-reversion betting edge.
        for(int entry:new int[]{1600,5000,95000,98400}){
            int rises=0;
            for(long seed=0;seed<5000;seed++){
                int[] q=MarketPath.ticket(seed,2,entry);
                if(q[40]>entry)rises++;
                check(MarketPath.won(seed,2,entry,1)!=MarketPath.won(seed,2,entry,-1),"direction is exactly complementary");
            }
            check(Math.abs(rises-2500)<180,"fair even near extrema");
        }
        // Real-time idle market, sample sequentially; regime changes should produce long differing-volatility windows.
        var live=new MarketPath.Board(12,0);
        int[] last=new int[5],run=new int[5],maxRun=new int[5];
        double[] idleSpeed=new double[5];int idleFloor=0;
        double gasWindowMin=Double.POSITIVE_INFINITY,gasWindowMax=0,gasWindow=0;
        for(int a=0;a<5;a++)last[a]=live.latest(a);
        for(int i=1;i<=20000;i++){
            live.update(i*250L,-1,0,0,0,false);
            for(int a=0;a<5;a++){
                int value=live.latest(a),delta=Math.abs(value-last[a]);idleSpeed[a]+=delta;last[a]=value;
                if(a==2)gasWindow+=delta;
                if(value<MarketPath.MIN+(MarketPath.MAX-MarketPath.MIN)*.1){idleFloor++;maxRun[a]=Math.max(maxRun[a],++run[a]);}else run[a]=0;
            }
            if(i%20==0){gasWindowMin=Math.min(gasWindowMin,gasWindow/20);gasWindowMax=Math.max(gasWindowMax,gasWindow/20);gasWindow=0;}
        }
        System.out.println("idle floor="+idleFloor/100000.0+" max floor-run="+Arrays.toString(maxRun)+" mean steps="+Arrays.toString(Arrays.stream(idleSpeed).map(v->v/20000).toArray())+" GAS windows="+gasWindowMin+".."+gasWindowMax);
        check(idleFloor/100000.0<baselineFloor/100000.0,"idle market also avoids extreme floors");
        check(idleSpeed[0]>idleSpeed[4]*2.2,"market NVDA fast vs LETO slow");
        check(gasWindowMax>gasWindowMin*3,"variable GAS regimes differ");
        var board=new MarketPath.Board(91,1000);
        int start=board.latest(0);
        board.update(1000,0,11000,start,999,true);
        var before=board.view();
        check(before.entryAsset()==0&&before.entryPrice()==start,"real entry exposed");
        int[] path=MarketPath.ticket(999,0,start);
        board.update(1250,0,11000,start,999,true);
        var shown=board.view().prices()[0];
        check(shown[shown.length-1]==path[1],"only first observed step revealed");
        var reconnect=new MarketPath.Board(782,1500);
        reconnect.update(1500,0,11000,start,999,true);
        int[] recovered=reconnect.view().prices()[0];
        check(recovered[recovered.length-1]==path[2]&&reconnect.view().progress()==2,"reconnect resumes observed prefix");
        check(recovered.length<=3,"reconnect cannot leak future samples");
        board.update(11000,0,11000,start,999,true);
        shown=board.view().prices()[0];check(shown[shown.length-1]==path[40],"settlement matches plotted endpoint");
        System.out.println("PASS: ticket/board 25,000 seeds, up="+Arrays.toString(up)+", mean steps="+Arrays.toString(Arrays.stream(speed).map(v->v/200000).toArray())+", floor="+floor/(double)total);
    }
}
