package se.ft101.walktest;
public final class RadioPacketTest {
 private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args){
  String ping="[Slave] Recv Ping Msg [1]: {53 49 4D 31 32 33 01 00 00 00 00 00 58 D1 47 FD F8 74 C4 00 01 32 }, Rssi = 4, Snr = 13";
  RadioPacket p=RadioPacket.parse(ping);check(p!=null&&p.ping&&p.sent==1&&p.received==0,"synthetic Ping");check(p.rssi==-4&&p.snr==13,"individual signal");check(Math.abs(p.latitude-12.875)<1e-8&&Math.abs(p.longitude+45.625)<1e-8,"peer coordinates");
  String pong="[Master] Recv Pong Msg [4]: {53 49 4D 31 32 33 04 00 04 00 04 0D 58 D1 47 FD F8 74 C4 00 00 FE }, Rssi = 5, Snr = 13";
  p=RadioPacket.parse(pong);check(p!=null&&!p.ping&&p.received==4&&p.rssi==-5&&p.peerRssi==-4,"synthetic Pong and peer report");
  check(RadioPacket.parse(ping.replace("01 32","01 33"))==null,"corrupt CRC");check(RadioPacket.parse("at send[200]:"+ping)==null,"embedded echo");check(RadioPacket.parse(ping.replace("Slave","Master"))==null,"role mismatch");check(RadioPacket.parse(ping.replace("Rssi = 4","Rssi = 151"))==null,"signal bounds");check(RadioPacket.parse(ping.replace("01 32","32"))==null,"truncated packet");
  System.out.println("Radio packet tests passed: synthetic Ping/Pong, individual RSSI, peer coordinates, CRC and role validation");
 }
}
