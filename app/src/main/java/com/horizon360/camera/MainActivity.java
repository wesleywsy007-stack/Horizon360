package com.horizon360.camera;

import android.app.Activity;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.*;
import android.hardware.Camera;
import android.graphics.Matrix;
import android.media.*;
import android.net.Uri;
import android.opengl.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity implements SensorEventListener {
    private GLSurfaceView gl;
    private Engine engine;
    private SensorManager sensors;
    private TextView info, lockButton, modePhoto, modeVideo, record, gallery, clock;
    private boolean video=false, recording=false;
    private volatile boolean lock=true;
    private volatile int profile=0,outW=1280,outH=720,bitrate=8000000,timingMs=0;
    private volatile boolean zebra=false,guideOn=true;
    // Classic is the validated 0.3 behavior. Precision and Flow are opt-in algorithms.
    private volatile int stabMode=0;
    private static final String[] STAB={"Classic 0.3","Precision","Flow 3D • beta","Nativa EIS","Steady Zoom","Super Steady • beta"};
    private final MotionTracker motion=new MotionTracker();
    private HandlerThread sensorThread;
    private View guide;
    private MeterOverlay meter;
    private volatile boolean useCamera2=true;
    private volatile int sourceQuality=1;
    private volatile int rateMode=0, actualTarget=30, measuredFps=0, look=0;
    private volatile boolean cinema=false;
    private int savedStab=0,savedRate=0,savedQuality=1,savedW=1280,savedH=720,savedBitrate=8000000;
    private boolean savedLock=true,savedOptical=false;
    private float savedZoom=1;
    private TextView cinemaBtn,fpsBtn,lookBtn,superBtn;
    private static final String[] LOOKS={"Original","Cinema","Cinema 90s","Dia","Noite","Brilho","Calor","Frio","P&B","Teal & Orange"};
    private static final String[] RATES={"30 fps","60 fps","Slow ½×"};
    int targetRate(){return rateMode==0?30:60;}
    private volatile boolean optical=false, midpoint=false;
    private FrameLayout previewArea;
    private volatile int deviceQuarter=0;
    private volatile int orientationPolicy=0;
    private volatile float lensOffset=0;
    private volatile boolean reverseRoll=false;
    private android.content.SharedPreferences calibration;
    private volatile float requestedZoom=1f;
    private volatile String lensStatus="1×";
    private volatile int evMin=-6,evMax=6,evValue=0;
    private volatile float evStep=.333f;
    private final float[] zoomChoices={.6f,1f,3f,10f};
    private TextView[] lensButtons=new TextView[4];
    private final HorizonTracker tracker=new HorizonTracker();
    private final float[] rotationMatrix=new float[9];
    private int sensorType;
    private volatile Uri lastMedia,lastPhoto;
    private TextView studioBtn;
    private final java.util.concurrent.ExecutorService photoWriter=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicInteger pendingPhotos=new java.util.concurrent.atomic.AtomicInteger();
    private long began;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){if(recording){long s=(SystemClock.elapsedRealtime()-began)/1000;clock.setText(String.format(Locale.US,"%02d:%02d",s/60,s%60));handler.postDelayed(this,250);}}};
    int dp(float v){return (int)(getResources().getDisplayMetrics().density*v+.5f);}
    GradientDrawable shape(int color,int radius,int border){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(2),border);return d;}
    TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);return v;}
    void toast(String s){runOnUiThread(()->Toast.makeText(this,s,Toast.LENGTH_SHORT).show());}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);calibration=getSharedPreferences("lens_orientation",MODE_PRIVATE);loadCalibration();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xff0c0e11);getWindow().setNavigationBarColor(0xff0c0e11);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff050505);
        root.setPadding(dp(6),dp(12),dp(6),dp(18));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text("HORIZON  /  360",17,-1);title.setTypeface(null,Typeface.BOLD);
        top.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));
        lockButton=text("LOCK ON",12,0xff8ef0bb);lockButton.setBackground(shape(0xff20352d,18,0));
        top.addView(lockButton,new LinearLayout.LayoutParams(dp(100),dp(40)));lockButton.setOnLongClickListener(v->{horizonDialog();return true;}); TextView settings=text("⚙",22,-1);settings.setContentDescription("Configurações");top.addView(settings,new LinearLayout.LayoutParams(dp(42),dp(44)));settings.setOnClickListener(v->showSettings());
        lockButton.setOnClickListener(v->{if(recording){toast("Pare o vídeo para mudar o bloqueio");return;}if(cinema){toggleCinema();return;}if(stabMode==3||stabMode==4||stabMode==5){setStab(0);return;}lock=!lock;updateLock();layoutPreview();gl.requestRender();});
        root.addView(top);
        info=text("HD  •  16:9  •  CLASSIC",12,0xffa1a9b4);root.addView(info,new LinearLayout.LayoutParams(-1,dp(36)));
        FrameLayout area=new FrameLayout(this);previewArea=area;root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        gl=new GLSurfaceView(this);
        gl.setEGLContextClientVersion(2);
        gl.setEGLConfigChooser((egl,display)->{
            int[] attrs={0x3024,8,0x3023,8,0x3022,8,0x3040,4,0x3033,4,0x3142,1,0x3038};
            javax.microedition.khronos.egl.EGLConfig[] configs=new javax.microedition.khronos.egl.EGLConfig[1];int[] count=new int[1];
            if(!egl.eglChooseConfig(display,attrs,configs,1,count)||count[0]==0)throw new IllegalArgumentException("Recordable EGL configuration unavailable");
            return configs[0];
        });
        engine=new Engine();gl.setRenderer(engine);gl.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        int width=getResources().getDisplayMetrics().widthPixels-dp(12);
        FrameLayout.LayoutParams gp=new FrameLayout.LayoutParams(-1,width*9/16,Gravity.CENTER);area.addView(gl,gp);
        guide=new View(this);guide.setBackgroundColor(0x8894f0b9);
        FrameLayout.LayoutParams line=new FrameLayout.LayoutParams(dp(48),dp(1),Gravity.CENTER);area.addView(guide,line);
        clock=text("",14,0xffff6868);FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,dp(32),Gravity.TOP);area.addView(clock,cp);
        meter=new MeterOverlay();FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(-1,width*9/16,Gravity.CENTER);area.addView(meter,mp);area.addOnLayoutChangeListener((v,l,t0,r,bt,ol,ot,or,ob)->{if(r-l!=or-ol||bt-t0!=ob-ot)layoutPreview();});
        LinearLayout lensBar=new LinearLayout(this);lensBar.setGravity(Gravity.CENTER);
        for(int i=0;i<4;i++){final int index=i;TextView lens=text(new String[]{"0.6","1","3","10"}[i],15,i==1?0xffffd75d:-1);lens.setBackground(shape(i==1?0xff353535:0xff141414,22,0));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(52),dp(42));lp.setMargins(dp(4),0,dp(4),0);lensBar.addView(lens,lp);lensButtons[i]=lens;lens.setOnClickListener(v->{if(recording){toast("Pare o vídeo para mudar a lente");return;}if(cinema){toast("Cinema usa 1×. Desative Cinema para trocar de lente.");return;}if(!useCamera2){toast("Ative Camera2 para escolher lentes");return;}requestedZoom=zoomChoices[index];loadCalibration();gl.queueEvent(()->engine.switchLens());});}root.addView(lensBar,new LinearLayout.LayoutParams(-1,dp(50)));
        LinearLayout quick=new LinearLayout(this);quick.setGravity(Gravity.CENTER);
        cinemaBtn=text("CINEMA",12,-1);fpsBtn=text("30 FPS",12,-1);lookBtn=text("LOOK",12,-1);superBtn=text("SUPER",12,-1);
        for(TextView button:new TextView[]{cinemaBtn,superBtn,fpsBtn,lookBtn}){button.setBackground(shape(0xff222222,16,0));LinearLayout.LayoutParams qp=new LinearLayout.LayoutParams(0,dp(36),1);qp.setMargins(dp(4),0,dp(4),0);quick.addView(button,qp);}
        cinemaBtn.setOnClickListener(v->toggleCinema());superBtn.setOnClickListener(v->{if(recording){toast("Pare a gravação");return;}if(cinema)toggleCinema();setStab(stabMode==5?0:5);});fpsBtn.setOnClickListener(v->chooseRate());lookBtn.setOnClickListener(v->chooseLook());root.addView(quick,new LinearLayout.LayoutParams(-1,dp(42)));
        TextView hint=text("Toque para focar e medir a luz",12,0xffa1a9b4);root.addView(hint,new LinearLayout.LayoutParams(-1,dp(24)));
        LinearLayout modes=new LinearLayout(this);modes.setGravity(Gravity.CENTER);
        modePhoto=text("FOTO",14,0xff8ef0bb);modeVideo=text("VÍDEO",14,0xff9aa2ad);
        modes.addView(modePhoto,new LinearLayout.LayoutParams(dp(100),dp(44)));modes.addView(modeVideo,new LinearLayout.LayoutParams(dp(100),dp(44)));
        modePhoto.setOnClickListener(v->select(false));modeVideo.setOnClickListener(v->select(true));root.addView(modes); info.setOnClickListener(v->showSettings());
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);
        gallery=text("▣",25,-1);gallery.setContentDescription("Galeria");gallery.setBackground(shape(0xff252a32,14,0));gallery.setOnClickListener(v->openLast());
        controls.addView(gallery,new LinearLayout.LayoutParams(dp(68),dp(52)));
        FrameLayout center=new FrameLayout(this);controls.addView(center,new LinearLayout.LayoutParams(0,dp(94),1));
        record=text("",16,-1);record.setBackground(shape(-1,48,0xffdddddd));center.addView(record,new FrameLayout.LayoutParams(dp(76),dp(76),Gravity.CENTER));record.setContentDescription("Capturar");record.setOnClickListener(v->capture());
        studioBtn=text("STUDIO",12,-1);studioBtn.setContentDescription("Edição rápida e modelos");studioBtn.setBackground(shape(0xff252a32,14,0));controls.addView(studioBtn,new LinearLayout.LayoutParams(dp(68),dp(52)));studioBtn.setOnClickListener(v->openStudio());studioBtn.setOnLongClickListener(v->{shareAI();return true;});root.addView(controls);
        setContentView(root);sensors=(SensorManager)getSystemService(SENSOR_SERVICE);
        if(checkSelfPermission("android.permission.CAMERA")!=0)requestPermissions(new String[]{"android.permission.CAMERA"},1);
    }
    String calibrationKey(){return String.format(Locale.US,"lens_%s_%.1f",useCamera2?"c2":"legacy",requestedZoom);}
    void loadCalibration(){String key=calibrationKey();lensOffset=calibration.getFloat(key+"_angle",0);orientationPolicy=calibration.getInt(key+"_policy",0);reverseRoll=calibration.getBoolean(key+"_reverse",false);}
    void saveCalibration(){String key=calibrationKey();calibration.edit().putFloat(key+"_angle",lensOffset).putInt(key+"_policy",orientationPolicy).putBoolean(key+"_reverse",reverseRoll).apply();gl.requestRender();}
    void horizonDialog(){if(recording){toast("Pare o vídeo para calibrar");return;}new android.app.AlertDialog.Builder(this).setTitle("Calibrar lente "+requestedZoom+"×").setItems(new String[]{"Ajuste fino do horizonte","Girar 90°","Inverter 180°","Inverter sentido do giroscópio","Orientação da textura","Restaurar padrão"},(d,i)->{switch(i){case 0:android.widget.SeekBar bar=new android.widget.SeekBar(this);bar.setMax(360);bar.setProgress(Math.round(lensOffset)+180);float previous=lensOffset;bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(android.widget.SeekBar b,int progress,boolean user){lensOffset=progress-180;gl.requestRender();}public void onStartTrackingTouch(android.widget.SeekBar b){}public void onStopTrackingTouch(android.widget.SeekBar b){}});new android.app.AlertDialog.Builder(this).setTitle("Ajustar ângulo (−180° a +180°)").setView(bar).setPositiveButton("Salvar",(dd,j)->saveCalibration()).setNegativeButton("Cancelar",(dd,j)->{lensOffset=previous;gl.requestRender();}).setOnCancelListener(dd->{lensOffset=previous;gl.requestRender();}).show();break;case 1:lensOffset=(float)Math.toDegrees(HorizonTracker.wrap(Math.toRadians(lensOffset+90)));saveCalibration();break;case 2:lensOffset=(float)Math.toDegrees(HorizonTracker.wrap(Math.toRadians(lensOffset+180)));saveCalibration();break;case 3:reverseRoll=!reverseRoll;saveCalibration();break;case 4:choose("Referência da câmera",new String[]{"Auto • detectar rotação da textura","Sensor • como v0.3","Textura • já orientada"},orientationPolicy,n->{orientationPolicy=n;saveCalibration();});break;case 5:lensOffset=0;orientationPolicy=0;reverseRoll=false;saveCalibration();break;}}).setNegativeButton("Fechar",null).show();}
    void updateLens(String label,float zoom){runOnUiThread(()->{lensStatus=label;for(int i=0;i<lensButtons.length;i++){if(lensButtons[i]==null)continue;boolean selected=Math.abs(zoomChoices[i]-zoom)<.05f;lensButtons[i].setTextColor(selected?0xffffd75d:-1);lensButtons[i].setBackground(shape(selected?0xff353535:0xff141414,22,0));}refreshInfo();});}
    void updateEv(int min,int max,float step,int value){runOnUiThread(()->{evMin=min;evMax=max;evStep=step;evValue=value;meter.invalidate();});}
    class MeterOverlay extends View{
        final Paint p=new Paint(3);float fx,fy,downX,downY;boolean shown,drag;int initial;long visibleUntil;final Runnable hide=()->{if(SystemClock.uptimeMillis()>=visibleUntil){shown=false;invalidate();}};
        MeterOverlay(){super(MainActivity.this);setContentDescription("Toque para focar e medir exposição; arraste para ajustar EV");}
        void reveal(){shown=true;visibleUntil=SystemClock.uptimeMillis()+5000;removeCallbacks(hide);postDelayed(hide,5100);invalidate();}
        float barX(){return fx>getWidth()-dp(68)?fx-dp(50):fx+dp(50);}
        float barY(){return Math.max(dp(58),Math.min(getHeight()-dp(58),fy));}
        @Override protected void onDraw(Canvas c){super.onDraw(c);if(!shown)return;int yellow=0xffffd75d;p.setColor(yellow);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.5f));float s=dp(24);c.drawRoundRect(fx-s,fy-s,fx+s,fy+s,dp(5),dp(5),p);float bx=barX(),by=barY(),r=dp(43);p.setStrokeWidth(dp(2));c.drawLine(bx,by-r,bx,by+r,p);float frac=evMax==evMin?.5f:(evValue-evMin)/(float)(evMax-evMin);float ky=by+r-2*r*frac;p.setStyle(Paint.Style.FILL);c.drawCircle(bx,ky,dp(7),p);p.setTextSize(dp(11));p.setTextAlign(Paint.Align.CENTER);c.drawText(String.format(Locale.US,"%+.1f",evValue*evStep),bx,by-r-dp(7),p);}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){float x=e.getX(),y=e.getY();switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:downX=x;downY=y;initial=evValue;drag=shown&&Math.abs(x-barX())<dp(25)&&Math.abs(y-barY())<dp(62);return true;case MotionEvent.ACTION_MOVE:if(drag||Math.abs(y-downY)>dp(12)){if(!shown){fx=downX;fy=downY;final float u=fx/getWidth(),v=fy/getHeight();gl.queueEvent(()->engine.meter(u,v));initial=0;}drag=true;int n=Math.max(evMin,Math.min(evMax,initial+Math.round((downY-y)/dp(7))));if(n!=evValue){evValue=n;gl.queueEvent(()->engine.setEv(n));}reveal();}return true;case MotionEvent.ACTION_UP:if(!drag){fx=Math.max(dp(25),Math.min(getWidth()-dp(25),x));fy=Math.max(dp(25),Math.min(getHeight()-dp(25),y));evValue=0;final float u=x/getWidth(),v=y/getHeight();gl.queueEvent(()->engine.meter(u,v));reveal();performClick();}drag=false;return true;case MotionEvent.ACTION_CANCEL:drag=false;return true;}return true;}
        @Override public boolean performClick(){super.performClick();return true;}
    }
    void layoutPreview(){if(previewArea==null||meter==null||gl==null)return;int aw=previewArea.getWidth(),ah=previewArea.getHeight();if(aw<=0||ah<=0)return;float aspect=lock?16f/9f:9f/16f;int pw=Math.min(aw,Math.round(ah*aspect));int ph=Math.min(ah,Math.round(pw/aspect));FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)gl.getLayoutParams();if(lp.width!=pw||lp.height!=ph){gl.setLayoutParams(new FrameLayout.LayoutParams(pw,ph,Gravity.CENTER));meter.setLayoutParams(new FrameLayout.LayoutParams(pw,ph,Gravity.CENTER));meter.shown=false;meter.invalidate();}}
    void refreshQuick(){if(cinemaBtn==null)return;cinemaBtn.setTextColor(cinema?0xffffd75d:-1);superBtn.setTextColor(stabMode==5?0xffffd75d:-1);fpsBtn.setText(RATES[rateMode]);fpsBtn.setTextColor(rateMode==0?-1:0xffffd75d);lookBtn.setText(look==0?"LOOK":LOOKS[look]);lookBtn.setTextColor(look==0?-1:0xffffd75d);}
    void chooseRate(){if(recording){toast("Pare a gravação");return;}choose("Taxa de captura (conforme suporte)",new String[]{"30 fps • mais luz","60 fps • movimento fluido","Câmera lenta ½× • 60 → 30 fps"},rateMode,n->{rateMode=n;refreshQuick();gl.queueEvent(()->engine.switchLens());});}
    void chooseLook(){if(recording){toast("Pare a gravação");return;}choose("Looks • cor em tempo real",LOOKS,look,n->{look=n;refreshQuick();});}
    void toggleCinema(){if(recording){toast("Pare a gravação");return;}if(!cinema){savedStab=stabMode;savedLock=lock;savedRate=rateMode;savedQuality=sourceQuality;savedZoom=requestedZoom;savedOptical=optical;savedW=outW;savedH=outH;savedBitrate=bitrate;cinema=true;select(true);requestedZoom=1;loadCalibration();stabMode=3;lock=false;optical=true;rateMode=0;sourceQuality=1;outW=1920;outH=1080;bitrate=24000000;}else{cinema=false;requestedZoom=savedZoom;loadCalibration();stabMode=savedStab;lock=savedLock;rateMode=savedRate;sourceQuality=savedQuality;optical=savedOptical;outW=savedW;outH=savedH;bitrate=savedBitrate;}updateLock();layoutPreview();refreshInfo();refreshQuick();gl.queueEvent(()->engine.switchLens());}
    void updateLock(){lockButton.setText(cinema?"CINEMA":stabMode==3?"NATIVE EIS":stabMode==4?"STEADY":stabMode==5?"SUPER":lock?"LOCK ON":"LOCK OFF");lockButton.setTextColor(lock||stabMode==3?0xff8ef0bb:0xffffffff);}
    void setStab(int mode){if(cinema){toast("Desative Cinema para trocar o motor");return;}stabMode=mode;lock=mode!=3&&mode!=4;updateLock();layoutPreview();refreshInfo();refreshQuick();gl.queueEvent(()->engine.configureStabilization());gl.requestRender();}
    void refreshInfo(){info.setText((outW==3840?"4K":outW==1920?"FHD":"HD")+"  •  "+lensStatus+"  •  "+(cinema?"Cinema":STAB[stabMode])+"  •  "+new String[]{"CLEAN","FLAT","LOG SIM"}[profile]);}
    void choose(String title,String[] labels,int current,java.util.function.IntConsumer action){new android.app.AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(labels,current,(d,i)->{d.dismiss();action.accept(i);refreshInfo();gl.requestRender();}).setNegativeButton("Cancelar",null).show();}
    void showSettings(){
        if(recording){toast("Pare a gravação para alterar configurações");return;}
        String[] menu={"Perfil: "+new String[]{"Clean","Flat","Log simulado"}[profile],"Resolução: "+(outW==3840?"4K":outW==1920?"Full HD":"HD"),"Bitrate: "+(bitrate/1000000)+" Mbps","Estabilização: "+STAB[stabMode],"Sincronia sensor: "+timingMs+" ms","Zebra: "+(zebra?"Ligada":"Desligada"),"Guia de horizonte: "+(guideOn?"Ligado":"Desligado"),"Exposição (toque na imagem)","Balanço de branco","Foco","Zoom disponível","Alternar lanterna","Bloquear/desbloquear exposição","Bloquear/desbloquear balanço de branco","Abrir câmera nativa","Captura de origem: "+new String[]{"HD","Full HD","4K (se disponível)"}[sourceQuality],"API: "+(useCamera2?"Camera2":"Compatibilidade v0.5"),"OIS óptica: "+(optical?"Ligada":"Desligada"),"Sincronia de exposição: "+(midpoint?"Centro do quadro":"Clássica"),"Calibrar orientação / horizonte"};
        new android.app.AlertDialog.Builder(this).setTitle("Horizon Studio • Configurações").setItems(menu,(d,i)->{
            switch(i){
                case 0: choose("Perfil SDR 8-bit (LOG simulado não é RAW)",new String[]{"Clean • sem filtro adicional","Flat • contraste suave","Log simulado • curva logarítmica"},profile,n->profile=n);break;
                case 1: choose("Resolução do vídeo",new String[]{"HD 1280 × 720","Full HD 1920 × 1080","4K 3840 × 2160 • experimental"},outW==3840?2:outW==1920?1:0,n->{outW=new int[]{1280,1920,3840}[n];outH=new int[]{720,1080,2160}[n];if(n==2){bitrate=Math.max(24000000,bitrate);toast("4K de saída não aumenta a resolução da origem");}});break;
                case 2: choose("Bitrate alvo",new String[]{"8 Mbps","16 Mbps","24 Mbps"},bitrate==8000000?0:bitrate==16000000?1:2,n->bitrate=new int[]{8000000,16000000,24000000}[n]);break;
                case 3: choose("Motor de estabilização",new String[]{"Classic 0.3 • referência","Precision • filtro sem atraso","Flow 3D • roll + pan/tilt (beta)","Nativa EIS • sem lock 360°","Steady Zoom • pequenos movimentos","Super Steady • horizonte + movimento visual (beta)"},stabMode,n->setStab(n));break;
                case 4: if(stabMode==0){toast("Classic usa a sincronia original da v0.3");break;}choose("Ajuste fino de sincronia",new String[]{"−20 ms","−10 ms","0 ms","+10 ms","+20 ms"},(timingMs+20)/10,n->timingMs=n*10-20);break;
                case 5: zebra=!zebra;gl.requestRender();break;
                case 6: guideOn=!guideOn;guide.setVisibility(guideOn?View.VISIBLE:View.INVISIBLE);break;
                case 7: toast("Toque na imagem e arraste o controle amarelo");break;
                case 15: choose("Resolução de origem (não é a saída)",new String[]{"HD","Full HD","4K • experimental"},sourceQuality,n->{sourceQuality=n;gl.queueEvent(()->engine.switchLens());});break;
                case 16: choose("API da câmera",new String[]{"Camera2 • múltiplas lentes","Compatibilidade v0.5"},useCamera2?0:1,n->{useCamera2=n==0;loadCalibration();gl.queueEvent(()->engine.switchLens());});break;
                case 17: optical=!optical;gl.queueEvent(()->engine.configureStabilization());break;
                case 18: midpoint=!midpoint;break;
                case 19: horizonDialog();break;
                case 14: try{startActivity(new Intent(video?MediaStore.INTENT_ACTION_VIDEO_CAMERA:MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));}catch(Exception e){toast("Câmera nativa indisponível");}break;
                default: gl.queueEvent(()->engine.nativeControl(i));break;
            }
        }).setNegativeButton("Fechar",null).show();
    }
    void select(boolean v){if(recording)return;if(cinema&&!v){toast("Desative Cinema para fotografar");return;}video=v;modePhoto.setTextColor(v?0xff9aa2ad:0xff8ef0bb);modeVideo.setTextColor(v?0xff8ef0bb:0xff9aa2ad);record.setBackground(shape(v?0xfff14949:0xffffffff,48,0xff7b838c));}
    void capture(){if(checkSelfPermission("android.permission.CAMERA")!=0){requestPermissions(new String[]{"android.permission.CAMERA"},1);return;}if(!video){if(pendingPhotos.get()>=3){toast("Salvando fotos anteriores");return;}gl.queueEvent(()->{engine.photo=true;});gl.requestRender();return;}if(recording){recording=false;handler.removeCallbacks(tick);clock.setText("");record.setText("");gl.queueEvent(()->engine.stopVideo());}else{recording=true;began=SystemClock.elapsedRealtime();record.setText("■");handler.post(tick);gl.queueEvent(()->engine.startVideo());}gl.requestRender();}
    void resetRecord(String error){runOnUiThread(()->{recording=false;handler.removeCallbacks(tick);clock.setText("");record.setText("");if(error!=null)toast(error);});}
    void openStudio(){if(recording){toast("Pare a gravação");return;}Intent i=new Intent(this,StudioActivity.class);if(lastPhoto!=null)i.setData(lastPhoto);startActivity(i);}
    void openLast(){try{Intent i=new Intent(Intent.ACTION_VIEW);if(lastMedia!=null){i.setDataAndType(lastMedia,getContentResolver().getType(lastMedia));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);}else{i.setData(MediaStore.Images.Media.EXTERNAL_CONTENT_URI);}startActivity(i);}catch(Exception e){toast("Abra a galeria do aparelho.");}}
    void shareAI(){String p="Realize um pós-processamento profissional com cores naturais, redução de ruído, nitidez e luz equilibrada. Preserve identidade, objetos e geometria.";if(lastMedia!=null&&"image/jpeg".equals(getContentResolver().getType(lastMedia))){Intent i=new Intent(Intent.ACTION_SEND);i.setType("image/jpeg");i.putExtra(Intent.EXTRA_STREAM,lastMedia);i.putExtra(Intent.EXTRA_TEXT,p);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Enviar foto para edição"));}else{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Horizon AI",p));toast("Instruções copiadas; capture uma foto para compartilhar.");}}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(g.length>0&&g[0]==0){gl.queueEvent(()->engine.openCamera());gl.requestRender();}}
    @Override protected void onResume(){super.onResume();if(studioBtn!=null){boolean auto=StudioActivity.Model.load(this).auto;studioBtn.setText(auto?"STUDIO • ON":"STUDIO");studioBtn.setTextColor(auto?0xffffd75d:-1);}gl.onResume();tracker.reset();motion.reset();sensorThread=new HandlerThread("Horizon-IMU",android.os.Process.THREAD_PRIORITY_DISPLAY);sensorThread.start();Sensor s=sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);if(s==null)s=sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);if(s==null)s=sensors.getDefaultSensor(Sensor.TYPE_GRAVITY);if(s==null)s=sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);if(s!=null){sensorType=s.getType();sensors.registerListener(this,s,SensorManager.SENSOR_DELAY_FASTEST,new Handler(sensorThread.getLooper()));}gl.queueEvent(()->engine.openCamera());}
    @Override protected void onPause(){sensors.unregisterListener(this);if(sensorThread!=null){sensorThread.quitSafely();sensorThread=null;}handler.removeCallbacks(tick);CountDownLatch done=new CountDownLatch(1);gl.queueEvent(()->{try{engine.release();}finally{done.countDown();}});try{done.await(2200,TimeUnit.MILLISECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}gl.onPause();resetRecord(null);super.onPause();}
    @Override public void onSensorChanged(SensorEvent e){float x,y;if(sensorType==Sensor.TYPE_GAME_ROTATION_VECTOR||sensorType==Sensor.TYPE_ROTATION_VECTOR){SensorManager.getRotationMatrixFromVector(rotationMatrix,e.values);x=rotationMatrix[6];y=rotationMatrix[7];if(stabMode==2||stabMode==4)motion.add(e.timestamp,rotationMatrix);}else{x=e.values[0]/SensorManager.GRAVITY_EARTH;y=e.values[1]/SensorManager.GRAVITY_EARTH;}tracker.add(e.timestamp,x,y,sensorType==Sensor.TYPE_GRAVITY||sensorType==Sensor.TYPE_ACCELEROMETER);if(Math.hypot(x,y)>.45){double roll=Math.atan2(x,y);double delta=HorizonTracker.wrap(roll-deviceQuarter*Math.PI/2);if(Math.abs(delta)>Math.toRadians(55))deviceQuarter=(int)Math.round(roll/(Math.PI/2));}}
    @Override public void onAccuracyChanged(Sensor s,int a){}
    Uri saveFile(File file,String mime,boolean movie)throws IOException{ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.DISPLAY_NAME,"Horizon_"+System.currentTimeMillis()+(movie?".mp4":".jpg"));cv.put(MediaStore.MediaColumns.MIME_TYPE,mime);cv.put(MediaStore.MediaColumns.RELATIVE_PATH,(movie?Environment.DIRECTORY_MOVIES:Environment.DIRECTORY_PICTURES)+"/Horizon360");cv.put(MediaStore.MediaColumns.IS_PENDING,1);Uri uri=getContentResolver().insert(movie?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv);if(uri==null)throw new IOException("MediaStore indisponível");try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Arquivo indisponível");byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}catch(IOException e){getContentResolver().delete(uri,null,null);throw e;}cv.clear();cv.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(uri,cv,null,null);return uri;}
    class Engine implements GLSurfaceView.Renderer{
        Camera cam; Camera2Source modern; SurfaceTexture texture;int tex,program,w,h,sourceW=1280,sourceH=720,orientation=90;boolean ready,photo,hasFrame;AtomicBoolean fresh=new AtomicBoolean();float[] transform=new float[16];
        FloatBuffer quad=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        Encoder enc; long lastFrameNs, frameTimeNs; float frameRoll; volatile long arrivalNs;
        final FrameClock frameClock=new FrameClock();
        float focalX=900,focalY=900;final float[] shift=new float[2];final float[] motionXY=new float[2];
        long fpsStart=0;int fpsCount=0;
        final VisualStabilizer visual=new VisualStabilizer();
        final ByteBuffer analysisPixels=ByteBuffer.allocateDirect(VisualStabilizer.W*VisualStabilizer.H*4).order(ByteOrder.nativeOrder());
        int analysisFbo,analysisTex;boolean analyzing,analysisFailed;
        void initAnalysis(){if(analysisFbo!=0||analysisFailed)return;int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);analysisTex=ids[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,analysisTex);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,VisualStabilizer.W,VisualStabilizer.H,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);
            GLES20.glGenFramebuffers(1,ids,0);analysisFbo=ids[0];GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,analysisFbo);GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,analysisTex,0);if(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)!=GLES20.GL_FRAMEBUFFER_COMPLETE)analysisFailed=true;GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);}
        void visualFrame(){initAnalysis();if(analysisFailed||analysisFbo==0)return;
            analyzing=true;try{GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,analysisFbo);float angle=previewAngle();draw(VisualStabilizer.W,VisualStabilizer.H,false,angle);
                analysisPixels.position(0);GLES20.glReadPixels(0,0,VisualStabilizer.W,VisualStabilizer.H,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,analysisPixels);
                visual.update(analysisPixels,frameTimeNs);
                float aspect=VisualStabilizer.W/(float)VisualStabilizer.H,scale=geometryScale(aspect,angle);
                double x=visual.x()/VisualStabilizer.W*aspect*scale,y=visual.y()/VisualStabilizer.H*scale;
                double co=Math.cos(angle),si=Math.sin(angle);shift[0]=(float)((co*x-si*y)/effectiveW());shift[1]=(float)((si*x+co*y)/effectiveH());
            }finally{analyzing=false;GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);}}
        
        final String VS="attribute vec2 pos; varying vec2 uv; void main(){gl_Position=vec4(pos,0.,1.);uv=pos*.5+.5;}";
        final String FS="#extension GL_OES_EGL_image_external : require\nprecision highp float; varying vec2 uv; uniform samplerExternalOES tex; uniform mat4 st; uniform vec2 src; uniform float aspect; uniform float angle; uniform float scale; uniform vec2 shift; uniform int profile; uniform int look; uniform int zebra; void main(){vec2 p=(uv-.5)*vec2(aspect,1.);float c=cos(angle),s=sin(angle);vec2 q=vec2(c*p.x-s*p.y,s*p.x+c*p.y)*scale/src+.5+shift;vec4 pixel=texture2D(tex,(st*vec4(q,0.,1.)).xy);vec3 rgb=pixel.rgb;float l=dot(rgb,vec3(.2126,.7152,.0722));if(profile==1){rgb=mix(vec3(l),rgb,.82);rgb=rgb*.82+.09;}else if(profile==2){vec3 lin=pow(clamp(rgb,0.,1.),vec3(2.2));rgb=log(vec3(1.)+lin*9.)/log(10.);rgb=mix(vec3(dot(rgb,vec3(.2126,.7152,.0722))),rgb,.84)*.86+.07;}if(look>0){float L=dot(rgb,vec3(.2126,.7152,.0722));float sh=1.-smoothstep(.05,.65,L);float hi=smoothstep(.35,1.,L); if(look==1){rgb=mix(vec3(L),rgb,.83);rgb=(rgb-.5)*1.12+.5+sh*vec3(-.022,.013,.035)+hi*vec3(.045,.012,-.023);} else if(look==2){rgb=mix(vec3(L),rgb,.74);rgb=pow(clamp(rgb,0.,1.),vec3(.93))* .86+.065+vec3(.032,.012,-.025);} else if(look==3){rgb=mix(vec3(L),rgb,1.13);rgb=rgb*1.04+vec3(.013,.009,0.);} else if(look==4){rgb=mix(vec3(L),rgb,.78);rgb=pow(clamp(rgb,0.,1.),vec3(.87))+sh*vec3(-.022,.008,.045);} else if(look==5){rgb=pow(clamp(rgb,0.,1.),vec3(.80));} else if(look==6){rgb=rgb*vec3(1.09,1.025,.89)+vec3(.012,0.,0.);} else if(look==7){rgb=rgb*vec3(.90,1.015,1.10);} else if(look==8){rgb=vec3(pow(clamp(L,0.,1.),.95));} else if(look==9){rgb=mix(vec3(L),rgb,.9);rgb+=sh*vec3(-.045,.032,.06)+hi*vec3(.055,.012,-.05);} rgb=clamp(rgb,0.,1.);} if(zebra==1 && max(max(pixel.r,pixel.g),pixel.b)>.95 && mod(gl_FragCoord.x+gl_FragCoord.y,12.)<5.)rgb=mix(rgb,vec3(1.,.8,.1),.8);gl_FragColor=vec4(rgb,1.);}";
        int shader(int type,String code){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,code);GLES20.glCompileShader(s);int[] ok=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);if(ok[0]==0)throw new IllegalStateException(GLES20.glGetShaderInfoLog(s));return s;}
        @Override public void onSurfaceCreated(javax.microedition.khronos.opengles.GL10 unused,javax.microedition.khronos.egl.EGLConfig config){ready=false;hasFrame=false;fresh.set(false);analysisFbo=analysisTex=0;analysisFailed=false;visual.reset();frameClock.reset();shift[0]=shift[1]=0;quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).position(0);int[] t=new int[1];GLES20.glGenTextures(1,t,0);tex=t[0];GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,tex);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);program=GLES20.glCreateProgram();GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,VS));GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,FS));GLES20.glLinkProgram(program);texture=new SurfaceTexture(tex);texture.setOnFrameAvailableListener(t2->{arrivalNs=SystemClock.elapsedRealtimeNanos();fresh.set(true);gl.requestRender();});ready=true;openCamera();}
        @Override public void onSurfaceChanged(javax.microedition.khronos.opengles.GL10 u,int width,int height){w=width;h=height;}
        void openCamera(){if(cam!=null||modern!=null||!ready||texture==null||checkSelfPermission("android.permission.CAMERA")!=0)return;
            measuredFps=0;actualTarget=30;if(useCamera2){modern=new Camera2Source(MainActivity.this,gl,texture,new Camera2Source.Listener(){
                public void configured(int sw,int sh,int rotation,float fx,float fy,String label,float zoom){sourceW=sw;sourceH=sh;orientation=rotation;focalX=fx;focalY=fy;frameClock.reset();fpsStart=0;fpsCount=0;updateLens(label+" "+sw+"×"+sh,zoom);}
                public void ev(int lo,int hi,float step,int value){updateEv(lo,hi,step,value);}
                public void rate(int fps){actualTarget=fps; if(targetRate()>fps)toast("60 fps indisponível nesta lente/resolução; captura a "+fps+" fps");}
                public void stability(String status){if(cinema)toast("Cinema: "+status);}
                public void failed(String message){if(modern==null)return;modern.close();modern=null;useCamera2=false;runOnUiThread(()->loadCalibration());toast(message+" • modo compatibilidade");openCamera();}
            });modern.open(requestedZoom,sourceQuality,stabMode==3,stabMode!=5&&optical,targetRate(),cinema);return;}
            try{int id=0;Camera.CameraInfo ci=new Camera.CameraInfo();for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,ci);if(ci.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}}Camera.getCameraInfo(id,ci);orientation=ci.orientation;cam=Camera.open(id);Camera.Parameters p=cam.getParameters();Camera.Size best=p.getPreviewSize();double score=1e9;for(Camera.Size s:p.getSupportedPreviewSizes()){double a=Math.abs(s.width/(double)s.height-16.0/9)*2000+Math.abs(s.width-1920);if(a<score){score=a;best=s;}}sourceW=best.width;sourceH=best.height;p.setPreviewSize(sourceW,sourceH);try{int[] bestFps=null;long scoreFps=Long.MAX_VALUE;for(int[] fps:p.getSupportedPreviewFpsRange()){long cost=Math.abs(fps[0]-30000L)+Math.abs(fps[1]-30000L)*3;if(cost<scoreFps){bestFps=fps;scoreFps=cost;}}if(bestFps!=null)p.setPreviewFpsRange(bestFps[0],bestFps[1]);if(p.isVideoStabilizationSupported())p.setVideoStabilization(stabMode==3);}catch(Exception ignored){}if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);cam.setParameters(p);try{focalX=(float)(sourceW/(2*Math.tan(Math.toRadians(p.getHorizontalViewAngle()/2))));focalY=(float)(sourceH/(2*Math.tan(Math.toRadians(p.getVerticalViewAngle()/2))));if(!Float.isFinite(focalX)||focalX<=0)focalX=sourceW*.6f;if(!Float.isFinite(focalY)||focalY<=0)focalY=sourceH*.8f;}catch(Exception ignored){}frameClock.reset();fpsStart=0;fpsCount=0;cam.setDisplayOrientation(0);texture.setDefaultBufferSize(sourceW,sourceH);cam.setPreviewTexture(texture);cam.startPreview();actualTarget=30;if(targetRate()==60)toast("60 fps requer Camera2");updateLens("Compat. 1×",1f);updateEv(p.getMinExposureCompensation(),p.getMaxExposureCompensation(),p.getExposureCompensationStep(),p.getExposureCompensation());}catch(Exception e){if(cam!=null){cam.release();cam=null;}toast("Câmera: "+e.getMessage());}}
        void configureStabilization(){shift[0]=shift[1]=0;visual.reset();if(modern!=null){modern.stabilize(stabMode==3,stabMode!=5&&optical);return;}if(cam==null)return;try{Camera.Parameters p=cam.getParameters();if(p.isVideoStabilizationSupported()){p.setVideoStabilization(stabMode==3);cam.setParameters(p);}else if(stabMode==3){toast("EIS nativa não exposta pela câmera");runOnUiThread(()->setStab(0));}}catch(Exception e){toast("Não foi possível alterar EIS");if(stabMode==3)runOnUiThread(()->setStab(0));}}
        void applyNative(java.util.function.Consumer<Camera.Parameters> edit){if(cam==null){toast("Câmera indisponível");return;}try{Camera.Parameters p=cam.getParameters();edit.accept(p);cam.setParameters(p);}catch(Exception e){toast("Controle não suportado: "+e.getMessage());}}
        void nativeControl(int kind){if(modern!=null){modern.control(kind);return;}if(cam==null){toast("Câmera indisponível");return;}try{Camera.Parameters p=cam.getParameters();
            if(kind==7){int lo=p.getMinExposureCompensation(),hi=p.getMaxExposureCompensation(),cur=p.getExposureCompensation();float step=p.getExposureCompensationStep();if(lo==hi){toast("Exposição indisponível");return;}String[] labels=new String[hi-lo+1];for(int i=lo;i<=hi;i++)labels[i-lo]=String.format(Locale.US,"%+.1f EV",i*step);runOnUiThread(()->choose("Compensação de exposição",labels,cur-lo,n->gl.queueEvent(()->applyNative(q->q.setExposureCompensation(n+lo)))));}
            else if(kind==8||kind==9){List<String> l=kind==8?p.getSupportedWhiteBalance():p.getSupportedFocusModes();if(l==null||l.isEmpty()){toast("Controle indisponível");return;}String[] opts=l.toArray(new String[0]);int cur=l.indexOf(kind==8?p.getWhiteBalance():p.getFocusMode());runOnUiThread(()->choose(kind==8?"Balanço de branco":"Foco",opts,cur,n->gl.queueEvent(()->applyNative(q->{if(kind==8)q.setWhiteBalance(opts[n]);else q.setFocusMode(opts[n]);}))));}
            else if(kind==10){if(!p.isZoomSupported()){toast("Zoom indisponível");return;}int max=p.getMaxZoom();int[] vals={0,max/4,max/2,max*3/4,max};List<Integer> ratios=p.getZoomRatios();String[] labels=new String[5];for(int j=0;j<5;j++)labels[j]=String.format(Locale.US,"%.1fx",ratios.get(vals[j])/100.0);runOnUiThread(()->choose("Zoom (pode ser digital)",labels,-1,n->gl.queueEvent(()->applyNative(q->q.setZoom(vals[n])))));}
            else if(kind==11){List<String> l=p.getSupportedFlashModes();if(l==null||!l.contains(Camera.Parameters.FLASH_MODE_TORCH)){toast("Lanterna indisponível");return;}p.setFlashMode(Camera.Parameters.FLASH_MODE_TORCH.equals(p.getFlashMode())?Camera.Parameters.FLASH_MODE_OFF:Camera.Parameters.FLASH_MODE_TORCH);cam.setParameters(p);toast("Lanterna alterada");}
            else if(kind==12){if(!p.isAutoExposureLockSupported()){toast("Bloqueio AE indisponível");return;}p.setAutoExposureLock(!p.getAutoExposureLock());cam.setParameters(p);toast("Bloqueio AE: "+p.getAutoExposureLock());}
            else if(kind==13){if(!p.isAutoWhiteBalanceLockSupported()){toast("Bloqueio AWB indisponível");return;}p.setAutoWhiteBalanceLock(!p.getAutoWhiteBalanceLock());cam.setParameters(p);toast("Bloqueio AWB: "+p.getAutoWhiteBalanceLock());}
        }catch(Exception e){toast("Controle indisponível");}}
        void switchLens(){if(!ready)return;visual.reset();shift[0]=shift[1]=0;if(modern!=null){modern.close();modern=null;}if(cam!=null){cam.release();cam=null;}hasFrame=false;fresh.set(false);openCamera();}
        float effectiveW(){if((stabMode==0||stabMode==5)&&!textureQuarterTurn())return sourceW;double x=Math.hypot(transform[0]*sourceW,transform[1]*sourceH);return x>1?(float)x:sourceW;}
        float effectiveH(){if((stabMode==0||stabMode==5)&&!textureQuarterTurn())return sourceH;double y=Math.hypot(transform[4]*sourceW,transform[5]*sourceH);return y>1?(float)y:sourceH;}
        float geometryScale(float a,float angle){float co=(float)Math.abs(Math.cos(angle)),si=(float)Math.abs(Math.sin(angle));float sw=effectiveW(),sh=effectiveH();float scale=lock?(float)(Math.min(sw,sh)/Math.sqrt(a*a+1))*.99f:Math.min(sw/(a*co+si),sh/(a*si+co))*.98f;if((lock&&stabMode==2)||stabMode==4)scale*=.88f;if(lock&&stabMode==5)scale*=.78f;return scale;}
        void setEv(int n){if(modern!=null)modern.setEv(n);else if(cam!=null)applyNative(p->p.setExposureCompensation(Math.max(p.getMinExposureCompensation(),Math.min(p.getMaxExposureCompensation(),n))));}
        void meter(float u,float v){if(!hasFrame||w==0||h==0)return;float a=w/(float)h,ang=previewAngle(),sc=geometryScale(a,ang);double co=Math.cos(ang),si=Math.sin(ang);float x=(u-.5f)*a,y=.5f-v;
            float qx=(float)((co*x-si*y)*sc/effectiveW()+.5),qy=(float)((si*x+co*y)*sc/effectiveH()+.5);
            if((lock&&(stabMode==2||stabMode==5))||stabMode==4){qx+=shift[0];qy+=shift[1];}
            float tx=transform[0]*qx+transform[4]*qy+transform[12],ty=transform[1]*qx+transform[5]*qy+transform[13];
            tx=Math.max(0,Math.min(1,tx));ty=Math.max(0,Math.min(1,ty));
            if(modern!=null){modern.meter(tx,ty);return;}
            if(cam!=null)try{Camera.Parameters p=cam.getParameters();int cx=(int)(tx*2000-1000),cy=(int)(ty*2000-1000);android.graphics.Rect rect=new android.graphics.Rect(Math.max(-1000,cx-130),Math.max(-1000,cy-130),Math.min(1000,cx+130),Math.min(1000,cy+130));List<Camera.Area> areas=Collections.singletonList(new Camera.Area(rect,1000));if(p.getMaxNumMeteringAreas()>0)p.setMeteringAreas(areas);if(p.getMaxNumFocusAreas()>0)p.setFocusAreas(areas);if(p.isAutoExposureLockSupported())p.setAutoExposureLock(false);p.setExposureCompensation(0);cam.setParameters(p);focus();updateEv(p.getMinExposureCompensation(),p.getMaxExposureCompensation(),p.getExposureCompensationStep(),0);}catch(Exception e){focus();}}
        void focus(){if(cam!=null)try{cam.autoFocus((success,c)->{});}catch(Exception ignored){}}
        void draw(int width,int height){draw(width,height,true);}
        boolean textureQuarterTurn(){return Math.abs(transform[1])>Math.abs(transform[0])&&Math.abs(transform[4])>Math.abs(transform[5]);}
        float baseAngle(){int base=orientation;if(modern!=null&&(orientationPolicy==2||(orientationPolicy==0&&textureQuarterTurn())))base=0;return (float)Math.toRadians(base+lensOffset);}
        float previewAngle(){return baseAngle()-(lock?(reverseRoll?-frameRoll:frameRoll):0);}
        void draw(int width,int height,boolean monitor){draw(width,height,monitor,previewAngle());}
        void draw(int width,int height,boolean monitor,float angle){GLES20.glViewport(0,0,width,height);GLES20.glClearColor(0,0,0,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);if(!hasFrame)return;float a=width/(float)height;float scale=geometryScale(a,angle);GLES20.glUseProgram(program);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,tex);GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"tex"),0);GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"st"),1,false,transform,0);GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"src"),effectiveW(),effectiveH());GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"aspect"),a);GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"angle"),angle);GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"scale"),scale);GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"shift"),(!analyzing&&((lock&&(stabMode==2||stabMode==5))||stabMode==4))?shift[0]:0,(!analyzing&&((lock&&(stabMode==2||stabMode==5))||stabMode==4))?shift[1]:0);GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"profile"),analyzing?0:profile);GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"look"),analyzing?0:look);GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"zebra"),monitor&&zebra?1:0);int pos=GLES20.glGetAttribLocation(program,"pos");quad.position(0);GLES20.glVertexAttribPointer(pos,2,GLES20.GL_FLOAT,false,0,quad);GLES20.glEnableVertexAttribArray(pos);GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisableVertexAttribArray(pos);}
        @Override public void onDrawFrame(javax.microedition.khronos.opengles.GL10 u){boolean updated=fresh.getAndSet(false);if(updated&&texture!=null){try{texture.updateTexImage();texture.getTransformMatrix(transform);long ts=texture.getTimestamp();long arrival=arrivalNs>0?arrivalNs:SystemClock.elapsedRealtimeNanos();long legacy=ts>0&&Math.abs(ts-arrival)<500000000L?ts:arrival;
            long synced=frameClock.map(ts,arrival);frameTimeNs=(stabMode==0||stabMode==5)?legacy:synced;
            long sample=frameTimeNs+timingMs*1000000L;
            if(stabMode!=0&&modern!=null&&midpoint){sample+=modern.exposureCenterOffset(ts);}
            
            frameRoll=(stabMode==0||stabMode==5)?tracker.at(frameTimeNs):tracker.precisionAt(sample);
            if((stabMode==2&&lock)||stabMode==4){motion.at(sample,motionXY);double a=Math.toRadians(orientation),cos=Math.cos(a),sin=Math.sin(a);
                double dx=cos*motionXY[0]-sin*motionXY[1],dy=sin*motionXY[0]+cos*motionXY[1];
                double px=dx*focalX,py=dy*focalY;double mag=Math.hypot(px,py),limit=.045*Math.min(sourceW,sourceH);
                double factor=mag>limit?limit/mag:1;shift[0]=(float)(px*factor/sourceW);shift[1]=(float)(py*factor/sourceH);
            }else{shift[0]=shift[1]=0;}
            if(fpsStart==0)fpsStart=arrival;fpsCount++;if(arrival-fpsStart>=2000000000L){final int actual=Math.round(fpsCount*1000000000f/(arrival-fpsStart));measuredFps=actual;fpsStart=arrival;fpsCount=0;runOnUiThread(()->info.setText((outW==3840?"4K":outW==1920?"FHD":"HD")+"  •  "+lensStatus+"  •  "+(cinema?"Cinema":STAB[stabMode])+"  •  "+actual+" fps"));}
            hasFrame=true;if(stabMode==5&&lock)visualFrame();}catch(Exception ignored){}}if(w<=0||h<=0)return;draw(w,h);if(photo){photo=false;if(hasFrame){savePhoto();draw(w,h); }else toast("Aguarde a imagem da câmera.");}if(enc!=null&&updated&&hasFrame){long now=frameTimeNs;if(now>lastFrameNs){try{enc.frame(now);lastFrameNs=now;}catch(Exception e){stopVideo();resetRecord("Falha de gravação: "+e.getMessage());}}}}
        void savePhoto(){if(pendingPhotos.get()>=3)return;int pw=0,ph=0,fbo=0,col=0;Bitmap raw=null;
            try{float a=w/(float)h;int max=Math.min(1920,Math.max(sourceW,sourceH));pw=a>=1?max:Math.round(max*a);ph=a>=1?Math.round(max/a):max;pw=Math.max(2,pw);ph=Math.max(2,ph);
                int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);col=ids[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,col);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,pw,ph,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);
                GLES20.glGenFramebuffers(1,ids,0);fbo=ids[0];GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fbo);GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,col,0);if(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)!=GLES20.GL_FRAMEBUFFER_COMPLETE)throw new IOException("Framebuffer de foto indisponível");
                draw(pw,ph,false);ByteBuffer pixels=ByteBuffer.allocateDirect(pw*ph*4).order(ByteOrder.nativeOrder());GLES20.glReadPixels(0,0,pw,ph,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,pixels);pixels.position(0);raw=Bitmap.createBitmap(pw,ph,Bitmap.Config.ARGB_8888);raw.copyPixelsFromBuffer(pixels);
                Matrix matrix=new Matrix();matrix.preScale(1,-1);if(!lock)matrix.postRotate(-90f*deviceQuarter);Bitmap image=Bitmap.createBitmap(raw,0,0,pw,ph,matrix,false);if(raw!=image)raw.recycle();raw=null;
                final StudioActivity.Model model=StudioActivity.Model.load(MainActivity.this);pendingPhotos.incrementAndGet();
                photoWriter.execute(()->{File f=null;try{f=File.createTempFile("photo",".jpg",getCacheDir());try(OutputStream out=new FileOutputStream(f)){if(!image.compress(Bitmap.CompressFormat.JPEG,95,out))throw new IOException("JPEG");}Uri u=saveFile(f,"image/jpeg",false);lastPhoto=u;lastMedia=u;if(model.auto){try{StudioActivity.save(MainActivity.this,image,model);toast("Foto + arte Studio salvas");}catch(Exception err){toast("Original salvo; falha no modelo Studio");}}else toast("Foto salva");}catch(Exception e){toast("Foto: "+e.getMessage());}finally{if(f!=null)f.delete();image.recycle();pendingPhotos.decrementAndGet();}});
            }catch(Exception e){if(raw!=null)raw.recycle();toast("Foto: "+e.getMessage());}finally{GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);if(fbo!=0)GLES20.glDeleteFramebuffers(1,new int[]{fbo},0);if(col!=0)GLES20.glDeleteTextures(1,new int[]{col},0);}}
        void startVideo(){if(enc!=null)return;if(!hasFrame){resetRecord("Aguarde a câmera");return;}if(outW==3840&&Math.max(sourceW,sourceH)<3840)toast("4K de saída com ampliação da origem");if(rateMode==2&&(actualTarget<60||measuredFps<50)){resetRecord("Slow motion precisa de 60 fps reais. Aguarde a medição ou tente outra resolução/lente.");return;}if(rateMode==1&&actualTarget<60)toast("Gravação em 30 fps: 60 fps indisponível");else if(rateMode==1&&measuredFps<50)toast("A taxa real pode ficar abaixo de 60 fps");try{enc=new Encoder();enc.start();lastFrameNs=0;}catch(Exception e){if(enc!=null)enc.close();enc=null;resetRecord("Vídeo: "+e.getMessage());}}
        void stopVideo(){Encoder e=enc;enc=null;if(e==null)return;try{e.finish();File f=e.file;new Thread(()->{try{lastMedia=saveFile(f,"video/mp4",true);toast("Vídeo salvo na galeria");}catch(Exception err){toast("Vídeo: "+err.getMessage());}finally{f.delete();}}).start();}catch(Exception err){toast("Vídeo: "+err.getMessage());if(e.file!=null)e.file.delete();}finally{e.close();}}
        void release(){stopVideo();ready=false;visual.reset();if(analysisFbo!=0)GLES20.glDeleteFramebuffers(1,new int[]{analysisFbo},0);if(analysisTex!=0)GLES20.glDeleteTextures(1,new int[]{analysisTex},0);analysisFbo=analysisTex=0;if(modern!=null){modern.close();modern=null;}if(cam!=null){cam.stopPreview();cam.release();cam=null;}if(texture!=null){texture.release();texture=null;}}
        class Encoder{
            MediaCodec codec;MediaMuxer mux;Surface input;File file;EGLDisplay display;EGLContext context;EGLSurface surface;int track=-1;boolean muxStarted;long firstNs=-1;int encodeW,encodeH,recordQuarter,encodeFps,speedFactor;boolean horizon;
            void start()throws Exception{horizon=lock;recordQuarter=deviceQuarter;speedFactor=rateMode==2?2:1;encodeFps=rateMode==2?30:actualTarget;boolean portrait=!horizon&&(recordQuarter%2==0);encodeW=portrait?outH:outW;encodeH=portrait?outW:outH;file=File.createTempFile("horizon",".mp4",getCacheDir());MediaFormat f=MediaFormat.createVideoFormat("video/avc",encodeW,encodeH);f.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);f.setInteger(MediaFormat.KEY_BIT_RATE,bitrate);f.setInteger(MediaFormat.KEY_FRAME_RATE,encodeFps);f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);String encoderName=new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(f);if(encoderName==null)throw new IOException("Combinação de resolução/FPS não suportada pelo codificador");codec=MediaCodec.createByCodecName(encoderName);codec.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);input=codec.createInputSurface();codec.start();mux=new MediaMuxer(file.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);display=EGL14.eglGetCurrentDisplay();context=EGL14.eglGetCurrentContext();int[] id=new int[1];EGL14.eglQueryContext(display,context,EGL14.EGL_CONFIG_ID,id,0);EGLConfig[] configs=new EGLConfig[1];int[] n=new int[1];if(!EGL14.eglChooseConfig(display,new int[]{EGL14.EGL_CONFIG_ID,id[0],EGL14.EGL_NONE},0,configs,0,1,n,0)||n[0]<1)throw new IOException("EGL config");surface=EGL14.eglCreateWindowSurface(display,configs[0],input,new int[]{EGL14.EGL_NONE},0);if(surface==EGL14.EGL_NO_SURFACE)throw new IOException("EGL surface");}
            void frame(long now)throws Exception{drain(false);EGLSurface oldDraw=EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW),oldRead=EGL14.eglGetCurrentSurface(EGL14.EGL_READ);if(!EGL14.eglMakeCurrent(display,surface,surface,context))throw new IOException("EGL encoder context");try{draw(encodeW,encodeH,false,horizon?previewAngle():baseAngle()-(float)Math.toRadians(90*recordQuarter));if(firstNs<0)firstNs=now;EGLExt.eglPresentationTimeANDROID(display,surface,(now-firstNs)*speedFactor);if(!EGL14.eglSwapBuffers(display,surface))throw new IOException("Encoder buffer");}finally{EGL14.eglMakeCurrent(display,oldDraw,oldRead,context);GLES20.glViewport(0,0,w,h);}drain(false);}
            void drain(boolean end)throws Exception{MediaCodec.BufferInfo bi=new MediaCodec.BufferInfo();long limit=SystemClock.elapsedRealtime()+2200;while(true){int i=codec.dequeueOutputBuffer(bi,end?10000:0);if(i==MediaCodec.INFO_TRY_AGAIN_LATER){if(!end)return;if(SystemClock.elapsedRealtime()>limit)throw new IOException("Encoder timeout");}else if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){if(muxStarted)throw new IOException("Formato alterado");track=mux.addTrack(codec.getOutputFormat());mux.start();muxStarted=true;}else if(i>=0){ByteBuffer b=codec.getOutputBuffer(i);if(b!=null&&bi.size>0&&(bi.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0&&muxStarted){b.position(bi.offset);b.limit(bi.offset+bi.size);mux.writeSampleData(track,b,bi);}codec.releaseOutputBuffer(i,false);if((bi.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)return;}}}
            void finish()throws Exception{codec.signalEndOfInputStream();drain(true);if(!muxStarted)throw new IOException("Nenhum quadro gravado");mux.stop();muxStarted=false;mux.release();mux=null;}
            void close(){if(surface!=null&&surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);if(input!=null)input.release();if(codec!=null){try{codec.stop();}catch(Exception ignored){}codec.release();}if(mux!=null){try{if(muxStarted)mux.stop();}catch(Exception ignored){}mux.release();}}
        }
    }
}
