package local.quest.relay;
import android.hardware.usb.*;
import java.io.*;
import java.nio.*;
class Video {
 static UsbInterface stream(UsbDevice d){
  for(int i=0;i<d.getInterfaceCount();i++){
   UsbInterface u=d.getInterface(i);
   if(u.getInterfaceClass()==14&&u.getInterfaceSubclass()==2&&u.getEndpointCount()>0&&u.getEndpoint(0).getType()==2)return u;
  }
  return null;
 }
 static void run(UsbManager m,UsbDevice d,Feed f)throws Exception{
  UsbInterface u=stream(d);UsbDeviceConnection c=m.openDevice(d);
  if(c==null)throw new IOException("USB access denied");
  try{
   if(!c.claimInterface(u,true))throw new IOException("Video interface busy");
   byte[] r=c.getRawDescriptors();
   int fmt=0,frame=0,interval=333333,size=0;boolean vs=false;
   for(int i=0;i+3<r.length;){
    int l=r[i]&255;if(l<2||i+l>r.length)break;
    if(r[i+1]==4)vs=r[i+2]==u.getId();
    if(vs&&r[i+1]==36){
     if(r[i+2]==6)fmt=r[i+3]&255;
     if(r[i+2]==7&&fmt!=0&&l>=26){
      frame=r[i+3]&255;
      ByteBuffer bb=ByteBuffer.wrap(r).order(ByteOrder.LITTLE_ENDIAN);
      interval=bb.getInt(i+21);size=bb.getInt(i+17);break;
     }
    }
    i+=l;
   }
   if(frame==0)throw new IOException("No MJPEG descriptor");
   byte[] p=new byte[34];
   ByteBuffer b=ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);
   b.putShort((short)1).put((byte)fmt).put((byte)frame).putInt(interval);
   b.putInt(18,size);
   int n=34;
   if(c.controlTransfer(33,1,256,u.getId(),p,n,1500)<0)n=26;
   if(n==26&&c.controlTransfer(33,1,256,u.getId(),p,n,1500)<0)throw new IOException("UVC probe rejected");
   n=c.controlTransfer(161,129,256,u.getId(),p,n,1500);
   if(n<26||c.controlTransfer(33,1,512,u.getId(),p,n,1500)<0)throw new IOException("UVC negotiation failed");
   int payload=b.getInt(22);
   byte[] buf=new byte[payload>=64&&payload<=1048576?payload:16384];
   f.status="USB video";
   long bytes=0;
   while(f.live){
    int len=c.bulkTransfer(u.getEndpoint(0),buf,buf.length,1000);
    if(len<=0){Thread.sleep(10);continue;}
    bytes+=len;
    len=Packets.strip(buf,len,u.getEndpoint(0).getMaxPacketSize(),d.getVendorId()==0x303a&&d.getProductId()==0x8000);
    if(len<0){f.n=f.prev=0;continue;}
    f.push(buf,len);
    if(f.count==0)f.status="USB video "+bytes+" bytes";
   }
  }finally{c.close();}
 }
}

