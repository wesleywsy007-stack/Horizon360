package com.horizon360.camera;

/** Preserve a single clock mapping per camera stream. Legacy timestamps are
 * not guaranteed to share the IMU clock; unknown domains use a bounded
 * minimum-arrival offset estimate, not alternating frame by frame. */
final class FrameClock {
    private int mode;private long offset,lastRaw,lastMapped;
    void reset(){mode=0;offset=lastRaw=lastMapped=0;}
    long map(long raw,long arrival){
        if(raw<=0){return lastMapped=Math.max(lastMapped+1,arrival);}
        if(mode==0){long delta=arrival-raw;mode=Math.abs(delta)<500000000L?1:2;offset=mode==1?0:delta;}
        if(mode==2){long candidate=arrival-raw;long change=candidate-offset;if(change<0)offset+=Math.max(-1000000L,change);}
        long result=raw+offset;
        if(lastRaw>0&&raw<=lastRaw)result=lastMapped+1;
        lastRaw=raw;lastMapped=Math.max(lastMapped+1,result);return lastMapped;
    }
}
