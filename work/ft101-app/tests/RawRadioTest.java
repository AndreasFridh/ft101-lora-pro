package se.ft101.walktest;
public final class RawRadioTest {
 private static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  LocationExchange e=new LocationExchange("123456",true,42,10,3000);
  byte[] packet=e.ping(0,LocationExchange.Fix.unknown(1792756000L)).bytes;
  String hex=RawRadio.send(packet).substring(8);
  check(hex.length()==88);check(RawRadio.capable("+AP:CAP,1,44"));check(!RawRadio.capable("+AP:CAP,2,44"));
  check(RawRadio.start(7,1,867100000).equals("AP+START=5,1,867100000"));
  RawRadio.Reception r=RawRadio.receive("+AP:RX,44,-111,-7,"+hex);
  check(r!=null&&r.signal.rssi==-111&&r.signal.snr==-7&&LocationPacket.decode(r.packet).sequence==1);
  for(String line:new String[]{"debug +AP:RX,44,-111,-7,"+hex,"+AP:RX,43,-111,-7,"+hex,"+AP:RX,44,111,-7,"+hex,"+AP:RX,44,-111,41,"+hex,"+AP:RX,44,-111,-7,"+hex+"00","+AP:RX,44,-111,-7,"+hex.substring(2)+"00"})check(RawRadio.receive(line)==null);
  System.out.println("Raw AP interface checks passed: capability, exact frame/CRC, signed signals, malformed/debug rejection.");
 }
}
