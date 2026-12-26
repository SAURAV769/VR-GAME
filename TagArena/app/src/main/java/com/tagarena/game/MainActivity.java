package com.tagarena.game;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Lobby: naam, team selector, WiFi discovery ya direct IP join. */
public class MainActivity extends Activity {

    private static final String PREFS = "tag_arena_prefs";
    private static final String KEY_NAME = "player_name";
    private static final String KEY_TEAM = "player_team";
    private static final String KEY_IP = "last_ip";

    private static GameServer server;

    private final LobbyDiscovery discovery = new LobbyDiscovery();
    private final List<String> hostIps = new ArrayList<>();
    private ArrayAdapter<String> hosts;
    private SharedPreferences prefs;
    private EditText nameInput;
    private Button redButton;
    private Button blueButton;
    private TextView status;
    private WifiManager.MulticastLock lock;
    private int selectedTeam;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        nameInput = findViewById(R.id.nameInput);
        redButton = findViewById(R.id.teamRedButton);
        blueButton = findViewById(R.id.teamBlueButton);
        status = findViewById(R.id.statusText);

        nameInput.setText(prefs.getString(KEY_NAME, ""));
        selectedTeam = Math.floorMod(prefs.getInt(KEY_TEAM, 0), Protocol.COLOR_NAMES.length);
        updateTeamButtons();

        redButton.setOnClickListener(v -> { selectedTeam = 0; updateTeamButtons(); });
        blueButton.setOnClickListener(v -> { selectedTeam = 1; updateTeamButtons(); });

        hosts = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = v.findViewById(android.R.id.text1);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(14f);
                return v;
            }
        };
        ListView list = findViewById(R.id.hostList);
        list.setAdapter(hosts);
        list.setOnItemClickListener((parent, view, position, id) -> join(hostIps.get(position)));

        findViewById(R.id.hostButton).setOnClickListener(v -> host());
        findViewById(R.id.searchButton).setOnClickListener(v -> search());
        findViewById(R.id.ipJoinButton).setOnClickListener(v -> promptIpJoin());

        WifiManager wifi = (WifiManager) getApplicationContext()
                .getSystemService(WIFI_SERVICE);
        if (wifi != null) {
            lock = wifi.createMulticastLock("tagarena");
            lock.setReferenceCounted(false);
        }

        hasCamera();
    }

    private void updateTeamButtons() {
        redButton.setAlpha(selectedTeam == 0 ? 1f : 0.45f);
        blueButton.setAlpha(selectedTeam == 1 ? 1f : 0.45f);
        redButton.setText(selectedTeam == 0 ? "✓ TEAM RED" : "TEAM RED");
        blueButton.setText(selectedTeam == 1 ? "✓ TEAM BLUE" : "TEAM BLUE");
    }

    @Override
    protected void onResume() {
        super.onResume();
        closeSession();
    }

    @Override
    protected void onDestroy() {
        discovery.cancel();
        if (isFinishing()) closeSession();
        super.onDestroy();
    }

    private void closeSession() {
        if (GameClient.current != null) GameClient.current.close();
        GameClient.current = null;
        if (server != null) server.stop();
        server = null;
        if (lock != null && lock.isHeld()) lock.release();
    }

    private boolean hasCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        return false;
    }

    private String playerName() {
        return Protocol.clean(nameInput.getText().toString());
    }

    private void savePrefs() {
        prefs.edit()
                .putString(KEY_NAME, playerName())
                .putInt(KEY_TEAM, selectedTeam)
                .apply();
    }

    private void host() {
        if (!hasCamera()) return;
        savePrefs();
        discovery.cancel();
        closeSession();
        server = new GameServer(playerName());
        try {
            server.start();
        } catch (IOException e) {
            closeSession();
            status.setText("Game nahi ban paya. App band karke dobara kholo.");
            return;
        }
        if (lock != null) lock.acquire();
        open("127.0.0.1");
    }

    private void search() {
        discovery.cancel();
        hosts.clear();
        hostIps.clear();
        if (lock != null) lock.acquire();
        status.setText("Arena scan ho raha hai...");
        discovery.search(new LobbyDiscovery.Listener() {
            @Override public void onFound(String hostName, String ip) {
                hostIps.add(ip);
                hosts.add("⚡ " + hostName + " ka game  (" + ip + ")");
            }

            @Override public void onFinished(int count) {
                if (lock != null && lock.isHeld()) lock.release();
                status.setText(count == 0
                        ? "Koi game nahi mila. WiFi check karo ya IP JOIN use karo."
                        : "Game par tap karke join karo");
            }
        });
    }

    private void promptIpJoin() {
        if (!hasCamera()) return;
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("e.g. 192.168.43.1");
        input.setText(prefs.getString(KEY_IP, ""));
        new AlertDialog.Builder(this)
                .setTitle("Host ka IP likho")
                .setView(input)
                .setPositiveButton("JOIN", (d, w) -> {
                    String ip = input.getText().toString().trim();
                    if (ip.isEmpty()) return;
                    prefs.edit().putString(KEY_IP, ip).apply();
                    join(ip);
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void join(String ip) {
        if (!hasCamera()) return;
        savePrefs();
        discovery.cancel();
        if (lock != null && lock.isHeld()) lock.release();
        open(ip);
    }

    private void open(String ip) {
        GameClient.current = new GameClient();
        GameClient.current.connect(ip, playerName(), selectedTeam);
        startActivity(new Intent(this, GameActivity.class));
    }
}
