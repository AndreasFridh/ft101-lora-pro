package se.ft101.walktest;

import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Explicit, cached place searches. No autocomplete requests. */
public final class PlaceSearch {
 private static final PlaceSearch INSTANCE=new PlaceSearch();
 public static PlaceSearch get(){return INSTANCE;}
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final Map<String,String> cache=new LinkedHashMap<String,String>(24,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>20;}};
 private volatile String status="{\"busy\":false,\"message\":\"\",\"results\":[]}";
 private boolean busy;private long lastRequest;
 public String status(){return status;}
 private void publish(boolean loading,String query,String message,String results){try{status=new JSONObject().put("busy",loading).put("query",query).put("message",message).put("warning",!loading&&!message.isEmpty()&&!message.equals("Results")&&!message.equals("No results")?message:"").put("results",new JSONArray(results)).toString();}catch(Exception ignored){}}
 public synchronized void search(String raw,boolean online){
  if(busy)return;String query=raw==null?"":raw.trim().replaceAll("\\s+"," ");
  if(query.length()<2||query.length()>160){publish(false,query,"Enter 2–160 characters", "[]");return;}
  String key=query.toLowerCase(Locale.ROOT);String saved=cache.get(key);
  if(saved!=null){publish(false,query,"Results",saved);return;}
  if(!online){publish(false,query,"Offline","[]");return;}
  busy=true;publish(true,query,"Searching…","[]");
  worker.execute(()->{try{
   long delay=1100-(SystemClock.elapsedRealtime()-lastRequest);if(delay>0)Thread.sleep(delay);lastRequest=SystemClock.elapsedRealtime();
   HttpURLConnection c=(HttpURLConnection)new URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&accept-language=en&q="+URLEncoder.encode(query,"UTF-8")).openConnection();
   c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestProperty("User-Agent","FT101LoRaPro/0.4.1 Android personal field-test map search");
   JSONArray results=new JSONArray();
   try{int code=c.getResponseCode();if(code==429)throw new IOException("Search busy");if(code!=200)throw new IOException("Place search returned HTTP "+code+". Try again later.");
    try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))>0){if(out.size()+n>512*1024)throw new IOException("Search response too large");out.write(b,0,n);}JSONArray source=new JSONArray(out.toString("UTF-8"));
     for(int i=0;i<source.length();i++){JSONObject p=source.getJSONObject(i);double lat=p.getDouble("lat"),lon=p.getDouble("lon");if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>80||Math.abs(lon)>180)continue;results.put(new JSONObject().put("name",p.optString("display_name",query)).put("lat",lat).put("lon",lon));}
    }
   }finally{c.disconnect();}
   String text=results.toString();synchronized(this){cache.put(key,text);}publish(false,query,results.length()==0?"No results":"Results",text);
  }catch(Exception e){publish(false,query,e instanceof IOException?e.getMessage():"Search failed","[]");}finally{synchronized(this){busy=false;}}});
 }
}
