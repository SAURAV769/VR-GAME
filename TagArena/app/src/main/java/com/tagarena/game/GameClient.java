package com.tagarena.game;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Server se connection. Saare callbacks UI thread par aate hain. */
public class GameClient {

    public interface Listener {
        void onMessage(String[] message);
        void onDisconnected();
    }

    /** MainActivity banata hai, GameActivity use karta hai. */
    public static GameClient current;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final List<String[]> pending = new ArrayList<>(); // sirf UI thread
    private Listener listener;
    private boolean disconnected;
    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile boolean closed;

    public void connect(String ip, String name, int color) {
        new Thread(() -> {
            try {
                Socket s = new Socket();
                socket = s;
                s.connect(new InetSocketAddress(ip, Protocol.GAME_PORT), 4000);
                s.setTcpNoDelay(true);
                out = new PrintWriter(new OutputStreamWriter(
                        s.getOutputStream(), StandardCharsets.UTF_8), true);
                send(Protocol.build(Protocol.JOIN, Protocol.clean(name), color));

                BufferedReader in = new BufferedReader(new InputStreamReader(
                        s.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = in.readLine()) != null) {
                    String[] message = Protocol.parse(line);
                    ui.post(() -> deliver(message));
                }
            } catch (IOException ignored) {
                // neeche disconnect bataya jayega
            }
            ui.post(this::lost);
        }).start();
    }

    /** Listener na ho tab aaye messages sambhal kar rakhe jate hain. */
    public void setListener(Listener newListener) {
        listener = newListener;
        if (listener == null) return;
        List<String[]> waiting = new ArrayList<>(pending);
        pending.clear();
        for (String[] message : waiting) deliver(message);
        if (disconnected) listener.onDisconnected();
    }

    private void deliver(String[] message) {
        if (closed) return;
        if (listener != null) listener.onMessage(message);
        else pending.add(message);
    }

    private void lost() {
        if (closed) return;
        disconnected = true;
        if (listener != null) listener.onDisconnected();
    }

    public void send(String line) {
        if (sender.isShutdown()) return;
        sender.execute(() -> {
            if (out != null) out.println(line);
        });
    }

    public void close() {
        closed = true;
        listener = null;
        sender.shutdown();
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {}
    }
}