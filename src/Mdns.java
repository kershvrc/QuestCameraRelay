package local.quest.relay;
import java.net.*;
import java.io.*;
import java.util.*;
import android.net.wifi.WifiManager;
import android.content.Context;
class Mdns implements Closeable {
 static final String HOST="questcam.local";
 volatile boolean done;
 volatile MulticastSocket socket;
 WifiManager.MulticastLock lock;
 Mdns(Context c){
  new Thread(()->{
   try{
    lock=c.getSystemService(WifiManager.class).createMulticastLock("questcam");
    lock.acquire();
    while(!done){
     try{listen();}catch(Exception e){android.util.Log.w("QuestMDNS",e.toString());Thread.sleep(4000);}
    }
   }catch(Exception e){android.util.Log.w("QuestMDNS",e.toString());}
   finally{if(lock!=null&&lock.isHeld())lock.release();}
  }).start();
 }
 void listen()throws Exception{
  NetworkInterface net=NetworkInterface.getByName("wlan0");
  InetAddress addr=null;
  for(InetAddress ip:Collections.list(net.getInetAddresses()))if(ip instanceof Inet4Address)addr=ip;
  if(addr==null)throw new IOException("No Wi-Fi address");
  InetAddress group=InetAddress.getByName("224.0.0.251");
  try(MulticastSocket s=new MulticastSocket(null)){
   socket=s;s.setReuseAddress(true);s.bind(new InetSocketAddress(5353));
   s.setNetworkInterface(net);s.setTimeToLive(255);s.setSoTimeout(5000);
   s.joinGroup(new InetSocketAddress(group,5353),net);
   byte[] buf=new byte[2048];
   packets: while(!done){
    DatagramPacket q=new DatagramPacket(buf,buf.length);
    try{s.receive(q);}catch(SocketTimeoutException e){
     if(!net.equals(NetworkInterface.getByInetAddress(addr)))return;
     continue;
    }
    int end=q.getLength();
    if(end<17||(buf[2]&128)!=0||!q.getAddress().isSiteLocalAddress())continue;
    int p=12;
    for(int i=0;i<(buf[5]&255)&&p<end;i++){
     StringBuilder name=new StringBuilder();
     while(p<end&&buf[p]!=0){
      int n=buf[p++]&255;
      if(n>63||p+n>=end)continue packets;
      if(name.length()>0)name.append('.');
      name.append(new String(buf,p,n,"US-ASCII"));p+=n;
     }
     if(p+5>end)break;
     int type=(buf[p+1]&255)*256+(buf[p+2]&255);
     boolean legacy=q.getPort()!=5353,uni=legacy||(buf[p+3]&128)!=0;
     p+=5;
     if(!HOST.equalsIgnoreCase(name.toString())||(type!=1&&type!=255))continue;
     ByteArrayOutputStream raw=new ByteArrayOutputStream();
     DataOutputStream o=new DataOutputStream(raw);
     o.writeShort(legacy?((buf[0]&255)<<8)|(buf[1]&255):0);o.writeShort(0x8400);
     o.writeShort(legacy?1:0);o.writeShort(1);o.writeInt(0);
     if(legacy){writeName(o);o.writeShort(type);o.writeShort(1);}
     writeName(o);o.writeShort(1);o.writeShort(legacy?1:32769);o.writeInt(10);o.writeShort(4);o.write(addr.getAddress());
     s.send(new DatagramPacket(raw.toByteArray(),raw.size(),uni?q.getAddress():group,uni?q.getPort():5353));
     break;
    }
   }
  }
 }
 static void writeName(DataOutputStream o)throws IOException{
  for(String l:HOST.split("[.]")){o.writeByte(l.length());o.writeBytes(l);}o.writeByte(0);
 }
 public void close(){done=true;if(socket!=null)socket.close();}
}

