package com.horizon360.camera;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import android.os.*;
import android.opengl.GLSurfaceView;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Camera2Source {
 interface Listener {void configured(int w,int h,int rotation,float fx,float fy,String label,float zoom);void ev(int lo,int hi,float step,int value);void failed(String message);void rate(int fps);void stability(String status);}
 final Activity activity; final GLSurfaceView gl;final SurfaceTexture texture;final Listener listener;final HandlerThread thread;final Handler handler;
 CameraDevice device;CameraCaptureSession session;CaptureRequest.Builder request;Surface surface;CameraCharacteristics chars;boolean closed,stabilization,optical,cinema;int ev,targetFps=30;Range<Integer> fpsRange;float zoom=1;Rect active,crop;Size size;
 Camera2Source(Activity a,GLSurfaceView g,SurfaceTexture t,Listener l){activity=a;gl=g;texture=t;listener=l;thread=new HandlerThread("Horizon-Camera2");thread.start();handler=new Handler(thread.getLooper());}
 static class Lens{String id;CameraCharacteristics c;float eq;Lens(String i,CameraCharacteristics cc,float e){id=i;c=cc;eq=e;}}
 float equivalent(CameraCharacteristics c){float[] f=c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);SizeF s=c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);return f!=null&&f.length>0&&s!=null&&s.getWidth()>0?(float)(f[0]*43.27/Math.hypot(s.getWidth(),s.getHeight())):24;}
 void open(float desired,int quality,boolean eis,boolean ois,int requestedFps,boolean cinemaMode){stabilization=eis;optical=ois;cinema=cinemaMode;try{
   CameraManager manager=(CameraManager)activity.getSystemService(Context.CAMERA_SERVICE);List<Lens> lenses=new ArrayList<>();
   for(String id:manager.getCameraIdList()){CameraCharacteristics c=manager.getCameraCharacteristics(id);Integer face=c.get(CameraCharacteristics.LENS_FACING);if(face!=null&&face==CameraCharacteristics.LENS_FACING_BACK)lenses.add(new Lens(id,c,equivalent(c)));}
   if(lenses.isEmpty())throw new IllegalStateException("Nenhuma câmera traseira");
   Lens main=lenses.get(0);for(Lens l:lenses)if(Math.abs(Math.log(l.eq/24))<Math.abs(Math.log(main.eq/24)))main=l;
   Lens selected=main;double best=99;for(Lens l:lenses){double score=Math.abs(Math.log(l.eq/main.eq/desired));if(score<best){best=score;selected=l;}}
   boolean direct=best<.25; if(!direct)selected=main;chars=selected.c;float requested=direct?1:desired;float min=1,max=1;
   if(Build.VERSION.SDK_INT>=30){Range<Float> range=chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);if(range!=null){min=range.getLower();max=range.getUpper();}}
   if(Build.VERSION.SDK_INT<30||max==1){Float m=chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);max=m==null?1:m;}
   zoom=Math.max(min,Math.min(max,requested));
   float actual=direct?selected.eq/main.eq:zoom;String label=direct?String.format(Locale.US,"%.1f× lente",actual):String.format(Locale.US,"%.1f× API",actual);
   StreamConfigurationMap map=chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);if(map==null)throw new IllegalStateException("Sem configurações de captura");
   Size[] sizes=map.getOutputSizes(SurfaceTexture.class);int goal=quality==0?1280:quality==1?1920:3840;double cost=Double.MAX_VALUE;
   Range<Integer>[] ranges=chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
   if(requestedFps==60&&ranges!=null){for(Range<Integer> r:ranges)if(r.getLower()==60&&r.getUpper()==60){for(Size candidate:sizes){long duration=map.getOutputMinFrameDuration(SurfaceTexture.class,candidate);if(candidate.getWidth()<=goal&&candidate.getHeight()<=2160&&duration>0&&duration<=16700000L&&Math.abs(candidate.getWidth()/(double)candidate.getHeight()-16.0/9)<.025){targetFps=60;fpsRange=r;break;}}}}
   long budget=targetFps==60?16700000L:35000000L;listener.rate(targetFps);
   // Prefer standard 16:9 streams and a sensor mode capable of 30fps.
   for(Size s:sizes){if(s.getWidth()>goal||s.getHeight()>2160||Math.abs(s.getWidth()/(double)s.getHeight()-16.0/9)>.025)continue;long duration=map.getOutputMinFrameDuration(SurfaceTexture.class,s);if(duration>budget||(targetFps==60&&duration<=0))continue;double score=Math.abs(s.getWidth()-goal);if(score<cost){cost=score;size=s;}}
   if(size==null)for(Size s:sizes){if(s.getWidth()>goal||s.getHeight()>2160)continue;long duration=map.getOutputMinFrameDuration(SurfaceTexture.class,s);if(duration>budget||(targetFps==60&&duration<=0))continue;double score=Math.abs(s.getWidth()-goal)+2000*Math.abs(s.getWidth()/(double)s.getHeight()-16.0/9);if(score<cost){cost=score;size=s;}}
   if(size==null)throw new IllegalStateException("Resolução indisponível");
   texture.setDefaultBufferSize(size.getWidth(),size.getHeight());surface=new Surface(texture);
   active=chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);if(active==null)active=new Rect(0,0,size.getWidth(),size.getHeight());crop=new Rect(active);
   Integer rotation=chars.get(CameraCharacteristics.SENSOR_ORIENTATION);float[] f=chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);SizeF physical=chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
   float fx=f!=null&&f.length>0&&physical!=null?size.getWidth()*f[0]/physical.getWidth():size.getWidth()*.6f;
   listener.configured(size.getWidth(),size.getHeight(),rotation==null?90:rotation,fx*zoom,fx*zoom,label,direct?desired:actual);reportEv();
   manager.openCamera(selected.id,new CameraDevice.StateCallback(){public void onOpened(CameraDevice d){gl.queueEvent(()->{if(closed){d.close();return;}device=d;create();});}public void onDisconnected(CameraDevice d){d.close();gl.queueEvent(()->fail("Câmera desconectada"));}public void onError(CameraDevice d,int e){d.close();gl.queueEvent(()->fail("Camera2 erro "+e));}},handler);
 }catch(Exception e){fail("Camera2: "+e.getMessage());}}
 void create(){try{request=device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);request.addTarget(surface);request.set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO);request.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);setIfAvailable(CaptureRequest.CONTROL_AF_MODE,CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
   Range<Integer>[] rates=chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);if(fpsRange!=null){request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,fpsRange);}else if(rates!=null&&rates.length>0){Range<Integer> best=rates[0];int score=9999;for(Range<Integer> rr:rates){int s=Math.abs(rr.getLower()-30)+3*Math.abs(rr.getUpper()-30);if(s<score){score=s;best=rr;}}request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,best);}
   applyZoom();applyStab();
   if(Build.VERSION.SDK_INT>=31)setIfAvailable(CaptureRequest.SCALER_ROTATE_AND_CROP,CameraCharacteristics.SCALER_AVAILABLE_ROTATE_AND_CROP_MODES,CaptureRequest.SCALER_ROTATE_AND_CROP_NONE);
   if(Build.VERSION.SDK_INT>=28)setIfAvailable(CaptureRequest.DISTORTION_CORRECTION_MODE,CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES,CaptureRequest.DISTORTION_CORRECTION_MODE_FAST);
   device.createCaptureSession(Collections.singletonList(surface),new CameraCaptureSession.StateCallback(){public void onConfigured(CameraCaptureSession s){gl.queueEvent(()->{if(closed){s.close();return;}session=s;repeat();});}public void onConfigureFailed(CameraCaptureSession s){s.close();gl.queueEvent(()->fail("Configuração de captura indisponível"));}},handler);
 }catch(Exception e){fail("Sessão: "+e.getMessage());}}
 void fail(String msg){if(!closed)listener.failed(msg);}
 void setIfAvailable(CaptureRequest.Key<Integer> key,CameraCharacteristics.Key<int[]> options,int value){int[] values=chars.get(options);if(values!=null)for(int v:values)if(v==value){request.set(key,value);return;}}
 void applyZoom(){if(Build.VERSION.SDK_INT>=30&&chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)!=null){request.set(CaptureRequest.CONTROL_ZOOM_RATIO,zoom);crop=new Rect(active);}else{int w=(int)(active.width()/zoom),h=(int)(active.height()/zoom);crop=new Rect(active.centerX()-w/2,active.centerY()-h/2,active.centerX()+w/2,active.centerY()+h/2);request.set(CaptureRequest.SCALER_CROP_REGION,crop);}}
 boolean supports(int[] a,int value){if(a!=null)for(int v:a)if(v==value)return true;return false;}
 void applyStab(){int[] eis=chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);boolean digital=stabilization&&supports(eis,1);boolean ois=(!digital&&optical)&&supports(chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION),1);
   setIfAvailable(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES,digital?1:0);
   setIfAvailable(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION,ois?1:0);
   if(cinema)listener.stability(digital?"EIS solicitada":ois?"OIS solicitada":"estabilização nativa indisponível");
 }
 void stabilize(boolean enabled,boolean ois){stabilization=enabled;optical=ois;if(request!=null){applyStab();repeat();}}
 void repeat(){if(closed||session==null||request==null)return;try{session.setRepeatingRequest(request.build(),metadataCallback,handler);}catch(Exception e){notice("Controle indisponível");}}
 // Only use metadata matched to this exact SurfaceTexture frame.
 final long[] mt=new long[64], mo=new long[64];int metaHead=0;
 final CameraCaptureSession.CaptureCallback metadataCallback=new CameraCaptureSession.CaptureCallback(){
   @Override public void onCaptureCompleted(CameraCaptureSession session,CaptureRequest request,TotalCaptureResult result){
     Long t=result.get(CaptureResult.SENSOR_TIMESTAMP), exposure=result.get(CaptureResult.SENSOR_EXPOSURE_TIME), skew=result.get(CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW);
     if(t==null||exposure==null)return;long delta=Math.min(25000000L,Math.max(0L,exposure/2+(skew==null?0L:skew/2)));
     synchronized(Camera2Source.this){mt[metaHead]=t;mo[metaHead]=delta;metaHead=(metaHead+1)%mt.length;}
   }
 };
 synchronized long exposureCenterOffset(long ts){if(ts<=0)return 0;for(int i=0;i<mt.length;i++)if(mt[i]==ts)return mo[i];return 0;}
 void reportEv(){Range<Integer> r=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);Rational step=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);listener.ev(r==null?0:r.getLower(),r==null?0:r.getUpper(),step==null?0:step.floatValue(),ev);}
 void setEv(int n){if(request==null)return;Range<Integer> r=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);if(r==null)return;ev=r.clamp(n);request.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,ev);repeat();}
 void meter(float x,float y){if(request==null||session==null)return;try{
   Rect a=new Rect(crop);float ar=size.getWidth()/(float)size.getHeight();if(a.width()/(float)a.height()>ar){int w=(int)(a.height()*ar);a.left=a.centerX()-w/2;a.right=a.left+w;}else{int h=(int)(a.width()/ar);a.top=a.centerY()-h/2;a.bottom=a.top+h;}
   int cx=a.left+(int)(x*a.width()),cy=a.top+(int)(y*a.height()),rw=Math.max(1,a.width()/12),rh=Math.max(1,a.height()/12);
   Rect rect=new Rect(Math.max(a.left,cx-rw),Math.max(a.top,cy-rh),Math.min(a.right,cx+rw),Math.min(a.bottom,cy+rh));MeteringRectangle[] regions={new MeteringRectangle(rect,1000)};
   Integer ae=chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE),af=chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);if(ae!=null&&ae>0)request.set(CaptureRequest.CONTROL_AE_REGIONS,regions);if(af!=null&&af>0)request.set(CaptureRequest.CONTROL_AF_REGIONS,regions);
   if(Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE)))request.set(CaptureRequest.CONTROL_AE_LOCK,false);setEv(0);reportEv();
   if(af!=null&&af>0){setIfAvailable(CaptureRequest.CONTROL_AF_MODE,CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES,CaptureRequest.CONTROL_AF_MODE_AUTO);request.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_START);session.capture(request.build(),null,handler);request.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);}repeat();
 }catch(Exception e){notice("Medição pontual indisponível");}}
 void notice(String s){activity.runOnUiThread(()->Toast.makeText(activity,s,Toast.LENGTH_SHORT).show());}
 void control(int kind){if(request==null)return;try{if(kind==11){if(!Boolean.TRUE.equals(chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))){notice("Lanterna indisponível");return;}Integer old=request.get(CaptureRequest.FLASH_MODE);request.set(CaptureRequest.FLASH_MODE,old!=null&&old==2?0:2);repeat();}
 else if(kind==12||kind==13){boolean ae=kind==12;Boolean support=chars.get(ae?CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE:CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE);if(!Boolean.TRUE.equals(support)){notice("Bloqueio indisponível");return;}CaptureRequest.Key<Boolean> key=ae?CaptureRequest.CONTROL_AE_LOCK:CaptureRequest.CONTROL_AWB_LOCK;boolean next=!Boolean.TRUE.equals(request.get(key));request.set(key,next);repeat();notice(next?"Bloqueado":"Automático");}
 else if(kind==8||kind==9){boolean wb=kind==8;int[] opts=chars.get(wb?CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES:CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);if(opts==null||opts.length==0)return;String[] names=new String[opts.length];String[] labels=wb?new String[]{"Off","Auto","Incandescente","Fluorescente","Fluorescente quente","Dia","Nublado","Crepúsculo","Sombra"}:new String[]{"Fixo / manual","Auto","Macro","Contínuo vídeo","Contínuo foto","EDOF"};for(int i=0;i<opts.length;i++)names[i]=opts[i]>=0&&opts[i]<labels.length?labels[opts[i]]:"Modo "+opts[i];activity.runOnUiThread(()->new AlertDialog.Builder(activity).setTitle(wb?"Balanço de branco":"Foco").setItems(names,(d,i)->gl.queueEvent(()->{if(closed||request==null)return;request.set(wb?CaptureRequest.CONTROL_AWB_MODE:CaptureRequest.CONTROL_AF_MODE,opts[i]);repeat();})).show());}
 else if(kind==10)notice("Use os botões de lente abaixo da prévia");
 }catch(Exception e){notice("Controle indisponível");}}
 void close(){closed=true;if(session!=null)session.close();if(device!=null)device.close();if(surface!=null)surface.release();thread.quitSafely();}
}
