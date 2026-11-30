package com.horizon360.camera;

/** Unwrapped, timestamp-indexed roll from the fused Android orientation sensor. */
final class HorizonTracker {
    private static final int N=1024;
    private final long[] time=new long[N];
    private final double[] angle=new double[N];
    private int head=0,size=0;
    private double current=0;
    private boolean valid=false, projected=false;
    private long last=0;
    synchronized void reset(){head=size=0;current=0;valid=projected=false;last=0;}
    static double wrap(double a){return Math.atan2(Math.sin(a),Math.cos(a));}
    synchronized void add(long t,float x,float y,boolean fallback){
        if(t<=last)return;
        double dt=last==0?0.01:Math.min(.1,(t-last)*1e-9);
        double norm=Math.hypot(x,y);
        if(projected?norm<.20:norm<.35){projected=false;}
        else{
            double target=Math.atan2(x,y);
            if(!valid){current=target;valid=true;}
            else{
                double delta=wrap(target-current);
                double alpha=fallback?1-Math.exp(-dt/.035):1.0;
                // Bound reacquisition after pointing the lens nearly vertically.
                double max=(projected?18.0:5.0)*dt;
                current+=Math.max(-max,Math.min(max,delta*alpha));
            }
            projected=true;
        }
        last=t;
        if(!valid)return;
        time[head]=t;angle[head]=current;head=(head+1)%N;size=Math.min(N,size+1);
    }
    /** Symmetric, velocity-adaptive local filter: never samples unobserved future data.
     * Correction is bounded to preserve true fast roll. */
    synchronized float precisionAt(long t){
        float mid=at(t);if(size<5)return mid;
        long latest=time[(head-1+N)%N];
        if(latest<t+12000000L)return mid;
        double velocity=Math.abs(wrap(at(t+10000000L)-at(t-10000000L)))/.020;
        long window=(long)(12000000L/(1.0+velocity*1.5));
        if(window<3000000L)return mid;
        double a=wrap(at(t-window)-mid),b=wrap(at(t+window)-mid);
        double correction=.25*(a+b);
        double max=Math.toRadians(.35);
        return (float)wrap(mid+Math.max(-max,Math.min(max,correction)));
    }
    synchronized float at(long t){
        if(size==0)return 0;
        int newest=(head-1+N)%N;
        if(t>=time[newest])return (float)wrap(angle[newest]);
        int newer=newest;
        for(int k=1;k<size;k++){
            int older=(head-1-k+N)%N;
            if(t>=time[older]){
                double f=(t-time[older])/(double)(time[newer]-time[older]);
                return (float)wrap(angle[older]+f*(angle[newer]-angle[older]));
            }
            newer=older;
        }
        return (float)wrap(angle[newer]);
    }
}
