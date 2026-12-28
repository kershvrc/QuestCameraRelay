package local.quest.relay;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.wifi.p2p.*;
import android.content.SharedPreferences;
import android.text.InputType;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.*;
import android.util.Log;
import android.view.View;
import android.widget.*;

final class Hotspot {
    private static final int REQUEST = 49;
    private static final String PERMISSION = Build.VERSION.SDK_INT >= 33
            ? "android.permission.NEARBY_WIFI_DEVICES" : "android.permission.ACCESS_FINE_LOCATION";
    // Main thread only. Keep the reservation across activity recreation.
    private static WifiManager.LocalOnlyHotspotReservation reservation;
    private static WifiP2pManager manager;
    private static WifiP2pManager.Channel channel;
    private static String directName, directPassword;
    private static boolean starting, rooted;
    private static int attempt;
    private static String status = "Off";
    private final Main activity;
    private final Button toggle, show;
    private final TextView details;
    private boolean reveal;

    Hotspot(Main a) {
        activity = a;
        LinearLayout row = new LinearLayout(a);
        a.box.addView(row);
        a.button(row, "Start hotspot", this::toggle);
        a.button(row, "Show password", () -> { if (!active()) configure(); else { reveal = !reveal; render(); } });
        toggle = (Button) row.getChildAt(0);
        show = (Button) row.getChildAt(1);
        details = a.label("", 14);
        details.setTextColor(0xffb0c3d8);
        if(a.prefs.getBoolean("rootPending",false) && !starting && !rooted){
            rooted=true;
            status="Root hotspot · status unverified after restart";
        }
        restore(a);
        render();
    }

    private static void restore(Main a) {
        if (starting || active() || channel!=null || !a.prefs.getBoolean("direct",false)
                || a.checkSelfPermission(PERMISSION)!=0) return;
        String name=a.prefs.getString("directName","");
        String pass=a.prefs.getString("directPassword","");
        if(name.isEmpty() || pass.isEmpty()) return;
        Context context=a.getApplicationContext();
        int token=++attempt;
        try {
            manager=context.getSystemService(WifiP2pManager.class);
            if(manager==null)return;
            starting=true;
            channel=manager.initialize(context,Looper.getMainLooper(),()->{
                if(token==attempt){
                    starting=false;
                    channel=null;
                    directName=directPassword=null;
                    set("Wi-Fi Direct disconnected");
                }
            });
            if(channel==null){starting=false;return;}
            manager.requestGroupInfo(channel,group->{
                if(token!=attempt || channel==null)return;
                starting=false;
                if(group!=null && group.isGroupOwner() && name.equals(group.getNetworkName())
                        && (group.getPassphrase()==null || pass.equals(group.getPassphrase()))) {
                    directName=name;
                    directPassword=pass;
                    set("Wi-Fi Direct active · "+group.getFrequency()+" MHz");
                    new Handler(Looper.getMainLooper()).postDelayed(()->checkGroup(token,name,pass,0),5000);
                } else {
                    releaseChannel();
                    if(group!=null)set("A different Wi-Fi Direct group is active");
                }
            });
        } catch(RuntimeException e) {
            starting=false;
            releaseChannel();
        }
    }

    private static boolean active() { return rooted || reservation != null || directName != null; }

    private void configure() {
        SharedPreferences prefs = activity.prefs;
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int space = activity.dp(20);
        content.setPadding(space,space,space,0);
        Spinner mode = new Spinner(activity);
        mode.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Standard · automatic","Wi-Fi Direct · 2.4 GHz","Root · custom SSID · 2.4 GHz"}));
        mode.setSelection(prefs.getBoolean("rootMode",false)?2:prefs.getBoolean("direct",false)?1:0);
        content.addView(mode);
        TextView help = new TextView(activity);
        content.addView(help);
        EditText name = new EditText(activity);
        name.setSingleLine();
        name.setHint("Network name");
        name.setText(prefs.getString("directName","DIRECT-QR-QuestCam"));
        content.addView(name);
        EditText pass = new EditText(activity);
        pass.setSingleLine();
        pass.setHint("Password (8–63 printable characters)");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setText(prefs.getString("directPassword",""));
        pass.setSaveEnabled(false);
        content.addView(pass);
        mode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> view){}
            public void onItemSelected(AdapterView<?> view,View v,int pos,long id){
                name.setVisibility(pos==0?View.GONE:View.VISIBLE);
                pass.setVisibility(pos==0?View.GONE:View.VISIBLE);
                help.setText(pos==0?"Android chooses the network name and password.":
                    pos==1?"Start the name with DIRECT- and two letters or digits.":
                    "Experimental · Requires superuser access when starting or stopping. Use a dedicated WPA2 password. Credentials are stored locally.");
                name.setText(pos==2?prefs.getString("rootName","QuestCam"):prefs.getString("directName","DIRECT-QR-QuestCam"));
                pass.setText(prefs.getString(pos==2?"rootPassword":"directPassword",""));
            }
        });
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Camera hotspot")
            .setView(content).setNegativeButton("Cancel",null).setPositiveButton("Save",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String ssid = name.getText().toString();
            String password = pass.getText().toString();
            int selected=mode.getSelectedItemPosition();
            SharedPreferences.Editor edit = prefs.edit().putBoolean("direct",selected==1).putBoolean("rootMode",selected==2);
            if (selected!=0) {
                if(selected==2 && !RootHotspot.validName(ssid)){
                    name.setError("Use a network name of 1–32 UTF-8 bytes");return;
                }
                if (selected==1 && !ssid.matches("DIRECT-[a-zA-Z0-9]{2}[ -~]{0,23}")) {
                    name.setError("Use DIRECT-xy followed by up to 23 printable ASCII characters"); return;
                }
                if (!password.matches("[ -~]{8,63}")) {
                    pass.setError("Use 8–63 printable ASCII characters"); return;
                }
                String prefix=selected==2?"root":"direct";
                edit.putString(prefix+"Name",ssid).putString(prefix+"Password",password);
            }
            edit.apply();
            status="Off";
            dialog.dismiss();
            render();
        });
    }

    private static void releaseChannel() {
        if (channel != null) channel.close();
        channel = null;
        directName = directPassword = null;
    }

    private static void startDirect(Activity a, SharedPreferences prefs, int token) {
        String name = prefs.getString("directName","");
        String pass = prefs.getString("directPassword","");
        WifiP2pConfig config = new WifiP2pConfig.Builder().setNetworkName(name)
            .setPassphrase(pass).setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_2GHZ).build();
        Context context = a.getApplicationContext();
        manager = context.getSystemService(WifiP2pManager.class);
        if (manager == null) throw new IllegalStateException();
        channel = manager.initialize(context,Looper.getMainLooper(),()->{
            if (token == attempt) {
                starting=false;
                channel=null;
                directName=directPassword=null;
                set("Wi-Fi Direct disconnected");
            }
        });
        if (channel == null) throw new IllegalStateException();
        manager.createGroup(channel,config,new WifiP2pManager.ActionListener(){
            public void onFailure(int reason) {
                if (token!=attempt) return;
                releaseChannel();
                starting=false;
                set("Wi-Fi Direct failed ("+reason+"). Try standard mode.");
            }
            public void onSuccess() {
                if (token!=attempt) return;
                checkGroup(token,name,pass,0);
            }
        });
    }

    private static void checkGroup(int token,String name,String pass,int retries) {
        if (token!=attempt || channel==null) return;
        try {
            manager.requestGroupInfo(channel,group->{
                if (token!=attempt || channel==null) return;
                if (group!=null && group.isGroupOwner() && name.equals(group.getNetworkName())) {
                    starting=false;
                    directName=name;
                    directPassword=pass;
                    set("Wi-Fi Direct active · "+group.getFrequency()+" MHz");
                    new Handler(Looper.getMainLooper()).postDelayed(()->checkGroup(token,name,pass,0),5000);
                } else if (retries<8) {
                    new Handler(Looper.getMainLooper()).postDelayed(()->checkGroup(token,name,pass,retries+1),1000);
                } else {
                    stop();
                    set("Could not verify Wi-Fi Direct group. Try standard mode.");
                }
            });
        } catch (RuntimeException e) {
            stop();
            set("Wi-Fi Direct status unavailable. Check Nearby devices permission.");
        }
    }

    private static void rootChange(SharedPreferences prefs,boolean enable){
        starting=true;
        set(enable?"Requesting root hotspot…":"Stopping root hotspot…");
        String name=prefs.getString("rootName","");
        String pass=prefs.getString("rootPassword","");
        new Thread(()->{
            boolean success=RootHotspot.run(enable,name,pass);
            new Handler(Looper.getMainLooper()).post(()->{
                starting=false;
                if(success){
                    rooted=enable;
                    prefs.edit().putBoolean("rootPending",enable).apply();
                    set(enable?"Root hotspot · 2.4 GHz requested":"Off");
                }else set("Root request failed. Check superuser access and start-lohs support.");
            });
        }).start();
    }

    private void toggle() {
        reveal = false;
        if (rooted || (!active() && activity.prefs.getBoolean("rootMode",false))) {
            rootChange(activity.prefs,!rooted);
        } else if (active()) {
            stop();
        } else if (activity.checkSelfPermission(PERMISSION) != 0) {
            activity.requestPermissions(new String[]{PERMISSION}, REQUEST);
        } else start(activity);
        render();
    }

    boolean permission(int code, int[] results) {
        if (code != REQUEST) return false;
        if (results.length > 0 && results[0] == 0) start(activity);
        else set("Permission denied. Allow " + (Build.VERSION.SDK_INT >= 33 ?
                "Nearby devices" : "Location") + " to start a hotspot.");
        render();
        return true;
    }

    private static void set(String text) {
        if(text.equals(status))return;
        status = text;
        Log.i("RelayHotspot", text);
    }

    private static void start(Activity a) {
        if (starting || active()) return;
        WifiManager wifi = a.getApplicationContext().getSystemService(WifiManager.class);
        int token = ++attempt;
        starting = true;
        set("Starting hotspot…");
        try {
            SharedPreferences prefs=a.getSharedPreferences("settings",0);
            if (prefs.getBoolean("direct",false)) {
                startDirect(a,prefs,token);
                return;
            }
            wifi.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override public void onStarted(WifiManager.LocalOnlyHotspotReservation r) {
                    if (token != attempt) { r.close(); return; }
                    starting = false;
                    reservation = r;
                    set("Local hotspot active");
                }
                @Override public void onFailed(int reason) {
                    if (token != attempt) return;
                    starting = false;
                    String why;
                    switch (reason) {
                        case ERROR_NO_CHANNEL: why = "No available channel"; break;
                        case ERROR_INCOMPATIBLE_MODE: why = "Incompatible Wi-Fi mode"; break;
                        case ERROR_TETHERING_DISALLOWED: why = "Hotspots restricted by system policy"; break;
                        default: why = "System error";
                    }
                    set(why + " (" + reason + ")");
                }
                @Override public void onStopped() {
                    if (token != attempt) return;
                    reservation = null;
                    starting = false;
                    set("Hotspot stopped by Android");
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (RuntimeException e) {
            starting = false;
            releaseChannel();
            set("Hotspot unavailable · " + e.getClass().getSimpleName());
        }
    }

    static void stop() {
        if(rooted)return;
        attempt++;
        starting = false;
        if (channel!=null) {
            try { manager.removeGroup(channel,null); } catch (RuntimeException ignored) {}
            releaseChannel();
        }
        if (reservation != null) reservation.close();
        reservation = null;
        set("Off");
    }

    void hidePassword() { reveal = false; render(); }

    void render() {
        boolean active = active();
        toggle.setEnabled(!starting);
        toggle.setText(active ? "Stop hotspot" : starting ? "Starting…" : "Start hotspot");
        show.setEnabled(!starting);
        show.setText(!active ? "Configure" : reveal ? "Hide password" : "Show password");
        if (!active) {
            reveal = false;
            String idle=activity.prefs.getBoolean("rootMode",false)?"Root · "+activity.prefs.getString("rootName",""):
                activity.prefs.getBoolean("direct",false)?"Wi-Fi Direct · "+activity.prefs.getString("directName",""):"Local only · Automatic credentials";
            details.setText(status.equals("Off") ? idle : status);
            return;
        }
        if(rooted){
            details.setText(status+" · "+activity.prefs.getString("rootName","")+
                (reveal?"\nPassword: "+activity.prefs.getString("rootPassword",""):""));
            return;
        }
        if (directName!=null) {
            details.setText(status+" · "+directName+(reveal ? "\nPassword: "+directPassword : ""));
            return;
        }
        String name, pass;
        if (Build.VERSION.SDK_INT >= 30) {
            android.net.wifi.SoftApConfiguration cfg = reservation.getSoftApConfiguration();
            name = cfg.getSsid();
            pass = cfg.getPassphrase();
        } else {
            android.net.wifi.WifiConfiguration cfg = reservation.getWifiConfiguration();
            name = cfg.SSID;
            pass = cfg.preSharedKey;
        }
        details.setText("Local hotspot · " + name + (reveal ? "\nPassword: " + pass : ""));
    }
}
