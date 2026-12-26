package com.tagarena.game;

import android.app.Activity;
import android.app.AlertDialog;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Game screen: camera, laser combat, countdown, sound, torch aur server sync. */
public class GameActivity extends Activity implements GameClient.Listener {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Weapon weapon = new Weapon();
    private final float[] hues = Protocol.DEFAULT_HUES.clone();
    private List<Protocol.Player> players = new ArrayList<>();
    private CameraController camera;
    private HudView hud;
    private SoundFx sound;
    private Button startButton;
    private Button torchButton;
    private GameClient client;
    private int myId;
    private int lastTarget = -1;
    private long lastTargetAt;
    private int countdown;
    private int roundShots;
    private int roundHits;
    private int redWins;
    private int blueWins;
    private boolean playing;
    private boolean fireHeld;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (fireHeld && weapon.isAutomatic()) shoot();
            int aimed = aimedColor();
            long now = SystemClock.uptimeMillis();
            if (aimed >= 0) {
                lastTarget = aimed;
                lastTargetAt = now;
            } else if (!playing || now - lastTargetAt > 150) {
                lastTarget = -1;
            }
            hud.setTarget(lastTarget);
            refreshWeapon();
            handler.postDelayed(this, 50);
        }
    };

    private final Runnable countdownStep = new Runnable() {
        @Override public void run() {
            if (countdown > 1) {
                countdown--;
                hud.setCountdown(countdown);
                sound.beep(false);
                handler.postDelayed(this, 700);
            } else {
                countdown = 0;
                hud.setCountdown(0);
                sound.beep(true);
                hud.showMessage("FIGHT!");
            }
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        client = GameClient.current;
        if (client == null) {
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        setContentView(R.layout.activity_game);

        camera = new CameraController(this, findViewById(R.id.cameraView));
        hud = findViewById(R.id.hudView);
        sound = new SoundFx(this);
        startButton = findViewById(R.id.startButton);
        torchButton = findViewById(R.id.torchButton);

        findViewById(R.id.fireButton).setOnTouchListener((View v, MotionEvent e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                fireHeld = true;
                shoot();
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                fireHeld = false;
            }
            return true;
        });
        findViewById(R.id.reloadButton).setOnClickListener(v -> {
            boolean was = weapon.isReloading();
            weapon.reload();
            if (!was && weapon.isReloading()) sound.reload();
        });
        findViewById(R.id.weaponButton).setOnClickListener(v -> {
            weapon.next();
            sound.swap();
            hud.showMessage(weapon.name());
        });
        findViewById(R.id.scanButton).setOnClickListener(v -> scanColor());
        torchButton.setOnClickListener(v -> {
            boolean on = camera.toggleTorch();
            torchButton.setText(on ? "LIGHT ON" : "LIGHT OFF");
        });
        findViewById(R.id.exitButton).setOnClickListener(v -> confirmExit());
        startButton.setOnClickListener(v -> {
            if (!hasTeam(0) || !hasTeam(1)) {
                hud.showMessage("RED aur BLUE dono team me player chahiye");
                return;
            }
            client.send(Protocol.START);
        });

        client.setListener(this);
    }

    private void confirmExit() {
        new AlertDialog.Builder(this)
                .setTitle("Game chhodna hai?")
                .setMessage(myId == 1 ? "Host exit karega to match band ho jayega." : "Lobby par wapas jayega.")
                .setPositiveButton("HAAN", (d, w) -> finish())
                .setNegativeButton("NAHI", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (camera == null) return;
        camera.start();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        fireHeld = false;
        countdown = 0;
        if (hud != null) hud.setCountdown(0);
        handler.removeCallbacks(tick);
        handler.removeCallbacks(countdownStep);
        if (camera != null) camera.stop();
        if (torchButton != null) torchButton.setText("LIGHT OFF");
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (client != null) client.setListener(null);
        if (sound != null) sound.release();
        super.onDestroy();
    }

    private Protocol.Player me() {
        for (Protocol.Player p : players) {
            if (p.id == myId) return p;
        }
        return null;
    }

    private boolean hasTeam(int team) {
        for (Protocol.Player p : players) {
            if (p.color == team) return true;
        }
        return false;
    }

    /** Nishane par dushman team ka rang hai ya nahi. */
    private int aimedColor() {
        Protocol.Player me = me();
        if (!playing || me == null) return -1;
        boolean[] active = new boolean[hues.length];
        for (Protocol.Player p : players) {
            if (p.color != me.color && p.hp > 0) active[p.color] = true;
        }
        return ColorDetector.detect(camera.centerPixels(), hues, active);
    }

    private void shoot() {
        Protocol.Player me = me();
        if (!playing || countdown > 0 || me == null || me.hp <= 0) return;
        boolean wasReloading = weapon.isReloading();
        int ammoBefore = weapon.ammo();
        if (!weapon.fire()) {
            if (!wasReloading && weapon.isReloading()) sound.reload();
            else if (ammoBefore == 0 && !weapon.isReloading()) sound.empty();
            return;
        }
        int color = aimedColor();
        if (color < 0 && lastTarget >= 0) color = lastTarget;
        boolean isHit = color >= 0;
        roundShots++;
        if (isHit) roundHits++;
        hud.setRoundStats(roundShots, roundHits, redWins, blueWins);
        hud.showShot(isHit);
        sound.shot(weapon.index());
        if (isHit) {
            sound.hit();
            client.send(Protocol.build(Protocol.HIT, color, weapon.index()));
        }
    }

    private void refreshWeapon() {
        hud.setWeapon(weapon.index(), weapon.ammo(), weapon.magazine(),
                weapon.isReloading(), weapon.reloadProgress());
    }

    /** Team ke rang ko aaj ki roshni me yaad karta hai. */
    private void scanColor() {
        float hue = ColorDetector.scanHue(camera.centerPixels());
        if (hue < 0) {
            hud.showMessage("Rang saaf nahi. Paas se crosshair rang par rakho.");
            return;
        }
        String[] teams = new String[Protocol.COLOR_NAMES.length];
        for (int i = 0; i < teams.length; i++) {
            teams[i] = "TEAM " + Protocol.COLOR_NAMES[i];
        }
        new AlertDialog.Builder(this)
                .setTitle("Yeh rang kis team ka hai?")
                .setItems(teams, (dialog, which) -> saveHue(which, hue))
                .show();
    }

    private void saveHue(int color, float hue) {
        for (int i = 0; i < hues.length; i++) {
            if (i == color) continue;
            float diff = Math.abs(hues[i] - hue) % 360f;
            if (Math.min(diff, 360f - diff) < 20f) {
                hud.showMessage("Yeh rang TEAM " + Protocol.COLOR_NAMES[i]
                        + " se milta hai. Kapda badlo.");
                return;
            }
        }
        client.send(Protocol.build(Protocol.HUE, color, hue));
        hud.showMessage("TEAM " + Protocol.COLOR_NAMES[color] + " color save ho gaya");
    }

    private void startCountdown() {
        handler.removeCallbacks(countdownStep);
        countdown = 3;
        hud.setCountdown(countdown);
        sound.beep(false);
        handler.postDelayed(countdownStep, 700);
    }

    @Override
    public void onMessage(String[] m) {
        if (m.length == 0) return;
        switch (m[0]) {
            case Protocol.WELCOME:
                if (m.length >= 2) myId = Integer.parseInt(m[1]);
                break;
            case Protocol.PLAYERS:
                if (m.length >= 2) {
                    players = Protocol.decodePlayers(m[1]);
                    hud.setPlayers(players, myId);
                }
                break;
            case Protocol.HUE: {
                if (m.length < 3) break;
                int c = Integer.parseInt(m[1]);
                if (c >= 0 && c < hues.length) hues[c] = Float.parseFloat(m[2]);
                break;
            }
            case Protocol.BEGIN:
                playing = true;
                roundShots = 0;
                roundHits = 0;
                weapon.reset();
                hud.setRoundStats(0, 0, redWins, blueWins);
                hud.setPlaying(true);
                startCountdown();
                break;
            case Protocol.DAMAGE:
                if (m.length >= 3) {
                    hud.showDamage(Integer.parseInt(m[1]));
                    hud.showMessage(m[2] + " ne goli maari (-" + m[1] + ")");
                    sound.damage();
                }
                break;
            case Protocol.KILL:
                if (m.length >= 3) {
                    hud.showMessage("⚡ " + m[1] + " eliminated " + m[2]);
                    sound.kill();
                }
                break;
            case Protocol.WINNER: {
                playing = false;
                fireHeld = false;
                countdown = 0;
                handler.removeCallbacks(countdownStep);
                hud.setCountdown(0);
                hud.setTarget(-1);
                hud.setPlaying(false);
                if (m.length >= 2) {
                    String w = m[1];
                    if (w.contains("RED")) redWins++;
                    else if (w.contains("BLUE")) blueWins++;
                    hud.setRoundStats(roundShots, roundHits, redWins, blueWins);
                    hud.setWinner(w);
                    sound.win();
                }
                break;
            }
            case Protocol.ERROR:
                if (m.length >= 2) Toast.makeText(this, m[1], Toast.LENGTH_LONG).show();
                finish();
                return;
        }
        startButton.setText(redWins + blueWins > 0 ? "REMATCH" : "START MATCH");
        startButton.setVisibility(myId == 1 && !playing && players.size() > 1
                ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDisconnected() {
        Toast.makeText(this, "Connection toot gaya", Toast.LENGTH_LONG).show();
        finish();
    }
}
