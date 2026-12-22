package se.ft101.walktest;

import java.util.ArrayDeque;
import org.json.*;

/** A bounded copy for the live display. CSV/JSONL are the complete records. */
final class WalkHistory {
 static final int LIMIT=240;
 private final ArrayDeque<JSONObject> rows=new ArrayDeque<>(LIMIT);
 private long count;
 final SfResults sf=new SfResults();

 long count(){return count;}
 void add(JSONObject row){
  if(rows.size()==LIMIT)rows.removeFirst();
  rows.addLast(row);
  count++;
  sf.add(row);
 }
 JSONArray after(long after,long through){
  long index=count-rows.size();
  JSONArray result=new JSONArray();
  for(JSONObject row:rows){if(index>=through)break;if(index++>=after)result.put(row);}
  return result;
 }

 static final class SfResults {
  private final long[] total=new long[6], rx=new long[6], tx=new long[6], time=new long[6];
  private final double[] rssi=new double[6], snr=new double[6];
  private boolean enabled;
  SfResults(){java.util.Arrays.fill(rssi,Double.NaN);java.util.Arrays.fill(snr,Double.NaN);}
  void add(JSONObject row){
   if("fixed".equals(row.optString("sfMode","fixed")))return;
   int i=row.optInt("sf",0)-7;
   if(i<0||i>=6||!row.optBoolean("complete",false))return;
   enabled=true;
   if(row.optInt("role")==1&&!row.optBoolean("txSent",true)&&!row.optBoolean("rxReceived",false))return;
   total[i]++;
   if(row.optBoolean("txReplyConfirmed",false))tx[i]++;
   if(row.optBoolean("rxReceived",false)){
    rx[i]++;
    long at=row.optLong("time",0);
    double dbm=row.optDouble("rxRssi",Double.NaN);
    if(Double.isFinite(dbm)&&dbm>=-150&&dbm<=0&&at>=time[i]){
     time[i]=at;rssi[i]=dbm;snr[i]=row.optDouble("rxSnr",Double.NaN);
    }
   }
  }
  JSONArray json()throws JSONException{
   JSONArray result=new JSONArray();
   if(enabled)for(int i=0;i<6;i++){
    JSONObject row=new JSONObject();
    row.put("total",total[i]).put("rx",rx[i]).put("tx",tx[i]);
    row.put("rssi",Double.isFinite(rssi[i])?(Object)rssi[i]:JSONObject.NULL);
    row.put("snr",Double.isFinite(snr[i])?(Object)snr[i]:JSONObject.NULL);
    result.put(row);
   }
   return result;
  }
 }
}
