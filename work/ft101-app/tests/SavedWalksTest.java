package se.ft101.walktest;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Comparator;
import java.util.stream.Stream;
import org.json.*;

/** Run with Android's JSON implementation on the host. */
public final class SavedWalksTest {
 private static void check(boolean pass,String detail){if(!pass)throw new AssertionError(detail);}
 public static void main(String[] args)throws Exception{
  Path dir=Files.createTempDirectory("ft101-saved-walk");
  try{
   String name="walk-20261222-120000-001.csv";
   Files.createFile(dir.resolve(name));
   WalkHistory live=new WalkHistory();
   int n=100003,limit=WalkHistory.LIMIT,last=(n-1)/limit*limit,contact=1328;
   try(BufferedWriter log=Files.newBufferedWriter(dir.resolve(name.replace(".csv",".jsonl")),StandardCharsets.UTF_8)){
    for(int i=0;i<n;i++){
     JSONObject record=new JSONObject().put("id",i).put("time",1700000000000L+10000L*i)
      .put("sfMode","sweep").put("sf",7+i%6).put("complete",true).put("rxReceived",i<=contact&&i%2==0)
      .put("label",i==contact?"Signal: −95 dBm":"")
      .put("txReplyConfirmed",i<=contact&&i%3==0).put("rxRssi",i==contact?0:-95).put("protocolMode","andreas")
      .put("signalSource","individual_packet").put("interval",10);
     live.add(record);
     log.write(record.toString());log.newLine();
    }
   }
   check(live.count()==n,"live count stays monotonic after eviction");
   JSONArray retained=live.after(0,n);
   check(retained.length()==limit&&retained.getJSONObject(0).getInt("id")==n-limit,"old live rows evicted");
   check(live.after(n-4,n-2).length()==2&&live.after(n,n).length()==0,"cursor reads only the requested completions");
   SavedWalks.Library library=new SavedWalks.Library();
   JSONObject latest=library.page(dir.toFile(),name,-1),before=library.page(dir.toFile(),name,last-limit);
   JSONObject jump=library.page(dir.toFile(),name,-2);
   check(jump.getLong("focus")==contact&&jump.getLong("start")==contact/limit*limit,"contact jump seeks to the correct distant page");
   JSONObject contactRow=jump.getJSONArray("rows").getJSONObject(contact%limit);
   check(contactRow.getInt("id")==contact&&contactRow.getString("label").equals("Signal: −95 dBm")&&contactRow.getInt("rxRssi")==0,"UTF-8 indexed seeks and zero dBm stay lossless");
   check(jump.getJSONArray("sfResults").getJSONObject(contact%6).getDouble("rssi")==0,"last valid RSSI includes zero");
   Files.write(dir.resolve(name.replace(".csv",".events.jsonl")),
    "{\"event\":\"ended\",\"detail\":\"Stopped by user\"}\n".getBytes(StandardCharsets.UTF_8));
   check(library.page(dir.toFile(),name,-1).getString("ended").equals("Stopped by user"),"latest stop event is displayed independently of the measurement index");
   check(latest.getLong("count")==n&&latest.getLong("start")==last,"latest page is aligned to the start of the test");
   check(latest.getJSONArray("rows").length()==n-last&&before.getJSONArray("rows").length()==limit,"pages fit the display limit");
   check(before.getJSONArray("rows").getJSONObject(limit-1).getInt("id")==last-1,"all rows are reachable with no gap");
   JSONArray results=latest.getJSONArray("sfResults");
   long sum=0;
   for(int i=0;i<6;i++)sum+=results.getJSONObject(i).getLong("total");
   check(sum==n&&results.toString().equals(live.sf.json().toString()),"live and saved summaries cover the full run");
   check(SavedWalks.list(dir.toFile()).getJSONObject(0).getLong("count")==n,"saved list reports the full count");
   JSONObject fixture=new JSONObject(new String(Files.readAllBytes(Paths.get(args[0])),StandardCharsets.UTF_8));
   write(dir.resolve(name.replace(".csv",".jsonl")),fixture.getJSONArray("rows"));
   write(dir.resolve(name.replace(".csv",".raw.jsonl")),fixture.getJSONArray("raw"));
   JSONObject replaced=library.page(dir.toFile(),name,0);
   check(replaced.getLong("count")==fixture.getJSONArray("rows").length(),"changing the log invalidates cached offsets");
   JSONArray recovered=replaced.getJSONArray("rows");
   int evidence=0;
   for(int i=0;i<recovered.length();i++){
    JSONObject row=recovered.getJSONObject(i);
    if(!row.isNull("rxRssi")){check(row.getBoolean("rxReceived"),"legacy misses cannot borrow stale readings");evidence++;}
   }
   check(recovered.length()==fixture.getJSONArray("rows").length()&&evidence>0,"legacy signal replay is preserved");
   System.out.println("Long-log checks passed: "+n+" rows, exact totals, bounded live history, adjacent saved pages and legacy signal recovery.");
  }finally{
   try(Stream<Path> paths=Files.walk(dir)){
    for(Path p:(Iterable<Path>)paths.sorted(Comparator.reverseOrder())::iterator)Files.delete(p);
   }
  }
 }
 private static void write(Path file,JSONArray rows)throws Exception{
  try(BufferedWriter out=Files.newBufferedWriter(file,StandardCharsets.UTF_8)){
   for(int i=0;i<rows.length();i++){out.write(rows.getJSONObject(i).toString());out.newLine();}
  }
 }
}
