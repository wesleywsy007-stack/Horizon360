package com.horizon360.camera;
import android.content.*;
import android.media.*;
import android.os.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.nio.ByteBuffer;

final class AudioTools {
 static MediaRecorder start(Context c,File file,int mode)throws IOException{
  Exception last=null;
  for(int channels:new int[]{mode==2?1:2,1}){MediaRecorder r=new MediaRecorder();try{r.setAudioSource(mode==2?MediaRecorder.AudioSource.VOICE_RECOGNITION:MediaRecorder.AudioSource.CAMCORDER);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioSamplingRate(48000);r.setAudioChannels(channels);r.setAudioEncodingBitRate(channels==2?192000:96000);r.setOutputFile(file.getAbsolutePath());r.prepare();r.start();return r;}catch(Exception e){last=e;r.release();}}
  throw new IOException("Microfone indisponível",last);
 }
 static boolean stop(MediaRecorder r){if(r==null)return false;try{r.stop();return true;}catch(Exception e){return false;}finally{r.release();}}
 static int track(MediaExtractor e,String prefix){for(int i=0;i<e.getTrackCount();i++){String m=e.getTrackFormat(i).getString(MediaFormat.KEY_MIME);if(m!=null&&m.startsWith(prefix))return i;}return -1;}
 static long copy(MediaExtractor e,int track,MediaMuxer mux,int dest,long offset,long limit)throws IOException{
  e.selectTrack(track);ByteBuffer b=ByteBuffer.allocateDirect(8*1024*1024);MediaCodec.BufferInfo bi=new MediaCodec.BufferInfo();long first=-1,last=-1;
  while(true){long ts=e.getSampleTime();if(ts<0)break;if(first<0)first=ts;long pts=ts-first+offset;if(pts>limit)break;b.clear();int n=e.readSampleData(b,0);if(n<0)break;if(pts>=0&&pts>last){bi.set(0,n,pts,e.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC);mux.writeSampleData(dest,b,bi);last=pts;}e.advance();}
  return last;
 }
 static void merge(File video,File audio,File output,long offsetUs)throws IOException{
  MediaExtractor v=new MediaExtractor(),a=new MediaExtractor();MediaMuxer mux=null;boolean started=false;
  try{v.setDataSource(video.getAbsolutePath());a.setDataSource(audio.getAbsolutePath());int vt=track(v,"video/"),at=track(a,"audio/");if(vt<0||at<0)throw new IOException("Faixa ausente");mux=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);int vd=mux.addTrack(v.getTrackFormat(vt)),ad=mux.addTrack(a.getTrackFormat(at));mux.start();started=true;long end=copy(v,vt,mux,vd,0,Long.MAX_VALUE);if(copy(a,at,mux,ad,Math.max(0,offsetUs),end)<0)throw new IOException("Áudio vazio");mux.stop();started=false;}finally{if(mux!=null){if(started)try{mux.stop();}catch(Exception ignored){}mux.release();}v.release();a.release();}
 }
 static Uri extract(Context c,Uri video)throws IOException{
  File f=File.createTempFile("horizon_audio",".m4a",c.getCacheDir());MediaExtractor ex=new MediaExtractor();MediaMuxer mux=null;boolean started=false;Uri out=null;
  try{ex.setDataSource(c,video,null);int t=track(ex,"audio/");if(t<0)throw new IOException("Vídeo sem áudio");mux=new MediaMuxer(f.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);int d=mux.addTrack(ex.getTrackFormat(t));mux.start();started=true;copy(ex,t,mux,d,0,Long.MAX_VALUE);mux.stop();started=false;mux.release();mux=null;ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.DISPLAY_NAME,"Horizon_Audio_"+System.currentTimeMillis()+".m4a");cv.put(MediaStore.MediaColumns.MIME_TYPE,"audio/mp4");cv.put(MediaStore.MediaColumns.RELATIVE_PATH,"Music/Horizon360");cv.put(MediaStore.MediaColumns.IS_PENDING,1);out=c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,cv);if(out==null)throw new IOException("Armazenamento indisponível");try(InputStream in=new FileInputStream(f);OutputStream os=c.getContentResolver().openOutputStream(out)){if(os==null)throw new IOException("Arquivo indisponível");byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)os.write(b,0,n);}cv.clear();cv.put(MediaStore.MediaColumns.IS_PENDING,0);c.getContentResolver().update(out,cv,null,null);return out;}catch(Exception e){if(out!=null)c.getContentResolver().delete(out,null,null);throw new IOException(e);}finally{if(mux!=null){if(started)try{mux.stop();}catch(Exception ignored){}mux.release();}ex.release();f.delete();}
 }
}
