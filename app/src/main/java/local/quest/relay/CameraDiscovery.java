package local.quest.relay;

import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class CameraDiscovery {
    // The root hotspot's DHCP compatibility subnet is local to wlan2.
    static URL resolve(URL url) throws IOException {
        String host = url.getHost().toLowerCase(Locale.ROOT);
        if (!host.matches("[a-z0-9-]{1,63}\\.local")
                || !url.getProtocol().equals("http")
                || !RootHotspot.cameraSubnetPresent()) return url;
        Process leases = null;
        try {
            leases = new ProcessBuilder("su", "-c",
                "cut -d ' ' -f 3 /data/misc/dhcp/dnsmasq.leases").start();
            if (!leases.waitFor(3, TimeUnit.SECONDS) || leases.exitValue()!=0) return url;
            try (BufferedReader input = new BufferedReader(new InputStreamReader(leases.getInputStream()))) {
                String ip;
                while ((ip=input.readLine())!=null) {
                    if (ip.matches("192\\.168\\.43\\.[0-9]{1,3}") && answers(host,ip))
                        return new URL("http",ip,url.getPort(),url.getFile());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // Leave normal name resolution available if discovery is unavailable.
        } finally {
            if (leases!=null && leases.isAlive()) leases.destroyForcibly();
        }
        return url;
    }

    private static boolean answers(String host,String ip) {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(InetAddress.getByName(ip),5353);
            socket.setSoTimeout(450);
            int id=new java.security.SecureRandom().nextInt(65536);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            DataOutputStream query=new DataOutputStream(bytes);
            query.writeShort(id);
            query.writeShort(0);
            query.writeShort(1);
            query.write(new byte[6]);
            for(String label:host.split("\\.")) { query.writeByte(label.length()); query.writeBytes(label); }
            query.writeByte(0);
            query.writeShort(1);
            query.writeShort(1);
            byte[] request=bytes.toByteArray(), response=new byte[1500];
            socket.send(new DatagramPacket(request,request.length));
            DatagramPacket packet=new DatagramPacket(response,response.length);
            socket.receive(packet);
            return packet.getLength()>request.length && response[0]==request[0] &&
                response[1]==request[1] && (response[2]&0x80)!=0 &&
                (response[6]!=0 || response[7]!=0) &&
                Arrays.equals(Arrays.copyOfRange(request,12,request.length),
                              Arrays.copyOfRange(response,12,request.length));
        } catch(IOException e) { return false; }
    }
}
