package com.tagarena.game;

import java.util.ArrayList;
import java.util.List;

/** Server aur client ke beech ke messages. Har message ek line hai. */
public final class Protocol {

    public static final int GAME_PORT = 7777;       // TCP
    public static final int DISCOVERY_PORT = 7778;  // UDP
    public static final String DISCOVERY_TAG = "TAGARENA1";

    // Client -> Server
    public static final String JOIN = "JOIN";       // JOIN|name|color
    public static final String HUE = "HUE";         // HUE|color|hue (dono taraf)
    public static final String START = "START";     // sirf host
    public static final String HIT = "HIT";         // HIT|targetColor|weaponIndex

    // Server -> Client
    public static final String WELCOME = "WELCOME"; // WELCOME|id
    public static final String PLAYERS = "PLAYERS"; // PLAYERS|id,name,color,hp,kills;...
    public static final String BEGIN = "BEGIN";
    public static final String DAMAGE = "DAMAGE";   // DAMAGE|amount|shooterName
    public static final String KILL = "KILL";       // KILL|killerName|victimName
    public static final String WINNER = "WINNER";   // WINNER|name
    public static final String ERROR = "ERROR";     // ERROR|text

    public static final int MAX_HP = 300; // poori team ki health
    public static final String[] COLOR_NAMES = {"RED", "BLUE"};
    public static final float[] DEFAULT_HUES = {0f, 225f};
    public static final int MAX_PLAYERS = 16;

    public static final class Player {
        public int id;
        public String name;
        public int color;
        public int hp = MAX_HP;
        public int kills;

        public Player(int id, String name, int color) {
            this.id = id;
            this.name = clean(name);
            this.color = color;
        }
    }

    private Protocol() {}

    /** Naam se separator wale characters hatata hai. */
    public static String clean(String text) {
        String s = text == null ? "" : text.replaceAll("[|,;\\r\\n]", "").trim();
        if (s.length() > 12) s = s.substring(0, 12);
        return s.isEmpty() ? "Player" : s;
    }

    public static String build(Object... parts) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append('|');
            b.append(parts[i]);
        }
        return b.toString();
    }

    public static String[] parse(String line) {
        return line.split("\\|", -1);
    }

    public static String encodePlayers(Iterable<Player> players) {
        StringBuilder b = new StringBuilder();
        for (Player p : players) {
            if (b.length() > 0) b.append(';');
            b.append(p.id).append(',').append(p.name).append(',').append(p.color)
             .append(',').append(p.hp).append(',').append(p.kills);
        }
        return b.toString();
    }

    public static List<Player> decodePlayers(String data) {
        List<Player> list = new ArrayList<>();
        if (data.isEmpty()) return list;
        for (String item : data.split(";")) {
            String[] f = item.split(",");
            Player p = new Player(Integer.parseInt(f[0]), f[1], Integer.parseInt(f[2]));
            p.hp = Integer.parseInt(f[3]);
            p.kills = Integer.parseInt(f[4]);
            list.add(p);
        }
        return list;
    }
}