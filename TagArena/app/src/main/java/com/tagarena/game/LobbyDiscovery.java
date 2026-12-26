package com.tagarena.game;

import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Same WiFi/hotspot par chal rahe games dhundta hai. */
public class LobbyDiscovery {

    public interface Listener {
        void onFound(String hostName, String ip);
        void onFinished(int count);
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile DatagramSocket socket;
    private volatile boolean cancelled;

    public void search(Listener listener) {
        cancelled = false;
        new Thread(() -> {
            Set<String> found = new HashSet<>();
            try (DatagramSocket s = new DatagramSocket()) {
                socket = s;
                s.setBroadcast(true);
                s.setSoTimeout(500);
                byte[] request = Protocol.DISCOVERY_TAG.getBytes(StandardCharsets.UTF_8);
                byte[] buffer = new byte[128];
                long end = System.currentTimeMillis() + 4000;

                while (!cancelled && System.currentTimeMillis() < end) {
                    for (InetAddress address : broadcastAddresses()) {
                        try {
                            s.send(new DatagramPacket(request, request.length,
                                    address, Protocol.DISCOVERY_PORT));
                        } catch (IOException ignored) {}
                    }
                    try {
                        while (!cancelled && System.currentTimeMillis() < end) {
                            DatagramPacket reply = new DatagramPacket(buffer, buffer.length);
                            s.receive(reply);
                            String[] m = Protocol.parse(new String(reply.getData(), 0,
                                    reply.getLength(), StandardCharsets.UTF_8));
                            if (m.length < 2 || !m[0].equals(Protocol.DISCOVERY_TAG)) continue;
                            String ip = reply.getAddress().getHostAddress();
                            if (found.add(ip)) {
                                ui.post(() -> {
                                    if (!cancelled) listener.onFound(m[1], ip);
                                });
                            }
                        }
                    } catch (SocketTimeoutException ignored) {
                        // dobara request bhejo
                    }
                }
            } catch (IOException ignored) {
                // socket band ho gaya
            }
            ui.post(() -> {
                if (!cancelled) listener.onFinished(found.size());
            });
        }).start();
    }

    public void cancel() {
        cancelled = true;
        if (socket != null) socket.close();
    }

    private List<InetAddress> broadcastAddresses() throws IOException {
        List<InetAddress> list = new ArrayList<>();
        list.add(InetAddress.getByName("255.255.255.255"));
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.isUp() || n.isLoopback()) continue;
            for (InterfaceAddress a : n.getInterfaceAddresses()) {
                if (a.getBroadcast() != null) list.add(a.getBroadcast());
            }
        }
        return list;
    }
}