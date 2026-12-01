package com.horizon360.camera;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Low resolution block matching on horizon-aligned frames. Rigid translation only.
 * Independent experimental mode; no mesh deformation or invented frames.
 */
final class VisualStabilizer {
 static final int W=128,H=72;
 private static final int N=W*H, RX=7, RY=5, R=4, MAX=12;
 private int[] prev=new int[N],curr=new int[N],pg=new int[N],cg=new int[N];
 private final double[] dx=new double[MAX],dy=new double[MAX],sx=new double[MAX],sy=new double[MAX];
 private boolean have;private long last;
 private double correctionX,correctionY,vx,vy;
 void reset(){have=false;last=0;correctionX=correctionY=vx=vy=0;}
 double x(){return correctionX;} double y(){return correctionY;}
 private static double clamp(double x,double lo,double hi){return Math.max(lo,Math.min(hi,x));}
 private static int grad(int[] a,int x,int y){int i=y*W+x;return Math.min(255,Math.abs(a[i+1]-a[i-1])+Math.abs(a[i+W]-a[i-W]));}
 private int cost(int cx,int cy,int ox,int oy){int c=0;for(int y=-R;y<=R;y+=2)for(int x=-R;x<=R;x+=2){int i=(cy+y)*W+cx+x;int j=i+oy*W+ox;c+=Math.abs(pg[i]-cg[j]);}return c;}
 private double refine(int minus,int center,int plus){double d=minus+plus-2.0*center;return d>1?clamp(.5*(minus-plus)/d,-.5,.5):0;}
 void update(ByteBuffer b,long t){
   for(int i=0;i<N;i++){int p=i*4;curr[i]=(77*(b.get(p)&255)+150*(b.get(p+1)&255)+29*(b.get(p+2)&255))>>8;}
   for(int y=1;y<H-1;y++)for(int x=1;x<W-1;x++)cg[y*W+x]=grad(curr,x,y);
   if(!have||t<=last||t-last>180000000L){correctionX=correctionY=vx=vy=0;have=true;swap(t);return;}
   double dt=clamp((t-last)*1e-9,.008,.1);int n=0;
   for(int row=0;row<3;row++)for(int col=0;col<4;col++){
     int bx=20+col*29,by=16+row*20,cx=bx,cy=by,maxTexture=0;
     for(int yy=-4;yy<=4;yy+=4)for(int xx=-4;xx<=4;xx+=4){int energy=0;for(int y=-R;y<=R;y+=2)for(int x=-R;x<=R;x+=2)energy+=pg[(by+yy+y)*W+bx+xx+x];if(energy>maxTexture){maxTexture=energy;cx=bx+xx;cy=by+yy;}}
     if(maxTexture<240)continue;
     int best=Integer.MAX_VALUE,bestX=0,bestY=0;
     for(int y=-RY;y<=RY;y++)for(int x=-RX;x<=RX;x++){int c=cost(cx,cy,x,y);if(c<best){best=c;bestX=x;bestY=y;}}
     if(Math.abs(bestX)==RX||Math.abs(bestY)==RY||best>maxTexture*.70)continue;
     int next=Integer.MAX_VALUE;for(int y=-RY;y<=RY;y++)for(int x=-RX;x<=RX;x++)if(Math.abs(x-bestX)>1||Math.abs(y-bestY)>1)next=Math.min(next,cost(cx,cy,x,y));
     if(next<best*1.10+8)continue;
     dx[n]=bestX+refine(cost(cx,cy,bestX-1,bestY),best,cost(cx,cy,bestX+1,bestY));
     dy[n]=bestY+refine(cost(cx,cy,bestX,bestY-1),best,cost(cx,cy,bestX,bestY+1));n++;
   }
   if(n>=4){System.arraycopy(dx,0,sx,0,n);System.arraycopy(dy,0,sy,0,n);Arrays.sort(sx,0,n);Arrays.sort(sy,0,n);double mx=sx[n/2],my=sy[n/2],ax=0,ay=0;int in=0;
     for(int i=0;i<n;i++)if(Math.hypot(dx[i]-mx,dy[i]-my)<1.6){ax+=dx[i];ay+=dy[i];in++;}
     if(in>=4&&in*2>=n){ax/=in;ay/=in;double a=1-Math.exp(-dt/.24);vx+=a*(ax/dt-vx);vy+=a*(ay/dt-vy);double tau=.34/(1+Math.hypot(vx,vy)/35);double decay=Math.exp(-dt/tau);
       correctionX=clamp((correctionX+ax)*decay,-8,8);correctionY=clamp((correctionY+ay)*decay,-5,5);
     }else coast(dt);
   }else coast(dt);
   swap(t);
 }
 private void coast(double dt){double a=Math.exp(-dt/.30);correctionX*=a;correctionY*=a;vx*=a;vy*=a;}
 private void swap(long t){int[] z=prev;prev=curr;curr=z;z=pg;pg=cg;cg=z;last=t;}
}
