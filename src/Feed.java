package local.quest.relay;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
class Feed implements Closeable {
 final String key;
 final ServerSocket server=new ServerSocket();
 final Semaphore slots=new Semaphore(5);
 volatile boolean live=true;
 volatile long count,last;
 volatile String status="Waiting for video";
 private byte[] latest;
 private final byte[] frame=new byte[1024*1024];
 int n,prev;
 Feed(int port,String key)throws IOException{
  this.key=key;
  server.setReuseAddress(true);
  server.bind(new InetSocketAddress(port));
  new Thread(()->{
   while(live)try{
    Socket s=server.accept();
    if(slots.tryAcquire())new Thread(()->serve(s)).start();else s.close();
   }catch(IOException e){break;}
  }).start();
 }
 synchronized byte[] snapshot(){
  return live && System.nanoTime()-last<2000000000L ? latest : null;
 }
 void push(byte[] b,int len){
  for(int i=0;i<len;i++){
   int x=b[i]&255;
   if(n==0){
    if(prev==255&&x==216){frame[0]=-1;frame[1]=-40;n=2;}
   }else{
    frame[n++]=b[i];
    if(prev==255&&x==217){
     synchronized(this){latest=java.util.Arrays.copyOf(frame,n);last=System.nanoTime();count++;notifyAll();}
     n=0;
    }else if(n==frame.length)n=0;
   }
   prev=x;
  }
 }
 void serve(Socket s){
  try(Socket client=s){
   client.setTcpNoDelay(true);client.setSoTimeout(4000);
   InputStream in=client.getInputStream();
   ByteArrayOutputStream req=new ByteArrayOutputStream();
   int end=0;
   while(end!=0x0d0a0d0a){int x=in.read();if(x<0||req.size()>8192)return;req.write(x);end=(end<<8)|x;}
   OutputStream o=client.getOutputStream();
   String r=req.toString("US-ASCII");
   boolean snap=r.startsWith("GET /jpg ")||r.startsWith("GET /"+key+"/jpg ");
   if(!snap&&!r.startsWith("GET / ")&&!r.startsWith("GET /"+key+" ")){o.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n".getBytes());return;}
   String head="HTTP/1.1 200 OK\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Type: ";
   if(!snap)o.write((head+"multipart/x-mixed-replace; boundary=quest\r\n\r\n").getBytes());
   byte[] sent=null;
   while(live){
    synchronized(this){
     if(latest==sent||System.nanoTime()-last>2000000000L)wait(3000);
     if(!live||latest==sent||System.nanoTime()-last>2000000000L)return;
     sent=latest;
    }
    o.write(((snap?head:"--quest\r\nContent-Type: ")+"image/jpeg\r\nContent-Length: "+sent.length+"\r\n\r\n").getBytes());
    o.write(sent);if(snap)return;
    o.write(13);o.write(10);
   }
  }catch(Exception ignored){}finally{slots.release();}
 }
 public synchronized void close(){
  live=false;notifyAll();try{server.close();}catch(Exception ignored){}
 }
}
