package com.horizon360.camera;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.io.*;
import java.util.Locale;

/** Local, non-destructive social image compositor. The saved template is independent of the photo. */
public final class StudioActivity extends Activity {
 static final String PREF="horizon_studio";
 static final String[] FORMATS={"Story / Status 9:16","Feed 4:5","Quadrado 1:1","Paisagem 16:9"};
 static final String[] LAYOUTS={"Clean","Oferta","Catálogo","Editorial","Texto livre"};
 static final String[] FONTS={"Moderna","Bold","Serifada","Condensada","Monoespaçada"};
 static final String[] EFFECTS={"Original","Quente","Frio","P&B","Brilho","Contraste"};
 static final int[] COLORS={0xffffffff,0xfff4cc62,0xff161616,0xff50d8c0,0xffff766b,0xffb8d4ff};
 static final int[] CW={1080,1080,1080,1920},CH={1920,1350,1080,1080};
 static class Model {
  int format=0,layout=1,font=1,effect=0,color=0,scale=100; float x=.5f,y=.83f; boolean auto=false;
  String title="Nome do produto",price="R$ 00,00",detail="Disponível • Faça seu pedido",brand="";
  static Model load(Context c){android.content.SharedPreferences p=c.getSharedPreferences(PREF,0);Model m=new Model();m.format=p.getInt("format",0);m.layout=p.getInt("layout",1);m.font=p.getInt("font",1);m.effect=p.getInt("effect",0);m.color=p.getInt("color",0);m.scale=p.getInt("scale",100);m.x=p.getFloat("x",.5f);m.y=p.getFloat("y",.83f);m.auto=p.getBoolean("auto",false);m.title=p.getString("title",m.title);m.price=p.getString("price",m.price);m.detail=p.getString("detail",m.detail);m.brand=p.getString("brand","");return m;}
  void save(Context c){c.getSharedPreferences(PREF,0).edit().putInt("format",format).putInt("layout",layout).putInt("font",font).putInt("effect",effect).putInt("color",color).putInt("scale",scale).putFloat("x",x).putFloat("y",y).putBoolean("auto",auto).putString("title",title).putString("price",price).putString("detail",detail).putString("brand",brand).apply();}
 }
 Model model;Bitmap photo;Preview preview;LinearLayout root;EditText title,price,detail,brand;TextView status;boolean busy;
 final android.os.Handler ui=new android.os.Handler();
 int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffffffff);return t;}
 Button btn(String s,Runnable run){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->run.run());return b;}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(0xff111111);getWindow().setNavigationBarColor(0xff111111);model=Model.load(this);
  root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(12),dp(8),dp(12),dp(10));root.setBackgroundColor(0xff111111);
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);TextView head=label("HORIZON STUDIO",18);head.setTypeface(null,Typeface.BOLD);top.addView(head,new LinearLayout.LayoutParams(0,dp(40),1));top.addView(btn("Galeria",()->pick()));top.addView(btn("Câmera",()->finish()));root.addView(top);
  preview=new Preview();root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
  status=label("Arraste o texto na prévia para posicionar",12);status.setTextColor(0xffb6b6b6);root.addView(status);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout controls=new LinearLayout(this);controls.setOrientation(1);scroll.addView(controls);root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(244)));
  LinearLayout first=new LinearLayout(this);first.addView(btn("Formato",()->choose("Formato",FORMATS,model.format,n->model.format=n)),new LinearLayout.LayoutParams(0,dp(44),1));first.addView(btn("Modelo",()->choose("Modelo",LAYOUTS,model.layout,n->{model.layout=n;model.x=.5f;model.y=n==2?.84f:n==4?.5f:.83f;})),new LinearLayout.LayoutParams(0,dp(44),1));first.addView(btn("Fonte",()->choose("Fonte",FONTS,model.font,n->model.font=n)),new LinearLayout.LayoutParams(0,dp(44),1));controls.addView(first);
  LinearLayout second=new LinearLayout(this);second.addView(btn("Efeito",()->choose("Efeito",EFFECTS,model.effect,n->model.effect=n)),new LinearLayout.LayoutParams(0,dp(44),1));second.addView(btn("Cor",()->choose("Cor do texto",new String[]{"Branco","Amarelo","Preto","Turquesa","Coral","Azul"},model.color,n->model.color=n)),new LinearLayout.LayoutParams(0,dp(44),1));second.addView(btn("Texto",()->editText()),new LinearLayout.LayoutParams(0,dp(44),1));controls.addView(second);
  TextView sizeLabel=label("Tamanho do texto",12);controls.addView(sizeLabel);SeekBar size=new SeekBar(this);size.setMax(100);size.setProgress(model.scale-50);size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int n,boolean user){model.scale=n+50;preview.invalidate();}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});controls.addView(size);
  Switch auto=new Switch(this);auto.setText("Aplicar modelo às próximas fotos");auto.setTextColor(-1);auto.setChecked(model.auto);auto.setOnCheckedChangeListener((v,checked)->{model.auto=checked;model.save(this);});controls.addView(auto);
  controls.addView(btn("Salvar modelo reutilizável",()->{model.save(this);toast("Modelo salvo. A foto não faz parte do modelo.");}));
  LinearLayout bottom=new LinearLayout(this);bottom.addView(btn("Salvar",()->export(false)),new LinearLayout.LayoutParams(0,dp(54),1));bottom.addView(btn("Compartilhar",()->export(true)),new LinearLayout.LayoutParams(0,dp(54),1));root.addView(bottom);setContentView(root);
  Uri u=getIntent().getData();if(u!=null)load(u);else status.setText("Escolha uma foto ou crie seu modelo antes de fotografar.");
 }
 void choose(String title,String[] values,int current,java.util.function.IntConsumer set){new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(values,current,(d,i)->{set.accept(i);preview.invalidate();d.dismiss();}).setNegativeButton("Cancelar",null).show();}
 EditText field(LinearLayout l,String name,String value){TextView h=label(name,12);l.addView(h);EditText e=new EditText(this);e.setSingleLine(false);e.setMaxLines(2);e.setTextColor(-1);e.setText(value);l.addView(e);return e;}
 void editText(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(20),dp(5),dp(20),dp(5));EditText t=field(l,"Título",model.title),p=field(l,"Preço / destaque",model.price),d=field(l,"Descrição / contato",model.detail),b=field(l,"Marca",model.brand);new AlertDialog.Builder(this).setTitle("Editar texto").setView(l).setPositiveButton("Aplicar",(dd,i)->{model.title=t.getText().toString();model.price=p.getText().toString();model.detail=d.getText().toString();model.brand=b.getText().toString();preview.invalidate();}).setNegativeButton("Cancelar",null).show();}
 void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,17);}
 @Override protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(r==17&&result==RESULT_OK&&data!=null&&data.getData()!=null)load(data.getData());}
 void load(Uri u){status.setText("Abrindo imagem…");new Thread(()->{try{Bitmap image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),u),(decoder,info,src)->{decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);int w=info.getSize().getWidth(),h=info.getSize().getHeight();float f=Math.min(1,2400f/Math.max(w,h));decoder.setTargetSize(Math.max(1,Math.round(w*f)),Math.max(1,Math.round(h*f)));});runOnUiThread(()->{photo=image;preview.invalidate();status.setText("Arraste o texto • ajuste o modelo abaixo");});}catch(Exception e){runOnUiThread(()->toast("Não foi possível abrir a foto"));}}).start();}
 void export(boolean share){if(photo==null){toast("Escolha uma foto");return;}if(busy)return;busy=true;model.save(this);final Model snap=Model.load(this);final Bitmap original=photo;new Thread(()->{try{Uri u=save(this,original,snap);runOnUiThread(()->{busy=false;toast("Arte salva na galeria");if(share){Intent i=new Intent(Intent.ACTION_SEND);i.setType("image/jpeg");i.putExtra(Intent.EXTRA_STREAM,u);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Compartilhar arte"));}});}catch(Exception e){runOnUiThread(()->{busy=false;toast("Erro ao salvar: "+e.getMessage());});}}).start();}
 static Uri save(Context c,Bitmap b,Model m)throws IOException{Bitmap out=Bitmap.createBitmap(CW[m.format],CH[m.format],Bitmap.Config.ARGB_8888);paint(new Canvas(out),b,m,out.getWidth(),out.getHeight());ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.DISPLAY_NAME,"Horizon_Studio_"+System.currentTimeMillis()+".jpg");cv.put(MediaStore.MediaColumns.MIME_TYPE,"image/jpeg");cv.put(MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/Horizon Studio");cv.put(MediaStore.MediaColumns.IS_PENDING,1);Uri u=c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv);if(u==null){out.recycle();throw new IOException("Galeria indisponível");}try(OutputStream os=c.getContentResolver().openOutputStream(u)){if(os==null||!out.compress(Bitmap.CompressFormat.JPEG,95,os))throw new IOException("Falha de gravação");}catch(IOException e){c.getContentResolver().delete(u,null,null);throw e;}finally{out.recycle();}cv.clear();cv.put(MediaStore.MediaColumns.IS_PENDING,0);c.getContentResolver().update(u,cv,null,null);return u;}
 static Typeface font(int n){return Typeface.create(new String[]{"sans-serif","sans-serif","serif","sans-serif-condensed","monospace"}[n],n==1?Typeface.BOLD:Typeface.NORMAL);}
 static ColorMatrixColorFilter effect(int n){if(n==0)return null;ColorMatrix m=new ColorMatrix();if(n==3)m.setSaturation(0);else{float r=n==1?1.10f:n==2?.91f:n==5?1.15f:1,g=n==5?1.15f:1,b=n==1?.87f:n==2?1.12f:n==5?1.15f:1;float o=n==4?22:n==5?-19:0;m.set(new float[]{r,0,0,0,o,0,g,0,0,o,0,0,b,0,o,0,0,0,1,0});}return new ColorMatrixColorFilter(m);}
 static void image(Canvas c,Bitmap b,RectF dst,boolean fit,Paint p){if(b==null){p.setColor(0xff414141);c.drawRect(dst,p);return;}float s=fit?Math.min(dst.width()/b.getWidth(),dst.height()/b.getHeight()):Math.max(dst.width()/b.getWidth(),dst.height()/b.getHeight());float w=b.getWidth()*s,h=b.getHeight()*s;int save=c.save();c.clipRect(dst);c.drawBitmap(b,null,new RectF(dst.centerX()-w/2,dst.centerY()-h/2,dst.centerX()+w/2,dst.centerY()+h/2),p);c.restoreToCount(save);}
 static void line(Canvas c,Paint p,String text,float x,float y,float max,float size){if(text==null||text.trim().isEmpty())return;String a=text.replace('\n',' ').trim();p.setTextSize(size);float w=p.measureText(a);if(w>max)p.setTextSize(Math.max(size*.55f,size*max/w));a=android.text.TextUtils.ellipsize(a,new TextPaint(p),max,android.text.TextUtils.TruncateAt.END).toString();c.drawText(a,x,y,p);}
 static void paint(Canvas c,Bitmap b,Model m,int width,int height){float w=width,h=height,u=w/1080f;Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);c.drawColor(0xff101010);p.setColorFilter(effect(m.effect));if(m.layout==2||m.layout==3){p.setColor(0xffeeeeee);c.drawColor(m.layout==2?0xfff4f1e9:0xff161616);image(c,b,new RectF(w*.055f,h*.035f,w*.945f,h*.68f),true,p);}else image(c,b,new RectF(0,0,w,h),false,p);p.setColorFilter(null);float cx=Math.max(.12f,Math.min(.88f,m.x))*w,cy=Math.max(.15f,Math.min(.90f,m.y))*h;float k=m.scale/100f;
  if(m.layout==1){p.setColor(0xe61a1a1a);c.drawRoundRect(new RectF(Math.max(0,cx-w*.46f),cy-155*u*k,Math.min(w,cx+w*.46f),cy+125*u*k),24*u,24*u,p);}else if(m.layout==0){p.setShader(new LinearGradient(0,Math.max(0,cy-220*u*k),0,Math.min(h,cy+170*u*k),0x00000000,0xc9000000,Shader.TileMode.CLAMP));c.drawRect(0,Math.max(0,cy-220*u*k),w,h,p);p.setShader(null);}
  p.setTypeface(font(m.font));p.setTextAlign(Paint.Align.CENTER);p.setColor(COLORS[m.color]);if(m.layout==2&&m.color==0)p.setColor(0xff202020);if(m.layout==4||m.layout==0)p.setShadowLayer(5*u,0,2*u,0xc9000000);
  float max=w*.88f;line(c,p,m.title,cx,cy-70*u*k,max,57*u*k);line(c,p,m.price,cx,cy+17*u*k,max,90*u*k);line(c,p,m.detail,cx,cy+87*u*k,max,31*u*k);p.clearShadowLayer();if(!m.brand.isEmpty()){p.setColor(m.layout==2?0xff202020:COLORS[m.color]);p.setShadowLayer(4*u,0,1*u,0x99000000);line(c,p,m.brand,w*.5f,h*.07f,max,33*u);p.clearShadowLayer();}
 }
 class Preview extends View {RectF area=new RectF();Preview(){super(StudioActivity.this);setContentDescription("Prévia da arte; arraste para mover o texto");}protected void onDraw(Canvas c){float a=CW[model.format]/(float)CH[model.format],w=Math.min(getWidth()-dp(8),(getHeight()-dp(8))*a),h=w/a;if(w<=0||h<=0)return;area.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);int save=c.save();c.translate(area.left,area.top);c.scale(w/CW[model.format],h/CH[model.format]);paint(c,photo,model,CW[model.format],CH[model.format]);c.restoreToCount(save);}public boolean onTouchEvent(MotionEvent e){if(area.width()==0)return false;if(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE){model.x=Math.max(.12f,Math.min(.88f,(e.getX()-area.left)/area.width()));model.y=Math.max(.15f,Math.min(.90f,(e.getY()-area.top)/area.height()));invalidate();return true;}return true;}}
}
