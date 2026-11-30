package com.horizon360.camera;

/** Smooth the optical axis in world space, avoiding Euler-angle singularities.
 * Independent, bounded pan/tilt translation; roll remains in HorizonTracker.
 * Inspired by virtual-camera paths in Gyroflow and adaptive 1 Euro filtering.
 */
final class MotionTracker {
    private static final int N=1024;
    private final long[] times=new long[N];
    private final float[] xs=new float[N],ys=new float[N];
    private int head,size;private long last;
    private double sx,sy,sz,px,py,pz,velocity;
    synchronized void reset(){head=size=0;last=0;velocity=0;}
    synchronized void add(long t,float[] r){
        if(t<=last)return;
        // Rear optical axis is -Z in Android device coordinates.
        double x=-r[2],y=-r[5],z=-r[8];
        if(last==0||t-last>250000000L){sx=px=x;sy=py=y;sz=pz=z;velocity=0;}
        else{
            double dt=(t-last)*1e-9;
            double v=Math.acos(Math.max(-1,Math.min(1,x*px+y*py+z*pz)))/dt;
            velocity+=(v-velocity)*(1-Math.exp(-dt/.035));
            double cutoff=.9+2.2*velocity;
            double a=1-Math.exp(-2*Math.PI*cutoff*dt);
            sx+=a*(x-sx);sy+=a*(y-sy);sz+=a*(z-sz);
            double norm=Math.sqrt(sx*sx+sy*sy+sz*sz);
            if(norm>1e-6){sx/=norm;sy/=norm;sz/=norm;}else{sx=x;sy=y;sz=z;}
            px=x;py=y;pz=z;
        }
        double forward=Math.max(.5,sx*x+sy*y+sz*z);
        double dx=(sx*r[0]+sy*r[3]+sz*r[6])/forward;
        double dy=(sx*r[1]+sy*r[4]+sz*r[7])/forward;
        double mag=Math.hypot(dx,dy),max=.045;
        if(mag>max){dx*=max/mag;dy*=max/mag;}
        times[head]=t;xs[head]=(float)dx;ys[head]=(float)dy;head=(head+1)%N;size=Math.min(N,size+1);last=t;
    }
    synchronized void at(long t,float[] out){
        if(size==0){out[0]=out[1]=0;return;}
        int n=(head-1+N)%N;
        for(int k=1;t<times[n]&&k<size;k++){int o=(head-1-k+N)%N;if(t>=times[o]){float f=(float)((t-times[o])/(double)(times[n]-times[o]));out[0]=xs[o]+f*(xs[n]-xs[o]);out[1]=ys[o]+f*(ys[n]-ys[o]);return;}n=o;}
        out[0]=xs[n];out[1]=ys[n];
    }
}
