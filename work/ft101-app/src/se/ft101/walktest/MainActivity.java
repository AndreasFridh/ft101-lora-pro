package se.ft101.walktest;
import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageManager;import android.net.Uri;import android.os.*;import android.webkit.*;import android.location.*;import java.io.*;import java.util.concurrent.*;import org.json.*;

public class MainActivity extends Activity {
 private WebView web;private Handler h=new Handler();private String export="";private OfflineMaps offline;private Boolean mapNetwork;
 private final ExecutorService savedWorker=Executors.newSingleThreadExecutor();
 private Future<?> savedWork;
 private final SavedWalks.Library walks=new SavedWalks.Library();
 private LocationManager mapLocations;private volatile Location mapFix;private boolean visible;
 private final LocationListener mapListener=new LocationListener(){public void onLocationChanged(Location l){if(LocationManager.GPS_PROVIDER.equals(l.getProvider()))mapFix=new Location(l);}public void onProviderEnabled(String p){}public void onProviderDisabled(String p){}public void onStatusChanged(String p,int s,Bundle b){}};
 private static double mapAge(Location l){return Math.max(0,(SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos())/1e9);}
 private Location lastMapFix(){try{if(mapLocations==null)mapLocations=(LocationManager)getSystemService(LOCATION_SERVICE);Location gps=mapLocations.getLastKnownLocation(LocationManager.GPS_PROVIDER),cached=mapFix;if(cached!=null&&(gps==null||cached.getElapsedRealtimeNanos()>gps.getElapsedRealtimeNanos()))gps=cached;return gps!=null?gps:mapLocations.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);}catch(Exception e){return mapFix;}}
 private JSONObject mapLocationJson(){JSONObject j=new JSONObject();try{Location l=lastMapFix();if(l!=null){j.put("lat",l.getLatitude());j.put("lon",l.getLongitude());j.put("accuracy",l.hasAccuracy()?l.getAccuracy():JSONObject.NULL);j.put("gpsAge",mapAge(l));j.put("gpsFresh",LocationManager.GPS_PROVIDER.equals(l.getProvider())&&mapAge(l)<=10);}}catch(Exception ignored){}return j;}
 private String mapSnapshot(String raw){try{JSONObject j=new JSONObject(raw),gps=mapLocationJson();if(gps.has("lat")&&(!j.has("lat")||j.isNull("lat")||gps.optDouble("gpsAge",Double.MAX_VALUE)<j.optDouble("gpsAge",Double.MAX_VALUE))){for(String key:new String[]{"lat","lon","accuracy","gpsAge","gpsFresh"})j.put(key,gps.get(key));}return j.toString();}catch(Exception e){return raw;}}
 private void startMapGps(){try{if(!visible||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return;lastMapFix();mapLocations.removeUpdates(mapListener);mapLocations.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000,3,mapListener);}catch(Exception ignored){}}
 protected void onResume(){super.onResume();visible=true;startMapGps();h.post(update);}
 protected void onPause(){visible=false;h.removeCallbacks(update);if(mapLocations!=null)mapLocations.removeUpdates(mapListener);super.onPause();}
 public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);startMapGps();}
 public void onCreate(Bundle s){super.onCreate(s);offline=OfflineMaps.get(this);getWindow().setStatusBarColor(0xff102335);getWindow().setNavigationBarColor(0xff102335);WebView.setWebContentsDebuggingEnabled((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0);web=new WebView(this);setContentView(web);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);web.getSettings().setAllowFileAccess(true);web.getSettings().setAllowContentAccess(false);web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.addJavascriptInterface(new Bridge(),"Android");web.setWebViewClient(new WebViewClient(){
  public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();String path=u.getPath();if("app.ft101.invalid".equals(u.getHost())&&path!=null)try{String p=path.substring(1);if(p.contains(".."))return null;if(p.startsWith("terrain/")){String[] a=p.split("/");return new WebResourceResponse("image/png",null,offline.terrain(a[1],Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4].replace(".png",""))));}String t=p.endsWith("js")?"application/javascript":p.endsWith("css")?"text/css":p.endsWith("png")?"image/png":"text/html";return new WebResourceResponse(t,"UTF-8",getAssets().open(p.isEmpty()?"index.html":p));}catch(Exception e){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}return null;}
  public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !"app.ft101.invalid".equals(r.getUrl().getHost())&&!r.getUrl().toString().startsWith("file:///android_asset/")&&!"about:blank".equals(r.getUrl().toString());}
 });web.getSettings().setUserAgentString(web.getSettings().getUserAgentString()+" FT101LoRaPro (+https://github.com/AndreasFridh/ft101-lora-pro)");updateMapCache();web.loadUrl("file:///android_asset/index.html");if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},1);}
 private boolean mapOnline(){try{android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);android.net.NetworkCapabilities nc=cm.getNetworkCapabilities(cm.getActiveNetwork());return nc!=null&&nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);}catch(Exception e){return false;}}
 private void updateMapCache(){boolean available=mapOnline();if(mapNetwork==null||mapNetwork!=available){mapNetwork=available;web.getSettings().setCacheMode(available?WebSettings.LOAD_DEFAULT:WebSettings.LOAD_CACHE_ELSE_NETWORK);}}
 private Runnable update=new Runnable(){public void run(){if(!visible)return;updateMapCache();TestService t=TestService.live;String j=mapSnapshot(t==null?"{\"message\":\"Ready\",\"connected\":false,\"running\":false,\"warning\":\"\"}":t.snapshot());web.evaluateJavascript("window.render&&window.render("+j+")",null);h.postDelayed(this,t==null?1000:t.refreshMillis());}};
 private void warning(String text){web.evaluateJavascript("showWarning("+JSONObject.quote(text)+")",null);}
 private long settingNumber(JSONObject j,String key,String label,long min,long max)throws Exception{double n;try{n=j.getDouble(key);}catch(Exception e){throw new IllegalArgumentException(label+" is missing or is not a number.");}if(!Double.isFinite(n)||n!=Math.rint(n)||n<min||n>max)throw new IllegalArgumentException(label+" must be a whole number from "+min+" to "+max+".");return (long)n;}
 private void service(String a){Intent i=new Intent(this,TestService.class).setAction(a);startForegroundService(i);}
 private void loadSaved(int request,String callback,Callable<String> scan){
  runOnUiThread(()->{
   if(isDestroyed())return;
   if(savedWork!=null)savedWork.cancel(true);
   savedWork=savedWorker.submit(()->{
    String payload;
    try{payload=scan.call();}catch(Exception e){payload="null";}
    if(Thread.currentThread().isInterrupted())return;
    String js="window."+callback+"&&window."+callback+"("+request+","+payload+")";
    runOnUiThread(()->{if(!isDestroyed()&&web!=null)web.evaluateJavascript(js,null);});
   });
  });
 }
 class Bridge {
  @JavascriptInterface public String mapLocation(){return mapLocationJson().toString();}
  @JavascriptInterface public void listSaved(int request){loadSaved(request,"showSavedTests",()->{TestService service=TestService.live;return walks.list(getFilesDir(),service==null?"":service.activeFile()).toString();});}
  @JavascriptInterface public void readSaved(int request,String name,long start){loadSaved(request,"showSavedPage",()->walks.page(getFilesDir(),name,start).toString());}
  @JavascriptInterface public void searchPlaces(String query){PlaceSearch.get().search(query,mapOnline());}
  @JavascriptInterface public String placeSearchStatus(){return PlaceSearch.get().status();}
  @JavascriptInterface public void dismissKeyboard(){runOnUiThread(()->{android.view.inputmethod.InputMethodManager im=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);im.hideSoftInputFromWindow(web.getWindowToken(),0);});}
  @JavascriptInterface public boolean mapOnline(){return MainActivity.this.mapOnline();}
  @JavascriptInterface public void downloadMap(String area){offline.download(area);}
  @JavascriptInterface public void cancelMap(){offline.cancel();}
  @JavascriptInterface public String mapStatus(){return offline.status();}
  @JavascriptInterface public String mapAreas(){return offline.areas();}
  @JavascriptInterface public String selectMap(String id){return offline.select(id);}
  @JavascriptInterface public void connect(){runOnUiThread(()->{if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){warning("Precise location permission is required to connect and start the test.");requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},1);return;}service("connect");});}
  @JavascriptInterface public void start(String raw){runOnUiThread(()->{try{JSONObject j=new JSONObject(raw);String mode=j.optString("protocolMode","milesight");if(!"milesight".equals(mode)&&!"andreas".equals(mode))throw new IllegalArgumentException("Select a supported protocol.");String sfMode=j.optString("sfMode","fixed");if(!java.util.Arrays.asList("fixed","sweep","adaptive").contains(sfMode)||!sfMode.equals("fixed")&&!mode.equals("andreas"))throw new IllegalArgumentException("SF Sweep and Adaptive SF require Andreas Mode on both phones.");int sfStep=sfMode.equals("fixed")?10:(int)settingNumber(j,"sfStep","SF step (seconds)",10,120);String kit=j.optString("kit","");int role=(int)settingNumber(j,"role","Role",0,1),sf=(int)settingNumber(j,"sf","Spreading factor",7,12),power=(int)settingNumber(j,"power","Power index",0,7),interval=(int)settingNumber(j,"interval","Packet interval (seconds)",1,3600);long frequency=settingNumber(j,"frequency","Frequency (Hz)",863000000,870000000);Protocol.start(kit,role,sf,power,frequency,0,0,interval);if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){warning("Precise location permission is required to start the test.");requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},1);return;}Intent i=new Intent(MainActivity.this,TestService.class).setAction("start");i.putExtra("protocolMode",mode);i.putExtra("sfMode",sfMode);i.putExtra("sfStep",sfStep);i.putExtra("linkLoss",j.optString("linkLoss","continue"));i.putExtra("kit",kit);i.putExtra("role",role);i.putExtra("sf",sf);i.putExtra("power",power);i.putExtra("frequency",frequency);i.putExtra("interval",interval);startForegroundService(i);}catch(Exception e){warning(e.getMessage()==null?"Settings contain missing or invalid values.":e.getMessage());}});}
  @JavascriptInterface public void stop(){runOnUiThread(()->service("stop"));}
  @JavascriptInterface public void disconnect(){runOnUiThread(()->service("disconnect"));}
  @JavascriptInterface public String historyAfter(String file,long after,long through){TestService t=TestService.live;return t==null?"[]":t.historyAfter(file,after,through);}
  @JavascriptInterface public void save(String name){runOnUiThread(()->{if(!name.matches("walk-[0-9-]+\\.csv"))return;export=name;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/csv").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name);startActivityForResult(i,5);});}
  @JavascriptInterface public void share(String name){runOnUiThread(()->{if(!name.matches("walk-[0-9-]+\\.csv"))return;Intent i=new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM,Uri.parse("content://se.ft101.walktest.exports/"+name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Share walk test"));});}
 }
 protected void onActivityResult(int r,int c,Intent i){super.onActivityResult(r,c,i);if(r==5&&c==RESULT_OK&&i!=null)try(InputStream in=new FileInputStream(new File(getFilesDir(),export));OutputStream out=getContentResolver().openOutputStream(i.getData())){byte[] b=new byte[8192];int n;while((n=in.read(b))>0)out.write(b,0,n);web.evaluateJavascript("alert('CSV saved')",null);}catch(Exception e){web.evaluateJavascript("alert('Could not save CSV')",null);}}
 protected void onDestroy(){h.removeCallbacks(update);savedWorker.shutdownNow();web.destroy();web=null;super.onDestroy();}
}
