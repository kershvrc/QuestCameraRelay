package local.quest.relay;
import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import com.hoho.android.usbserial.driver.*;
import java.io.*;
import java.net.*;
public class Relay extends Service {
 static volatile Feed[] running;
 static volatile String error="";
 Mdns mdns;
 Feed[] feeds=new Feed[3];
 public android.os.IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent i,int flags,int id){
  NotificationManager nm=getSystemService(NotificationManager.class);
  nm.createNotificationChannel(new NotificationChannel("relay","Camera relay",2));
  int types=0;
  for(int k=0;k<3;k++){
   String src=i.getStringExtra("s"+k);
   if(src!=null)types|=src.startsWith("camera:") ?
    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA :
    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
  }
  startForeground(1,new Notification.Builder(this,"relay").setSmallIcon(android.R.drawable.ic_menu_camera)
   .setContentTitle("Camera relay active").setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE)).build(),android.os.Build.VERSION.SDK_INT>=30?types:android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
  if(running!=null)return START_NOT_STICKY;
  error="";
  try{
   for(int k=0;k<3;k++){
    String src=i.getStringExtra("s"+k);
    if(src==null)continue;
    Feed f=feeds[k]=new Feed(8081+k,i.getStringExtra("key"));
    int speed=i.getIntExtra("b"+k,3000000);
    new Thread(()->read(f,src,speed)).start();
   }
   mdns=new Mdns(this);
   running=feeds;
  }catch(Exception e){error=e.toString();stopSelf();}
  return START_NOT_STICKY;
 }
 void read(Feed f,String src,int speed){
  byte[] buf=new byte[16384];
  while(f.live){
   f.discard();
   try{
    if(src.startsWith("camera:")){
     AndroidCamera.capture(this,src.substring(7),f);
     return;
    }else if(src.startsWith("http")){
     HttpURLConnection c=(HttpURLConnection)CameraDiscovery.resolve(new URL(src)).openConnection();
     c.setConnectTimeout(4000);c.setReadTimeout(4000);
     try(InputStream in=c.getInputStream()){
      f.status="HTTP";int len;
      while(f.live&&(len=in.read(buf))>0)f.push(buf,len);
     }finally{c.disconnect();}
    }else{
     UsbManager m=getSystemService(UsbManager.class);
     UsbDevice dev=m.getDeviceList().get(src);
     if(dev==null)throw new IOException("USB detached. Stop and rescan.");
     if(speed==0&&Video.stream(dev)!=null){Video.run(m,dev,f);return;}
     if(speed==0)speed=3000000;
     UsbSerialDriver d=UsbSerialProber.getDefaultProber().probeDevice(dev);
     if(d==null)d=new CdcAcmSerialDriver(dev);
     UsbDeviceConnection conn=m.openDevice(dev);
     if(conn==null)throw new IOException("USB access denied");
     try(UsbSerialPort port=d.getPorts().get(0)){
      port.open(conn);port.setParameters(speed,8,1,0);
      try{port.setDTR(true);}catch(UnsupportedOperationException ignored){}
      f.status="USB "+speed;
      while(f.live){int len=port.read(buf,500);if(len>0)f.push(buf,len);}
     }finally{conn.close();}
    }
   }catch(Exception e){f.status=e.toString();}
   f.discard();
   try{Thread.sleep(1500);}catch(Exception ignored){}
  }
 }
 public void onDestroy(){
  for(Feed f:feeds)if(f!=null)f.close();
  if(mdns!=null)mdns.close();
  running=null;super.onDestroy();
 }
}
