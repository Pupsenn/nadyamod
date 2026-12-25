package me.vitalevich;

import java.util.ArrayDeque;
import java.util.SplittableRandom;

/** Fictional in-game market. Seed is kept on the server until the ticket settles. */
public final class MarketPath {
    private MarketPath(){}
    public static final int MIN=1000,MAX=99000,STEPS=40,INTERVAL=250,WINDOW=76;
    // NVDA fast/choppy; EUTR steady medium; GAS regime shifts; MLNA bursts; LETO slow.
    private static final double[] VOL={.105,.050,.064,.083,.022};
    private static final double[] MOM={.18,.45,.32,.27,.68};
    private static double gaussian(SplittableRandom r){
        return Math.sqrt(-2*Math.log(Math.max(1e-12,r.nextDouble())))*Math.cos(2*Math.PI*r.nextDouble());
    }
    private static int price(double x){
        return Math.clamp((int)Math.round(50000+48500*Math.tanh(x)),MIN+1,MAX-1);
    }
    private static double latent(int price){
        double u=Math.clamp((price-50000)/48500.0,-.999,.999);
        return .5*Math.log((1+u)/(1-u));
    }
    private static final class Dynamics {
        final SplittableRandom random;
        final int asset;
        double velocity;
        int regime,remaining;
        Dynamics(SplittableRandom random,int asset){this.random=random;this.asset=asset;}
        double step(){
            if(--remaining<=0){
                regime=random.nextInt(3);
                remaining=asset==2?random.nextInt(8,30):asset==3?random.nextInt(6,23):random.nextInt(15,46);
            }
            double mult=switch(asset){
                case 2 -> new double[]{.35,1,2.4}[regime];
                case 3 -> new double[]{.5,1.3,1.9}[regime];
                default -> new double[]{.85,1,1.15}[regime];};
            double shock=gaussian(random)*VOL[asset]*mult;
            if((asset==0||asset==3)&&random.nextDouble()<.025)shock*=2.6;
            velocity=MOM[asset]*velocity+shock;
            return velocity;
        }
    }

    /** Unbiased independent end direction; a stochastic bridge makes the visible path until settlement.
     * Entry/endpoint comparison is the actual game result; the future samples never go to the client. */
    public static int[] ticket(long seed,int asset,int entry){
        if(asset<0||asset>=VOL.length||entry<=MIN+1||entry>=MAX-1)throw new IllegalArgumentException("Invalid ticket");
        SplittableRandom random=new SplittableRandom(seed);
        boolean up=random.nextBoolean();
        Dynamics dynamic=new Dynamics(random.split(),asset);
        double start=latent(entry);
        double magnitude=Math.min(.75,.025+Math.abs(gaussian(random))*VOL[asset]*4.7);
        int target=price(start+(up?magnitude:-magnitude));
        target=up?Math.max(entry+1,target):Math.min(entry-1,target);
        target=Math.clamp(target,MIN+1,MAX-1);
        // Extremely near the numerical boundary, tickets still have an exact opposite endpoint.
        if(target==entry)throw new IllegalArgumentException("Entry at unsupported extreme");
        double displacement=latent(target)-start;
        double[] drift=new double[STEPS+1];
        for(int i=1;i<=STEPS;i++)drift[i]=drift[i-1]+dynamic.step();
        int[] out=new int[STEPS+1];out[0]=entry;
        for(int i=1;i<STEPS;i++){
            double f=i/(double)STEPS;
            double bridge=.38*(drift[i]-f*drift[STEPS]);
            out[i]=price(start+f*displacement+bridge);
        }
        out[STEPS]=target;
        return out;
    }
    public static boolean won(long seed,int asset,int entry,int direction){
        int endpoint=ticket(seed,asset,entry)[STEPS];
        return direction>0?endpoint>entry:endpoint<entry;
    }

    /** Only past prices, ticket entry and observed progress are sent to the client. */
    public record View(int[][] prices,int entryAsset,int entryPrice,int progress) {}
    private static final class Series {
        final ArrayDeque<Integer> points=new ArrayDeque<>(WINDOW);
        final Dynamics dynamic;
        double current;
        Series(SplittableRandom random,int asset){
            dynamic=new Dynamics(random,asset);
            current=(random.nextDouble()-.5)*.24;
            for(int i=0;i<WINDOW;i++)tick();
        }
        void tick(){
            // Soft restoring force, never a hard floor bounce or periodic sine.
            current=current*(.97-.11*Math.min(1,current*current))+dynamic.step();
            current=Math.clamp(current,-2.8,2.8);
            append(price(current));
        }
        void append(int value){
            if(points.size()>=WINDOW)points.removeFirst();
            points.addLast(value);
            current=latent(value);
        }
        int latest(){return points.getLast();}
        int[] values(){return points.stream().mapToInt(Integer::intValue).toArray();}
    }
    public static final class Board {
        private final Series[] series=new Series[5];
        private long updated,due=Long.MIN_VALUE,seed;
        private int asset=-1,entry,progress;
        private int[] path;
        public Board(long seed,long now){
            SplittableRandom random=new SplittableRandom(seed);
            for(int i=0;i<series.length;i++)series[i]=new Series(random.split(),i);
            updated=now;
        }
        public int latest(int asset){return series[asset].latest();}
        public void update(long now,int ticketAsset,long ticketDue,int entryPrice,long ticketSeed,boolean active){
            boolean valid=active&&ticketAsset>=0&&ticketAsset<series.length&&entryPrice>MIN+1&&entryPrice<MAX-1;
            if(valid&&(due!=ticketDue||asset!=ticketAsset||seed!=ticketSeed)){
                due=ticketDue;asset=ticketAsset;entry=entryPrice;seed=ticketSeed;progress=0;
                path=ticket(seed,asset,entry);
                if(series[asset].latest()!=entry){series[asset].points.clear();series[asset].append(entry);}
            }else if(!valid){asset=-1;entry=progress=0;path=null;due=Long.MIN_VALUE;}
            long elapsed=Math.max(0,now-updated);
            int steps=(int)Math.min(WINDOW,elapsed/INTERVAL);
            if(steps>0){
                updated=elapsed/INTERVAL>WINDOW?now:updated+steps*INTERVAL;
                for(int s=0;s<steps;s++)for(int i=0;i<series.length;i++)if(i!=asset)series[i].tick();
            }
            if(valid&&path!=null){
                int observed=(int)Math.clamp((now-(ticketDue-STEPS*INTERVAL))/INTERVAL,0L,(long)STEPS);
                while(progress<observed)series[asset].append(path[++progress]);
            }
        }
        public View view(){
            int[][] data=new int[series.length][];
            for(int i=0;i<data.length;i++)data[i]=series[i].values();
            return new View(data,asset,entry,progress);
        }
    }
}
