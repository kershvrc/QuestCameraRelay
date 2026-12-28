package local.quest.relay;
import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.net.*;
public class Main extends Activity {
 LinearLayout box;
 Spinner[] input=new Spinner[3],baud=new Spinner[3];
 EditText[] url=new EditText[3];
 TextView[] info=new TextView[3];
 TextView msg;
 Hotspot hotspot;
 ArrayList<UsbDevice> devices=new ArrayList<>();
 UsbManager usb;
 final List<String> cameraIds=new ArrayList<>();
 String key;
 Handler timer=new Handler(Looper.getMainLooper());
 SharedPreferences prefs;
 Intent plan;
 ArrayDeque<UsbDevice> queue=new ArrayDeque<>();
 String action="local.quest.relay.GRANT";
 BroadcastReceiver receiver=new BroadcastReceiver(){
  public void onReceive(Context c,Intent i){
   if(queue.isEmpty())return;
   if(!usb.hasPermission(queue.remove())){msg.setText("USB permission denied");plan=null;return;}
   advance();
  }
 };
 void advance(){
  if(queue.isEmpty()){startForegroundService(plan);plan=null;msg.setText("");}
  else usb.requestPermission(queue.peek(),PendingIntent.getBroadcast(this,0,new Intent(action).setPackage(getPackageName()),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
 }
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 android.graphics.drawable.GradientDrawable panel(int color,int radius){
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
  bg.setCornerRadius(dp(radius));bg.setColor(color);return bg;
 }
 TextView label(String s,int size){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffeaf2ff);t.setPadding(0,dp(3),0,dp(3));box.addView(t);return t;
 }
 Spinner select(List<String> items){
  Spinner sp=new Spinner(this);sp.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,items));sp.setMinimumHeight(dp(48));box.addView(sp);return sp;
 }
 void button(LinearLayout row,String text,Runnable r){
  Button b=new Button(this);b.setText(text);b.setOnClickListener(v->r.run());boolean primary=text.equals("Start");
  b.setAllCaps(false);b.setTextSize(16);b.setTextColor(primary?0xff072b29:0xffedf6ff);
  b.setBackground(panel(primary?0xff68e3c7:0xff29394e,12));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);
  lp.setMargins(dp(3),dp(10),dp(3),dp(6));row.addView(b,lp);
 }
 public void onCreate(Bundle state){
  super.onCreate(state);
  usb=getSystemService(UsbManager.class);prefs=getSharedPreferences("settings",0);
  key=prefs.getString("key",UUID.randomUUID().toString().substring(0,8));prefs.edit().putString("key",key).apply();
  if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,new IntentFilter(action),RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,new IntentFilter(action));
  ScrollView scroll=new ScrollView(this);box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(18),dp(18),dp(18),dp(24));scroll.setBackgroundColor(0xff0b1320);
  scroll.addView(box);setContentView(scroll);
  label("Quest Camera Relay",26).setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
  label("Anyone on this Wi-Fi can view active feeds. Use the IP link if .local fails.",14).setTextColor(0xffb0c3d8);
  LinearLayout row=new LinearLayout(this);box.addView(row);
  button(row,"Start",this::start);button(row,"Stop",()->{plan=null;queue.clear();stopService(new Intent(this,Relay.class));msg.setText("");});button(row,"Rescan",()->recreate());
  msg=label("",15);msg.setTextColor(0xffffc485);msg.setVisibility(View.GONE);
  hotspot=new Hotspot(this);
  List<String> names=new ArrayList<>(Arrays.asList("Off","ESP32 video URL"));
  AndroidCamera.list(this,names,cameraIds);
  if(usb!=null)devices.addAll(usb.getDeviceList().values());devices.sort(Comparator.comparing(UsbDevice::getDeviceName));
  for(UsbDevice d:devices)names.add(String.format("%s  %04x:%04x  %s",d.getProductName(),d.getVendorId(),d.getProductId(),d.getDeviceName()));
  String ip="QUEST-IP";
  try{for(NetworkInterface ni:Collections.list(NetworkInterface.getNetworkInterfaces()))
   for(InetAddress a:Collections.list(ni.getInetAddresses()))if(a instanceof Inet4Address&&a.isSiteLocalAddress()&&(ip.equals("QUEST-IP")||ni.getName().equals("wlan0")))ip=a.getHostAddress();
  }catch(Exception ignored){}
  for(int k=0;k<3;k++){
   LinearLayout parent=box;
   box=new LinearLayout(this);box.setOrientation(1);box.setBackground(panel(0xff172439,18));
   box.setPadding(dp(16),dp(12),dp(16),dp(14));
   LinearLayout.LayoutParams card=new LinearLayout.LayoutParams(-1,-2);
   card.topMargin=dp(12);parent.addView(box,card);
   LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);box.addView(header);
   String channel=new String[]{"Left eye","Right eye","Mouth"}[k];
   TextView title=new TextView(this);title.setText(channel);title.setTextSize(21);
   title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);title.setTextColor(0xffeff6ff);
   header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
   Switch toggle=new Switch(this);toggle.setText("Preview  ");toggle.setTextColor(0xffc1d4eb);
   toggle.setMinHeight(dp(48));toggle.setContentDescription(channel+" preview");header.addView(toggle);
   Preview preview=new Preview(this,k);preview.setBackground(panel(0xff090f19,10));
   box.addView(preview,new LinearLayout.LayoutParams(-1,dp(210)));
   toggle.setOnCheckedChangeListener((v,on)->preview.enable(on));
   label("http://"+Mdns.HOST+":"+(8081+k),17).setTextIsSelectable(true);
   ((TextView)box.getChildAt(box.getChildCount()-1)).setTextColor(0xff71ead0);

   label("http://"+ip+":"+(8081+k),14).setTextIsSelectable(true);
   info[k]=label("",15);
   label("Source",13).setTextColor(0xffa4b9d5);
   input[k]=select(names);
   baud[k]=select(Arrays.asList("Auto (USB video / serial)","3000000","115200","921600","2000000","1000000"));
   baud[k].setSelection(prefs.getInt("b"+k,0));
   url[k]=new EditText(this);url[k].setHint("http://camera-ip:port/");url[k].setSingleLine();
   String savedUrl=prefs.getString("u"+k,"").trim();
   String defaultUrl=new String[]{"http://lefteye.local","http://righteye.local","http://mouth.local"}[k];
   url[k].setText(savedUrl.isEmpty()?defaultUrl:savedUrl);
   box.addView(url[k]);
   TextView mode=label("",13);
   mode.setVisibility(View.GONE);
   final int j=k;
   input[k].setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
    public void onNothingSelected(AdapterView<?> p){}
    public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
     boolean rawCamera=pos>=2 && pos<2+cameraIds.size();
     mode.setVisibility(pos==0?View.GONE:View.VISIBLE);
     mode.setTextColor(rawCamera?0xffffc485:0xff71ead0);
     mode.setText(rawCamera?"Android supplies raw pixels. This source encodes JPEG.":"Original JPEG · No re-encoding");
     baud[j].setVisibility(pos>=2+cameraIds.size()?0:8);url[j].setVisibility(pos==1?0:8);
    }
   });
   input[k].setSelection(Math.max(0,names.indexOf(prefs.getString("s"+k,"Off"))));
   box=parent;
  }
  tick.run();
 }
 void start(){
  if(Relay.running!=null||plan!=null){msg.setText("Stop the current session first.");return;}
  Intent i=new Intent(this,Relay.class).putExtra("key",key);
  Set<String> cameras=new HashSet<>();
  queue.clear();int active=0;SharedPreferences.Editor ed=prefs.edit();
  for(int k=0;k<3;k++){
   int pos=input[k].getSelectedItemPosition();
   String addr=url[k].getText().toString().trim();
   ed.putString("s"+k,input[k].getSelectedItem().toString()).putString("u"+k,addr).putInt("b"+k,baud[k].getSelectedItemPosition());
   if(pos==0)continue;
   active++;
   if(pos==1){
    if(!addr.startsWith("http://")&&!addr.startsWith("https://")){msg.setText("Enter an HTTP video URL");return;}
    i.putExtra("s"+k,addr);
   }else if(pos<2+cameraIds.size()){
    String id=cameraIds.get(pos-2);
    if(!cameras.add(id)){msg.setText("Select a different Android camera per feed.");return;}
    i.putExtra("s"+k,"camera:"+id);
   }else{
    UsbDevice d=devices.get(pos-2-cameraIds.size());
    if(queue.contains(d)){msg.setText("Choose a different USB device per feed.");return;}
    queue.add(d);i.putExtra("s"+k,d.getDeviceName()).putExtra("b"+k,baud[k].getSelectedItemPosition()==0?0:Integer.parseInt(baud[k].getSelectedItem().toString()));
   }
  }
  if(active==0){msg.setText("Select at least one source below.");return;}
  ed.apply();
  if(!cameras.isEmpty()&&checkSelfPermission(android.Manifest.permission.CAMERA)!=0){
   requestPermissions(new String[]{android.Manifest.permission.CAMERA},48);return;
  }
  for(UsbDevice d:queue)if(Video.stream(d)!=null&&checkSelfPermission("horizonos.permission.USB_CAMERA")!=0){
   requestPermissions(new String[]{"horizonos.permission.USB_CAMERA"},47);return;
  }
  queue.removeIf(d->usb.hasPermission(d));plan=i;Relay.error="";advance();
 }
 public void onRequestPermissionsResult(int code,String[] names,int[] results){
  if(hotspot.permission(code,results))return;
  if((code==47||code==48)&&results.length>0&&results[0]==0)start();
  else if(code==48)msg.setText("Allow Camera in app permissions, then press Start.");
  else msg.setText("Allow USB camera access in headset app permissions, then press Start.");
 }
 Runnable tick=new Runnable(){
  public void run(){
   msg.setVisibility(msg.length()==0?View.GONE:View.VISIBLE);
   hotspot.render();
   Feed[] a=Relay.running;
   if(!Relay.error.isEmpty())msg.setText(Relay.error);
   for(int k=0;k<3;k++){
    Feed f=a==null?null:a[k];
    boolean live=f!=null&&f.count>0&&System.nanoTime()-f.last<2000000000L;
    info[k].setTextColor(f==null?0xffa4b9d5:live?0xff71ead0:0xffffc485);
    info[k].setText(f==null?"Inactive":f.status+(live?"":" · No recent JPEG")+"\n"+f.stats());
    input[k].setEnabled(a==null);baud[k].setEnabled(a==null);url[k].setEnabled(a==null);
   }
   timer.postDelayed(this,750);
  }
 };
 public void onPause(){super.onPause();hotspot.hidePassword();}
 public void onDestroy(){if(isFinishing()&&Relay.running==null)Hotspot.stop();timer.removeCallbacks(tick);unregisterReceiver(receiver);super.onDestroy();}
}
