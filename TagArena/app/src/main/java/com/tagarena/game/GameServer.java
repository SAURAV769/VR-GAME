package com.tagarena.game;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Host ke phone par chalta hai. Health aur winner yahi tay karta hai. */
public class GameServer {

    private final Map<Integer, Connection> clients = new LinkedHashMap<>();
    private final float[] hues = Protocol.DEFAULT_HUES.clone();
    private final String hostName;
    private ServerSocket serverSocket;
    private DatagramSocket discoverySocket;
    private volatile boolean running;
    private boolean playing;
    private int nextId = 1;

    public GameServer(String hostName) {
        this.hostName = Protocol.clean(hostName);
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket(Protocol.GAME_PORT);
        discoverySocket = new DatagramSocket(Protocol.DISCOVERY_PORT);
        running = true;
        new Thread(this::acceptLoop).start();
        new Thread(this::discoveryLoop).start();
    }

    public void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        if (discoverySocket != null) discoverySocket.close();
        synchronized (this) {
            for (Connection c : clients.values()) c.close();
            clients.clear();
        }
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                new Thread(() -> serve(socket)).start();
            } catch (IOException e) {
                return;
            }
        }
    }

    /** Join dhundne walon ko jawab deta hai. */
    private void discoveryLoop() {
        byte[] buffer = new byte[64];
        while (running) {
            try {
                DatagramPacket request = new DatagramPacket(buffer, buffer.length);
                discoverySocket.receive(request);
                String text = new String(request.getData(), 0, request.getLength(),
                        StandardCharsets.UTF_8);
                if (!text.equals(Protocol.DISCOVERY_TAG)) continue;
                byte[] reply = Protocol.build(Protocol.DISCOVERY_TAG, hostName)
                        .getBytes(StandardCharsets.UTF_8);
                discoverySocket.send(new DatagramPacket(reply, reply.length,
                        request.getAddress(), request.getPort()));
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void serve(Socket socket) {
        Connection c = null;
        try {
            socket.setTcpNoDelay(true);
            BufferedReader in = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8));
            c = new Connection(socket);
            String line;
            while ((line = in.readLine()) != null) {
                handle(c, Protocol.parse(line));
            }
        } catch (IOException | RuntimeException ignored) {
            // connection toot gaya ya kharab message aaya
        } finally {
            if (c != null) remove(c);
        }
    }

    private synchronized void handle(Connection c, String[] m) {
        if (m.length == 0) return;
        switch (m[0]) {
            case Protocol.JOIN:
                if (m.length >= 3) join(c, m[1], Integer.parseInt(m[2]));
                break;
            case Protocol.HUE: {
                if (m.length < 3) break;
                int color = Integer.parseInt(m[1]);
                float hue = Float.parseFloat(m[2]);
                if (color < 0 || color >= hues.length || !Float.isFinite(hue)) break;
                hues[color] = ((hue % 360f) + 360f) % 360f;
                broadcast(Protocol.build(Protocol.HUE, color, hues[color]));
                break;
            }
            case Protocol.START:
                if (c.socket.getInetAddress().isLoopbackAddress()) startMatch();
                break;
            case Protocol.HIT:
                if (m.length >= 3) hit(c, Integer.parseInt(m[1]), Integer.parseInt(m[2]));
                break;
        }
    }

    private void join(Connection c, String name, int wanted) {
        if (c.player != null) return;
        if (clients.size() >= Protocol.MAX_PLAYERS) {
            c.send(Protocol.build(Protocol.ERROR, "Game full hai"));
            return;
        }
        int team = Math.floorMod(wanted, Protocol.COLOR_NAMES.length);
        c.player = new Protocol.Player(nextId++, name, team);
        if (playing) c.player.hp = 0; // agle round se khelega
        clients.put(c.player.id, c);
        c.send(Protocol.build(Protocol.WELCOME, c.player.id));
        for (int i = 0; i < hues.length; i++) {
            c.send(Protocol.build(Protocol.HUE, i, hues[i]));
        }
        sendPlayers();
    }

    private boolean teamAlive(int team) {
        for (Connection c : clients.values()) {
            if (c.player.color == team && c.player.hp > 0) return true;
        }
        return false;
    }

    private boolean hasTeam(int team) {
        for (Connection c : clients.values()) {
            if (c.player.color == team) return true;
        }
        return false;
    }

    private void startMatch() {
        if (playing || !hasTeam(0) || !hasTeam(1)) return; // dono team zaroori
        for (Connection c : clients.values()) c.player.hp = Protocol.MAX_HP;
        playing = true;
        sendPlayers();
        broadcast(Protocol.BEGIN);
    }

    private void hit(Connection shooter, int team, int weapon) {
        if (!playing || shooter.player == null || shooter.player.hp <= 0) return;
        if (weapon < 0 || weapon >= Weapon.DAMAGE.length) return;
        if (team == shooter.player.color) return; // apni team par asar nahi
        long now = System.currentTimeMillis();
        if (now - shooter.lastShot < Weapon.DELAY_MS[weapon] * 7L / 10) return;
        shooter.lastShot = now;

        boolean wasHit = false;
        for (Connection target : clients.values()) {
            Protocol.Player p = target.player;
            if (p.color != team || p.hp <= 0) continue;
            p.hp = Math.max(0, p.hp - Weapon.DAMAGE[weapon]);
            target.send(Protocol.build(Protocol.DAMAGE, Weapon.DAMAGE[weapon],
                    shooter.player.name));
            wasHit = true;
        }
        if (!wasHit) return;
        if (!teamAlive(team)) {
            shooter.player.kills++;
            broadcast(Protocol.build(Protocol.KILL, shooter.player.name,
                    "TEAM " + Protocol.COLOR_NAMES[team]));
        }
        sendPlayers();
        checkWinner();
    }

    private void checkWinner() {
        if (!playing) return;
        boolean red = teamAlive(0);
        boolean blue = teamAlive(1);
        if (red && blue) return;
        playing = false;
        String winner = red ? "TEAM RED" : blue ? "TEAM BLUE" : "-";
        broadcast(Protocol.build(Protocol.WINNER, winner));
    }

    private synchronized void remove(Connection c) {
        c.close();
        if (c.player != null && clients.remove(c.player.id) != null) {
            sendPlayers();
            checkWinner();
        }
    }

    private void sendPlayers() {
        java.util.List<Protocol.Player> list = new java.util.ArrayList<>();
        for (Connection c : clients.values()) list.add(c.player);
        broadcast(Protocol.build(Protocol.PLAYERS, Protocol.encodePlayers(list)));
    }

    private void broadcast(String line) {
        for (Connection c : clients.values()) c.send(line);
    }

    private static final class Connection {
        final Socket socket;
        final PrintWriter out;
        final ExecutorService sender = Executors.newSingleThreadExecutor();
        Protocol.Player player;
        long lastShot;

        Connection(Socket socket) throws IOException {
            this.socket = socket;
            out = new PrintWriter(new java.io.OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.UTF_8), true);
        }

        void send(String line) {
            if (!sender.isShutdown()) sender.execute(() -> out.println(line));
        }

        void close() {
            sender.shutdown();
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}