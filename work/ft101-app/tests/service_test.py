"""Run production TestService with minimal Android/JSON boundary stubs.

No device, GPS, RF or Android lifecycle behavior is simulated by these stubs.
The test directly exercises serial routing, persistence and state transitions.
"""
from pathlib import Path
import os, subprocess

root=Path(__file__).parents[3]
app=root/'work/ft101-app'
out=root/'work/android-build/service-test'
out.mkdir(parents=True,exist_ok=True)
def jdk(name):
 home=os.environ.get('JAVA_HOME')
 return Path(home)/'bin'/(name+('.exe' if os.name=='nt' else '')) if home else name
stubs={
'org/json/JSONException.java':'public class JSONException extends Exception {}',
'android/os/IBinder.java':'public interface IBinder {}',
'android/os/Looper.java':'public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'public class Handler {public Handler(Looper l){} public void post(Runnable r){} public void postDelayed(Runnable r,long delay){} public void removeCallbacks(Runnable r){} public void removeCallbacksAndMessages(Object o){}}',
'android/os/SystemClock.java':'public class SystemClock {public static long now;public static long elapsedRealtime(){return now;}public static long elapsedRealtimeNanos(){return now*1000000;}}',
'android/os/Bundle.java':'public class Bundle {}',
'android/os/PowerManager.java':'public class PowerManager {public static int PARTIAL_WAKE_LOCK=1;public WakeLock newWakeLock(int flags,String name){return new WakeLock();}public static class WakeLock{boolean held;public boolean isHeld(){return held;}public void acquire(){held=true;}public void release(){held=false;}}}',
'android/content/Intent.java':'''import java.util.*;public class Intent {Map<String,Object> values=new HashMap<>();public Intent(){}public Intent(Object context,Class<?> cls){}public Intent(Intent i){values.putAll(i.values);}public Intent putExtra(String k,Object v){values.put(k,v);return this;}public String getAction(){return "";}public String getStringExtra(String k){return (String)values.get(k);}public int getIntExtra(String k,int d){return values.containsKey(k)?((Number)values.get(k)).intValue():d;}public long getLongExtra(String k,long d){return values.containsKey(k)?((Number)values.get(k)).longValue():d;}}''',
'android/content/SharedPreferences.java':'public class SharedPreferences {public String getString(String key,String value){return value;}public Editor edit(){return new Editor();}public static class Editor{public Editor putString(String key,String value){return this;}public void apply(){}}}',
'android/content/res/AssetManager.java':'public class AssetManager {public java.io.InputStream open(String p){return new java.io.ByteArrayInputStream(new byte[0]);}}',
'android/app/Service.java':'''import android.content.*;import android.content.res.AssetManager;import java.io.File;public class Service {public static final int MODE_PRIVATE=0,START_NOT_STICKY=2;public static final String LOCATION_SERVICE="location",POWER_SERVICE="power";public void onCreate(){}public void onDestroy(){}public void stopSelf(){}public void startForeground(int n,Notification note){}public SharedPreferences getSharedPreferences(String k,int mode){return new SharedPreferences();}public <T>T getSystemService(Class<T> t){return null;}public Object getSystemService(String t){return null;}public File getFilesDir(){return new File(".");}public AssetManager getAssets(){return new AssetManager();}}''',
'android/app/NotificationManager.java':'public class NotificationManager {public static int IMPORTANCE_LOW=1;public void createNotificationChannel(NotificationChannel c){}}',
'android/app/NotificationChannel.java':'public class NotificationChannel {public NotificationChannel(String id,String name,int level){}}',
'android/app/PendingIntent.java':'public class PendingIntent {public static int FLAG_IMMUTABLE=1,FLAG_UPDATE_CURRENT=2;public static PendingIntent getActivity(Object c,int i,android.content.Intent intent,int flags){return new PendingIntent();}}',
'android/app/Notification.java':'public class Notification {public static class Builder {public Builder(Object c,String s){}public Builder setSmallIcon(int i){return this;}public Builder setContentTitle(String s){return this;}public Builder setContentText(String s){return this;}public Builder setContentIntent(PendingIntent p){return this;}public Builder setOngoing(boolean b){return this;}public Notification build(){return new Notification();}}}',
'android/R.java':'public class R {public static class drawable{public static int ic_menu_mylocation=1;}}',
'android/location/LocationListener.java':'public interface LocationListener {}',
'android/location/LocationManager.java':'public class LocationManager {public static String GPS_PROVIDER="gps";public void requestLocationUpdates(String provider,long n,float d,LocationListener l){}public Location getLastKnownLocation(String p){return null;}public void removeUpdates(LocationListener l){}}',
'android/location/Location.java':'public class Location {public Location(Location l){}public long getElapsedRealtimeNanos(){return 0;}public double getLatitude(){return 0;}public double getLongitude(){return 0;}public float getAccuracy(){return 4;}public String getProvider(){return "gps";}public float distanceTo(Location l){return 0;}}',
'se/ft101/walktest/MainActivity.java':'public class MainActivity {}',
'org/json/JSONObject.java':'''import java.util.*;public class JSONObject {public static final Object NULL=new Object(){public String toString(){return "null";}};final Map<String,Object> values=new LinkedHashMap<>();public JSONObject put(String k,Object v){values.put(k,v);return this;}public long getLong(String k){return ((Number)values.get(k)).longValue();}public long optLong(String k,long d){Object v=values.get(k);return v instanceof Number?((Number)v).longValue():d;}public int optInt(String k){return optInt(k,0);}public int optInt(String k,int d){return (int)optLong(k,d);}public double optDouble(String k,double d){Object v=values.get(k);return v instanceof Number?((Number)v).doubleValue():d;}public boolean optBoolean(String k,boolean d){Object v=values.get(k);return v instanceof Boolean?(Boolean)v:d;}public boolean isNull(String k){return !values.containsKey(k)||values.get(k)==null||values.get(k)==NULL;}public String optString(String k,String d){return isNull(k)?d:String.valueOf(values.get(k));}public String toString(){StringBuilder b=new StringBuilder("{");for(Map.Entry<String,Object> e:values.entrySet()){if(b.length()>1)b.append(',');b.append('"').append(e.getKey()).append("\\\":");Object v=e.getValue();if(v instanceof String)b.append('"').append(v).append('"');else b.append(v);}return b.append('}').toString();}}''',
'org/json/JSONArray.java':'import java.util.*;public class JSONArray{final List<Object> values=new ArrayList<>();public JSONArray put(Object o){values.add(o);return this;}public int length(){return values.size();}public Object get(int i){return values.get(i);}public String toString(){return values.toString();}}',
}
files=[]
for name,source in stubs.items():
    p=out/name;p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+source,encoding='utf8');files.append(p)
sources=[app/'src/se/ft101/walktest'/f'{name}.java' for name in ['TestService','Protocol','PacketWindows','LocationPacket','LocationExchange','RawRadio','AndreasTest','SfPacket','SfTest','WalkHistory','LinkHealth']]
subprocess.run(list(map(str,[jdk('javac'),'-encoding','UTF-8','-d',out,*files,*sources,app/'tests/ServiceLifecycleTest.java'])),check=True)
subprocess.run(list(map(str,[jdk('java'),'-cp',out,'se.ft101.walktest.ServiceLifecycleTest'])),check=True)
