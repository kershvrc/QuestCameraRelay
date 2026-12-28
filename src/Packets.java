package local.quest.relay;
final class Packets {
 // OpenIris sends a two-byte UVC header per full-speed packet, even
 // when Android batches multiple packets into one bulk transfer.
 static int strip(byte[] data,int length,int packet,boolean iris){
  if(length<2)return -1;
  int header=data[0]&255;
  if(iris&&packet==64&&header==2&&(data[1]&0x3c)==0){
   int out=0;
   for(int offset=0;offset<length;offset+=packet){
    int size=Math.min(packet,length-offset);
    if(size<2||data[offset]!=2||(data[offset+1]&0x7c)!=0)return -1;
    System.arraycopy(data,offset+2,data,out,size-2);
    out+=size-2;
   }
   return out;
  }
  if(header>=2&&header<=12&&header<=length&&(data[1]&128)!=0){
   if((data[1]&64)!=0)return -1;
   System.arraycopy(data,header,data,0,length-header);
   return length-header;
  }
  return length;
 }
}
