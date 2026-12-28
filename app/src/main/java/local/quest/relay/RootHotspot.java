package local.quest.relay;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

final class RootHotspot {
    static boolean cameraSubnetPresent() {
        try {
            java.net.NetworkInterface iface=java.net.NetworkInterface.getByName("wlan2");
            if(iface==null)return false;
            for(java.net.InetAddress addr:java.util.Collections.list(iface.getInetAddresses()))
                if(addr.getHostAddress().equals("192.168.43.1"))return true;
        }catch(java.net.SocketException ignored){}
        return false;
    }
    static boolean validName(String s) {
        return !s.trim().isEmpty() && s.getBytes(StandardCharsets.UTF_8).length<=32
                && s.chars().noneMatch(Character::isISOControl);
    }
    // Only fixed operations. Quote each argument independently, including apostrophes.
    static String quote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
    private static final String ROUTE =
        "ip -4 route replace 192.168.43.0/24 dev wlan2 src 192.168.43.1 table local_network";
    private static final String SETUP =
        "ndc tether interface list | grep -Eq '^111 [0-9]+ wlan2$' && " +
        "(ip -4 addr show dev wlan2 | grep -q '192.168.43.1/24' || " +
        "ip addr add 192.168.43.1/24 dev wlan2) && " + ROUTE;

    static boolean run(boolean start,String name,String password) {
        if (start && (!validName(name) || !password.matches("[ -~]{8,63}"))) return false;
        Process process=null;
        try {
            process=new ProcessBuilder("su").redirectErrorStream(true).start();
            String command=start ? "start-lohs "+quote(name)+" wpa2 "+quote(password)+" -b 2" : "stop-lohs";
            try(Writer out=new OutputStreamWriter(process.getOutputStream(),StandardCharsets.UTF_8)){
                if (start) {
                    out.write("result=$(/system/bin/cmd wifi "+command+" 2>&1)\n");
                    out.write("printf '%s\\n' \"$result\" | grep -q '^Lohs onStarted' || exit 1\n");
                    out.write("for i in 1 2 3 4 5; do if "+SETUP+
                        "; then echo RelayDhcpReady; exit 0; fi; sleep 1; done\n");
                    out.write("/system/bin/cmd wifi stop-lohs >/dev/null 2>&1; exit 1\n");
                } else {
                    out.write("ip -4 route del 192.168.43.0/24 dev wlan2 table local_network 2>/dev/null\n");
                    out.write("ip addr del 192.168.43.1/24 dev wlan2 2>/dev/null\n");
                    out.write("exec /system/bin/cmd wifi "+command+"\n");
                }
            }
            // Keep raw shell output (which can contain credentials) out of logs and UI.
            final Process proc=process;
            java.util.concurrent.atomic.AtomicBoolean ok=new java.util.concurrent.atomic.AtomicBoolean();
            Thread reader=new Thread(()->{
                try(BufferedReader input=new BufferedReader(new InputStreamReader(proc.getInputStream()))){
                    String line;
                    while((line=input.readLine())!=null){
                        if(line.startsWith(start?"RelayDhcpReady":"Lohs stopped successfully")) ok.set(true);
                        if(line.startsWith("Lohs onFailed")||line.startsWith("Lohs onStopped"))ok.set(false);
                    }
                }catch(IOException ignored){}
            });
            reader.start();
            if(!process.waitFor(40,TimeUnit.SECONDS))return false;
            reader.join(1500);
            return process.exitValue()==0 && ok.get();
        }catch(Exception e){return false;}
        finally{if(process!=null && process.isAlive())process.destroyForcibly();}
    }
}
