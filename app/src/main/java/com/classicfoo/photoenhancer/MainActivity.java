package com.classicfoo.photoenhancer;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final String ENDPOINT="https://photo-enhancer.classicfoo.com/v1/plan";
    private static final String SETUP="https://insta.classicfoo.com/owner/photo-enhancer";
    private static final int PICK=101, WRITE_REQUEST=102;
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private TextView status, details, heading;
    private ImageView image;
    private Button choose, compare, save, overwrite, setup;
    private Switch ai;
    private Bitmap originalPreview, enhancedPreview;
    private Uri selected, mediaWriteUri;
    private boolean directWrite, hasChanges;
    private String sourceDigest;
    private File enhancedFile;
    private String mime, originalName;
    private long originalBytes;
    private boolean busy, showingOriginal, saved, destroyed, canOverwrite;
    private int width,height;
    private android.content.SharedPreferences preferences;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;
    }
    private Button button(String text, boolean primary){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(15);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(primary?0xff171717:0xffeeeeec);bg.setCornerRadius(dp(8));
        b.setBackground(bg);b.setTextColor(primary?0xffffffff:0xff171717);b.setMinHeight(dp(46));
        return b;
    }
    private void add(LinearLayout root,View v,int h){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,h);
        lp.topMargin=dp(10);root.addView(v,lp);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        preferences=getSharedPreferences("private_settings",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(14),dp(18),dp(26));scroll.addView(root);
        heading=label("Photo Enhance",28,0xff111111);heading.setTypeface(null,android.graphics.Typeface.BOLD);
        root.addView(heading);
        root.addView(label("Natural adjustments. Original resolution.",14,0xff666666));
        choose=button("Choose photo",true);add(root,choose,dp(48));choose.setOnClickListener(v->pick());
        LinearLayout settings=new LinearLayout(this);settings.setGravity(Gravity.CENTER_VERTICAL);
        ai=new Switch(this);ai.setText("AI analysis");ai.setTextColor(0xff151515);ai.setTextSize(15);
        ai.setChecked(preferences.getBoolean("ai",false)&&hasToken());
        ai.setOnCheckedChangeListener((v,checked)->{
            if(checked&&!hasToken()){ai.setChecked(false);showSetup();return;}
            preferences.edit().putBoolean("ai",checked).apply();
        });
        settings.addView(ai,new LinearLayout.LayoutParams(0,dp(48),1f));
        setup=button("Set up AI",false);settings.addView(setup,new LinearLayout.LayoutParams(dp(118),dp(40)));
        setup.setOnClickListener(v->showSetup());add(root,settings,-2);
        TextView privacy=label("Local mode works offline. AI sends only a smaller, metadata-free preview to your VPS for analysis; edits happen on-device.",12,0xff666666);
        add(root,privacy,-2);
        image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(0xffeeeeec);image.setContentDescription("Photo preview");add(root,image,dp(320));
        status=label("Select an existing photo to begin.",15,0xff222222);add(root,status,-2);
        details=label("",13,0xff666666);add(root,details,-2);
        compare=button("Show original",false);add(root,compare,dp(44));compare.setOnClickListener(v->toggle());
        save=button("Save a copy",true);add(root,save,dp(48));save.setOnClickListener(v->saveCopy());
        overwrite=button("Overwrite original",false);add(root,overwrite,dp(46));overwrite.setOnClickListener(v->askOverwrite());
        setContentView(scroll);buttons();
    }
    private boolean hasToken(){return preferences.getString("token","").matches("[a-f0-9]{64}");}
    private void showSetup(){
        final EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Paste setup token");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout container=new LinearLayout(this);container.setOrientation(LinearLayout.VERTICAL);container.setPadding(dp(20),dp(8),dp(20),0);
        TextView message=label("Sign in to your private setup page, generate a token and paste it here. Only selected photo previews are sent for AI analysis.",14,0xff333333);
        container.addView(message);container.addView(input);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Connect AI").setView(container)
            .setNeutralButton("Open setup page",(x,y)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(SETUP))))
            .setNegativeButton("Cancel",null).setPositiveButton("Connect",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String t=input.getText().toString().trim();
            if(!t.matches("[a-f0-9]{64}")){input.setError("Paste the 64-character token");return;}
            preferences.edit().putString("token",t).putBoolean("ai",true).apply();ai.setChecked(true);status.setText("AI connected for your next selection.");d.dismiss();
        }));d.show();
    }
    private void pick(){
        if(busy)return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(i,PICK);
    }
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request==WRITE_REQUEST){
            if(code==RESULT_OK&&mediaWriteUri!=null&&enhancedFile!=null)doOverwrite(mediaWriteUri);
            else status.setText("Original unchanged. You can save a copy instead.");
            return;
        }
        if(request!=PICK||code!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();int flags=data.getFlags();
        directWrite=(flags&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)!=0&&supportsWrite(uri);
        mediaWriteUri=null;
        if(!directWrite&&android.os.Build.VERSION.SDK_INT>=30){
            try{
                Uri mapped=MediaStore.getMediaUri(this,uri);
                if(mapped!=null&&"media".equals(mapped.getAuthority()))mediaWriteUri=mapped;
            }catch(Exception ignored){}
        }
        canOverwrite=directWrite||mediaWriteUri!=null;
        try{getContentResolver().takePersistableUriPermission(uri,flags& (Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}catch(Exception ignored){}
        process(uri);
    }
    private boolean supportsWrite(Uri uri){
        try(Cursor c=getContentResolver().query(uri,new String[]{DocumentsContract.Document.COLUMN_FLAGS},null,null,null)){
            return c!=null&&c.moveToFirst()&&(c.getLong(0)&DocumentsContract.Document.FLAG_SUPPORTS_WRITE)!=0;
        }catch(Exception ex){return false;}
    }
    private void buttons(){
        choose.setEnabled(!busy);ai.setEnabled(!busy);setup.setEnabled(!busy);
        compare.setVisibility(enhancedPreview!=null&&!busy?View.VISIBLE:View.GONE);
        save.setVisibility(enhancedFile!=null&&!busy?View.VISIBLE:View.GONE);
        save.setEnabled(!saved);
        overwrite.setVisibility(enhancedFile!=null&&!busy&&hasChanges&&canOverwrite&&("image/jpeg".equals(mime)||"image/png".equals(mime))?View.VISIBLE:View.GONE);
        overwrite.setEnabled(!saved);
    }
    private void toggle(){
        if(enhancedPreview==null)return;
        showingOriginal=!showingOriginal;
        image.setImageBitmap(showingOriginal?originalPreview:enhancedPreview);
        compare.setText(showingOriginal?"Show enhanced":"Show original");
        details.setContentDescription(showingOriginal?"Showing original":"Showing enhanced");
    }
    private void process(Uri uri){
        busy=true;saved=false;selected=uri;showingOriginal=false;
        if(enhancedFile!=null)enhancedFile.delete();enhancedFile=null;
        image.setImageDrawable(null);
        if(originalPreview!=null)originalPreview.recycle();if(enhancedPreview!=null)enhancedPreview.recycle();
        originalPreview=null;enhancedPreview=null;details.setText("");status.setText("Opening photo…");compare.setText("Show original");buttons();
        final boolean useAi=ai.isChecked()&&hasToken();
        final String token=preferences.getString("token","");
        work.execute(()->{
            Bitmap full=null;Bitmap before=null;Bitmap after=null;File result=null;
            try {
                String type=getContentResolver().getType(uri);String name="Photo";long size=-1;
                try(Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
                    if(cursor!=null&&cursor.moveToFirst()){if(!cursor.isNull(0))name=cursor.getString(0);if(!cursor.isNull(1))size=cursor.getLong(1);}
                }catch(Exception ignored){}
                final String digest=digest(uri);
                // Decode at actual resolution, with EXIF orientation applied by ImageDecoder.
                full=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,source)->{
                    long pixels=(long)info.getSize().getWidth()*info.getSize().getHeight();
                    long max=Runtime.getRuntime().maxMemory();
                    if(pixels>Math.min(100_000_000L,(max-50*1024*1024L)/5L))throw new IllegalArgumentException("Photo is too large for available memory at full resolution.");
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);decoder.setMutableRequired(true);decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
                });
                int w=full.getWidth(),h=full.getHeight();
                before=scaledCopy(full,1200);
                Bitmap sample=scaledCopy(full,256);
                int[] px=new int[sample.getWidth()*sample.getHeight()];sample.getPixels(px,0,sample.getWidth(),0,0,sample.getWidth(),sample.getHeight());sample.recycle();
                PhotoMath.Plan plan=null;String mode;
                if(useAi){
                    ui(()->status.setText("Analysing photo with AI…"));
                    try{plan=fetchPlan(before,token);mode="AI";}
                    catch(Exception e){mode="Local (AI unavailable)";}
                }else mode="Local";
                if(plan==null)plan=PhotoMath.auto(px);
                final String modeText=mode; final PhotoMath.Plan selectedPlan=plan;
                if(plan.apply){
                    ui(()->status.setText("Applying adjustments at full resolution…"));
                    double mean=0;for(int p:px)mean+=PhotoMath.luma(p);mean/=px.length;
                    apply(full,plan,mean);
                }
                after=scaledCopy(full,1200);
                boolean png="image/png".equals(type);
                result=File.createTempFile("enhanced-",png?".png":".jpg",getCacheDir());
                if(!plan.apply && ("image/jpeg".equals(type)||png)){
                    try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(result)){
                        if(in==null)throw new IOException("Cannot read original");transfer(in,out);
                    }
                }else{
                    encode(full,result,png,96);
                    if(!png&&size>0){
                        // Keep high quality while avoiding unnecessary file-size inflation.
                        for(int quality:new int[]{94,92,90}){
                            if(result.length()<=size*1.25)break;
                            encode(full,result,false,quality);
                        }
                    }
                    if(!png&&"image/jpeg".equals(type))copyExif(uri,result);
                    BitmapFactory.Options check=new BitmapFactory.Options();
                    check.inJustDecodeBounds=true;BitmapFactory.decodeFile(result.getPath(),check);
                    if(check.outWidth!=w||check.outHeight!=h)throw new IOException("Enhanced dimensions differ from original");
                }
                final long bytes=result.length();
                final Bitmap finalBefore=before,finalAfter=after;final File finalResult=result;
                final String finalName=name, finalType=type;final long sourceBytes=size;
                full.recycle();full=null;
                ui(()->{
                    originalPreview=finalBefore;enhancedPreview=finalAfter;enhancedFile=finalResult;
                    mime=finalType;originalName=finalName;originalBytes=sourceBytes;width=w;height=h;sourceDigest=digest;hasChanges=selectedPlan.apply;
                    image.setImageBitmap(finalAfter);busy=false;
                    status.setText(modeText+" · "+(selectedPlan.apply?selectedPlan.reason:"Already looks balanced"));
                    details.setText(w+" × "+h+" px · "+formatBytes(sourceBytes)+" → "+formatBytes(bytes));buttons();
                });
            }catch(Exception|OutOfMemoryError e){
                if(full!=null)full.recycle();if(before!=null)before.recycle();if(after!=null)after.recycle();if(result!=null)result.delete();
                String reason=e.getMessage();ui(()->{busy=false;status.setText(reason==null?"Cannot process this photo at full resolution.":reason);buttons();});
            }
        });
    }
    private void encode(Bitmap full,File result,boolean png,int quality)throws IOException{
        try(OutputStream out=new FileOutputStream(result)){if(!full.compress(png?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,quality,out))throw new IOException("Could not encode photo");}
    }
    private String digest(Uri uri)throws Exception{
        java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");
        try(InputStream in=getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("Cannot read photo");
            byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)sha.update(buffer,0,n);
        }
        StringBuilder hex=new StringBuilder();for(byte b:sha.digest())hex.append(String.format(Locale.US,"%02x",b&255));return hex.toString();
    }
    private Bitmap scaledCopy(Bitmap source,int edge){
        double scale=Math.min(1.0,edge/(double)Math.max(source.getWidth(),source.getHeight()));
        Bitmap b=Bitmap.createScaledBitmap(source,Math.max(1,(int)Math.round(source.getWidth()*scale)),Math.max(1,(int)Math.round(source.getHeight()*scale)),true);
        return b==source?source.copy(Bitmap.Config.ARGB_8888,false):b;
    }
    private void apply(Bitmap b,PhotoMath.Plan p,double midpoint){
        int w=b.getWidth(),h=b.getHeight();int[] row=new int[w],lut=PhotoMath.lut(p,midpoint);
        for(int y=0;y<h;y++){b.getPixels(row,0,w,0,y,w,1);for(int x=0;x<w;x++)row[x]=PhotoMath.tone(row[x],lut,p.saturation);b.setPixels(row,0,w,0,y,w,1);}
        if(p.sharpness==1||w<3||h<3)return;
        int[] up=new int[w],center=new int[w],down=new int[w],out=new int[w];
        b.getPixels(up,0,w,0,0,w,1);b.getPixels(center,0,w,0,1,w,1);
        for(int y=1;y<h-1;y++){
            b.getPixels(down,0,w,0,y+1,w,1);out[0]=center[0];out[w-1]=center[w-1];
            for(int x=1;x<w-1;x++)out[x]=PhotoMath.sharpen(center[x],center[x-1],center[x+1],up[x],down[x],p.sharpness);
            b.setPixels(out,0,w,0,y,w,1);int[] old=up;up=center;center=down;down=old;
        }
    }
    private PhotoMath.Plan fetchPlan(Bitmap preview,String token) throws Exception{
        Bitmap small=scaledCopy(preview,1024);
        ByteArrayOutputStream data=new ByteArrayOutputStream();small.compress(Bitmap.CompressFormat.JPEG,85,data);small.recycle();
        byte[] jpg=data.toByteArray();
        HttpURLConnection c=(HttpURLConnection)new URL(ENDPOINT).openConnection();
        c.setInstanceFollowRedirects(false);c.setRequestMethod("POST");c.setConnectTimeout(10000);c.setReadTimeout(55000);
        c.setDoOutput(true);c.setFixedLengthStreamingMode(jpg.length);
        c.setRequestProperty("Content-Type","image/jpeg");c.setRequestProperty("Authorization","Bearer "+token);
        c.setRequestProperty("User-Agent","PhotoEnhancer/1.0");
        try{
            try(OutputStream o=c.getOutputStream()){o.write(jpg);}
            if(c.getResponseCode()!=200)throw new IOException("AI not available");
            ByteArrayOutputStream response=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){response.write(buf,0,n);if(response.size()>8192)throw new IOException("Invalid response");}}
            JSONObject outer=new JSONObject(response.toString("UTF-8"));if(!outer.getBoolean("ok"))throw new IOException("AI unavailable");
            JSONObject p=outer.getJSONObject("plan");return new PhotoMath.Plan(p.getBoolean("apply"),p.getDouble("gamma"),p.getDouble("brightness"),p.getDouble("contrast"),p.getDouble("saturation"),p.getDouble("sharpness"),p.getString("reason"));
        }finally{c.disconnect();}
    }
    private void copyExif(Uri source,File target){
        // Preserve ordinary capture metadata locally. The preview sent to AI has none.
        try(InputStream in=getContentResolver().openInputStream(source)){
            ExifInterface from=new ExifInterface(in),to=new ExifInterface(target.getPath());
            String[] tags={"DateTime","DateTimeOriginal","DateTimeDigitized","OffsetTime","OffsetTimeOriginal","OffsetTimeDigitized","Make","Model","FNumber","ExposureTime","PhotographicSensitivity","FocalLength","Flash","WhiteBalance","GPSLatitude","GPSLatitudeRef","GPSLongitude","GPSLongitudeRef","GPSAltitude","GPSAltitudeRef","GPSDateStamp","GPSTimeStamp"};
            for(String tag:tags){String value=from.getAttribute(tag);if(value!=null)try{to.setAttribute(tag,value);}catch(Exception ignored){}}
            to.setAttribute(ExifInterface.TAG_ORIENTATION,"1");to.saveAttributes();
        }catch(Exception ignored){}
    }
    private String formatBytes(long bytes){if(bytes<0)return "Unknown size";if(bytes<1024*1024)return String.format(Locale.US,"%.0f KB",bytes/1024.0);return String.format(Locale.US,"%.1f MB",bytes/(1024.0*1024));}
    private void ui(Runnable r){runOnUiThread(()->{if(!destroyed)r.run();});}
    private void transfer(InputStream input,OutputStream output)throws IOException{byte[] buf=new byte[65536];int n;while((n=input.read(buf))!=-1)output.write(buf,0,n);output.flush();}
    private long copyTo(Uri dest,File file)throws IOException{
        try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(dest,"rwt")){
            if(out==null)throw new IOException("Could not write photo");transfer(in,out);
        }
        long bytes=0;
        try(InputStream in=getContentResolver().openInputStream(dest)){if(in==null)throw new IOException("Could not verify saved photo");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)bytes+=n;}
        if(bytes!=file.length())throw new IOException("Saved photo could not be verified");return bytes;
    }
    private void saveCopy(){
        if(busy||enhancedFile==null||saved)return;
        busy=true;buttons();status.setText("Saving copy…");File file=enhancedFile;
        work.execute(()->{
            Uri destination=null;
            try{
                boolean png=file.getName().endsWith(".png");String stem=originalName.replaceFirst("\\.[^.]+$","");
                ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,stem+"_enhanced_"+System.currentTimeMillis()+(png?".png":".jpg"));
                values.put(MediaStore.Images.Media.MIME_TYPE,png?"image/png":"image/jpeg");values.put(MediaStore.Images.Media.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/Photo Enhance");values.put(MediaStore.Images.Media.IS_PENDING,1);
                destination=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);if(destination==null)throw new IOException("Could not create a gallery photo");
                copyTo(destination,file);
                ContentValues ready=new ContentValues();ready.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(destination,ready,null,null);
                ui(()->{busy=false;saved=true;status.setText("Saved a full-resolution copy in your gallery.");buttons();});
            }catch(Exception e){if(destination!=null)try{getContentResolver().delete(destination,null,null);}catch(Exception ignored){}ui(()->{busy=false;status.setText("Could not save copy. "+e.getMessage());buttons();});}
        });
    }
    private void askOverwrite(){
        if(busy||enhancedFile==null||!canOverwrite||saved)return;
        new AlertDialog.Builder(this).setTitle("Replace original?")
            .setMessage("This changes the selected photo in place. A backup is kept in this app's private storage in case the write fails. Save a copy instead if you want both photos.")
            .setNegativeButton("Cancel",null).setPositiveButton("Overwrite",(d,w)->requestOverwrite()).show();
    }
    private void requestOverwrite(){
        if(directWrite){doOverwrite(selected);return;}
        if(android.os.Build.VERSION.SDK_INT>=30&&mediaWriteUri!=null){
            try{
                PendingIntent consent=MediaStore.createWriteRequest(getContentResolver(),java.util.Collections.singletonList(mediaWriteUri));
                startIntentSenderForResult(consent.getIntentSender(),WRITE_REQUEST,null,0,0,0);
                return;
            }catch(Exception ignored){}
        }
        status.setText("This source doesn't allow overwrite. Save a copy instead.");
    }
    private void doOverwrite(Uri dest){
        busy=true;buttons();status.setText("Backing up original…");File file=enhancedFile;
        work.execute(()->{
            File backup=null;boolean ready=false;
            try{
                if(!digest(dest).equals(sourceDigest))throw new IOException("Original changed since selection");
                File folder=new File(getFilesDir(),"overwrite-backups");if(!folder.exists()&&!folder.mkdirs())throw new IOException("Could not make backup");
                backup=File.createTempFile("original-", "image/png".equals(mime)?".png":".jpg",folder);
                try(InputStream in=getContentResolver().openInputStream(dest);FileOutputStream out=new FileOutputStream(backup)){if(in==null)throw new IOException("Cannot read original");transfer(in,out);out.getFD().sync();}
                ready=backup.length()>0;if(!ready)throw new IOException("Original backup is empty");
                copyTo(dest,file);
                backup.delete();
                ui(()->{busy=false;saved=true;status.setText("Original replaced at full resolution.");buttons();});
            }catch(Exception e){
                boolean restored=false;
                if(ready)try{copyTo(dest,backup);restored=true;backup.delete();}catch(Exception ignored){}
                final String error=restored?"Overwrite failed; original restored.":ready?"Overwrite failed; original backup retained in app.":"Overwrite cancelled before modifying original.";
                ui(()->{busy=false;status.setText(error+" You can still save a copy.");buttons();});
            }
        });
    }
    @Override protected void onDestroy(){destroyed=true;super.onDestroy();work.shutdown();}
}
