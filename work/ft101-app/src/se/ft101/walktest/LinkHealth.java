package se.ft101.walktest;

/** Distinguishes peer packets from radio/UART activity or GPS fixes. Time is monotonic. */
final class LinkHealth {
 private long started=-1, last=-1, limit;
 private String state="waiting";

 void start(long now,long limit){
  this.started=now;this.limit=limit;last=-1;state="waiting";
 }
 String seen(long now){
  if(started<0)return null;
  last=now;
  if("linked".equals(state))return null;
  String event="lost".equals(state)?"link_restored":"link_established";
  state="linked";return event;
 }
 boolean check(long now){
  if(started<0||"lost".equals(state)||now-Math.max(started,last)<limit)return false;
  state="lost";return true;
 }
 String state(){return state;}
 boolean lost(){return "lost".equals(state);}
 long silence(long now){return started<0?0:Math.max(0,now-Math.max(started,last));}
 boolean everLinked(){return last>=0;}
}
