package com.tagarena.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Cyber AR HUD: visor brackets, team bars, ammo pips, laser beam, sparks, recoil & banners. */
public class HudView extends View {

    private static final class Spot {
        float x, y, r;
        long born;
    }

    private static final class Spark {
        float x, y, vx, vy;
        int color;
        long born;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF arcRect = new RectF();
    private final Random random = new Random();
    private final List<Spot> spots = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private List<Protocol.Player> players = new ArrayList<>();
    private int myId;
    private int weapon;
    private int ammo;
    private int magazine = Weapon.MAGAZINE[0];
    private float reloadProgress;
    private int target = -1;
    private boolean reloading;
    private boolean playing;
    private boolean lastHit;
    private float reloadAnim;
    private long shotAt;
    private long hurtAt;
    private long messageUntil;
    private int countdown; // 3, 2, 1, 0 (off)
    private String message = "";
    private String winner;
    private int roundShots;
    private int roundHits;
    private int redWins;
    private int blueWins;

    public HudView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setPlayers(List<Protocol.Player> list, int id) {
        players = list;
        myId = id;
        invalidate();
    }

    public void setWeapon(int index, int ammoLeft, int magSize, boolean isReloading, float progress) {
        weapon = index;
        ammo = ammoLeft;
        magazine = magSize;
        reloading = isReloading;
        reloadProgress = progress;
        invalidate();
    }

    public void setPlaying(boolean value) {
        playing = value;
        if (value) {
            winner = null;
            spots.clear();
            sparks.clear();
        }
        invalidate();
    }

    public void setCountdown(int value) {
        countdown = value;
        invalidate();
    }

    public void setRoundStats(int shots, int hits, int redW, int blueW) {
        roundShots = shots;
        roundHits = hits;
        redWins = redW;
        blueWins = blueW;
        invalidate();
    }

    public void setTarget(int color) {
        if (target != color) {
            target = color;
            invalidate();
        }
    }

    public void setWinner(String name) {
        winner = name;
        invalidate();
    }

    public void showMessage(String text) {
        message = text;
        messageUntil = SystemClock.uptimeMillis() + 2400;
        invalidate();
    }

    public void showShot(boolean hit) {
        shotAt = SystemClock.uptimeMillis();
        lastHit = hit;
        if (hit) spawnSparks(target >= 0 ? teamColor(target) : 0xFFFF3B30);
        invalidate();
    }

    private void spawnSparks(int color) {
        long now = SystemClock.uptimeMillis();
        int count = weapon == 2 ? 16 : weapon == 1 ? 7 : 10;
        for (int i = 0; i < count; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            float speed = 0.08f + random.nextFloat() * 0.22f;
            Spark s = new Spark();
            s.x = 0.5f;
            s.y = 0.5f;
            s.vx = (float) Math.cos(ang) * speed;
            s.vy = (float) Math.sin(ang) * speed;
            s.color = i % 3 == 0 ? Color.WHITE : color;
            s.born = now;
            sparks.add(s);
        }
    }

    public void showDamage(int amount) {
        long now = SystemClock.uptimeMillis();
        hurtAt = now;
        for (int i = 0; i < 4 + amount / 6; i++) {
            Spot s = new Spot();
            s.x = random.nextFloat();
            s.y = random.nextFloat();
            s.r = 0.025f + random.nextFloat() * 0.075f;
            s.born = now;
            spots.add(s);
        }
        invalidate();
    }

    private int teamColor(int team) {
        return team == 0 ? 0xFFFF453A : 0xFF3A8BFF;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = SystemClock.uptimeMillis();
        float w = getWidth();
        float h = getHeight();
        float u = h / 100f;

        float shotDuration = weapon == 2 ? 360f : 230f;
        float kick = shotAt == 0 ? 0 : Math.max(0, 1 - (now - shotAt) / shotDuration);
        float hurtFade = hurtAt == 0 ? 0 : Math.max(0, 1 - (now - hurtAt) / 420f);
        float targetReload = reloading ? 1f : 0f;
        reloadAnim += (targetReload - reloadAnim) * 0.25f;
        if (Math.abs(targetReload - reloadAnim) < 0.01f) reloadAnim = targetReload;

        Protocol.Player me = findMe();
        boolean lowHp = playing && me != null && me.hp > 0 && me.hp <= Protocol.MAX_HP * 0.35f;

        drawVisorFrame(canvas, w, h, u, hurtFade, lowHp, now);
        if (playing && (me == null || me.hp > 0)) {
            drawLaserAndBlaster(canvas, w, h, u, kick);
        }
        drawSparks(canvas, w, h, u, now);
        drawCrosshair(canvas, w / 2f, h / 2f, u, kick);
        drawSpots(canvas, w, h, now);
        drawTeamHud(canvas, w, h, u, me);

        if (countdown > 0) {
            text(canvas, String.valueOf(countdown), w / 2f, h * 0.56f, 22 * u,
                    0xFF00E5FF, Paint.Align.CENTER);
        }
        if (now < messageUntil) {
            drawPillMessage(canvas, w / 2f, h * 0.23f, u, message, now);
        }
        if (winner != null) {
            drawWinnerBanner(canvas, w, h, u, me);
        }
        if (me != null && playing && me.hp <= 0) {
            paint.setColor(0x55440000);
            canvas.drawRect(0, 0, w, h, paint);
            text(canvas, "OUT — AGLE ROUND KA WAIT KARO", w / 2f, h * 0.58f, 5.5f * u,
                    0xFFFF5252, Paint.Align.CENTER);
        }

        if (now < messageUntil || !spots.isEmpty() || !sparks.isEmpty()
                || kick > 0 || hurtFade > 0 || lowHp || countdown > 0
                || Math.abs(targetReload - reloadAnim) > 0.01f) {
            postInvalidateOnAnimation();
        }
    }

    private Protocol.Player findMe() {
        for (Protocol.Player p : players) {
            if (p.id == myId) return p;
        }
        return null;
    }

    private void drawVisorFrame(Canvas c, float w, float h, float u,
                                float hurtFade, boolean lowHp, long now) {
        // Low-HP pulsing crimson vignette or hit flash
        float edgeAlpha = hurtFade * 0.55f;
        if (lowHp) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(now / 180.0));
            edgeAlpha = Math.max(edgeAlpha, 0.14f + 0.22f * pulse);
        }
        if (edgeAlpha > 0.01f) {
            RadialGradient vig = new RadialGradient(
                    w / 2f, h / 2f, Math.max(w, h) * 0.62f,
                    new int[]{0x00FF0000, Color.argb((int) (edgeAlpha * 255), 220, 0, 20)},
                    new float[]{0.55f, 1f}, Shader.TileMode.CLAMP);
            paint.setShader(vig);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }

        // Crisp tactical corner brackets
        float pad = 2.6f * u;
        float len = 7.5f * u;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.5f * u);
        paint.setColor(0x6600E5FF);
        // top-left
        c.drawLine(pad, pad, pad + len, pad, paint);
        c.drawLine(pad, pad, pad, pad + len, paint);
        // top-right
        c.drawLine(w - pad, pad, w - pad - len, pad, paint);
        c.drawLine(w - pad, pad, w - pad, pad + len, paint);
        // bottom-left
        c.drawLine(pad, h - pad, pad + len, h - pad, paint);
        c.drawLine(pad, h - pad, pad, h - pad - len, paint);
        // bottom-right
        c.drawLine(w - pad, h - pad, w - pad - len, h - pad, paint);
        c.drawLine(w - pad, h - pad, w - pad, h - pad - len, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawCrosshair(Canvas c, float x, float y, float u, float kick) {
        float expand = kick * 3.0f * u;
        boolean locked = target >= 0 && playing;
        int col = locked ? teamColor(target) : Color.WHITE;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.6f * u);
        paint.setColor(col);

        if (reloading) {
            // Circular reload progress arc around crosshair
            float r = 7.2f * u;
            arcRect.set(x - r, y - r, x + r, y + r);
            paint.setColor(0x55FFFFFF);
            c.drawArc(arcRect, 0, 360, false, paint);
            paint.setColor(0xFF00E5FF);
            paint.setStrokeWidth(0.95f * u);
            c.drawArc(arcRect, -90, 360f * reloadProgress, false, paint);
        } else {
            c.drawCircle(x, y, 4.6f * u + expand, paint);
            c.drawLine(x - 9.2f * u - expand, y, x - 5.2f * u - expand, y, paint);
            c.drawLine(x + 5.2f * u + expand, y, x + 9.2f * u + expand, y, paint);
            c.drawLine(x, y - 9.2f * u - expand, x, y - 5.2f * u - expand, paint);
            c.drawLine(x, y + 5.2f * u + expand, x, y + 9.2f * u + expand, paint);
            if (locked) {
                // Target lock diamond around enemy
                float d = 7.8f * u + expand * 0.5f;
                path.rewind();
                path.moveTo(x, y - d);
                path.lineTo(x + d, y);
                path.lineTo(x, y + d);
                path.lineTo(x - d, y);
                path.close();
                paint.setStrokeWidth(0.45f * u);
                c.drawPath(path, paint);
            }
        }

        // Center dot
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(locked ? col : 0xFF00E5FF);
        c.drawCircle(x, y, 0.75f * u, paint);

        // Hit-marker X flash
        if (kick > 0.08f && lastHit) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.argb((int) (255 * kick), 255, 70, 60));
            paint.setStrokeWidth(0.95f * u);
            float d1 = 2.0f * u;
            float d2 = (5.4f + kick * 1.8f) * u;
            c.drawLine(x - d2, y - d2, x - d1, y - d1, paint);
            c.drawLine(x + d1, y - d1, x + d2, y - d2, paint);
            c.drawLine(x - d2, y + d2, x - d1, y + d1, paint);
            c.drawLine(x + d1, y + d1, x + d2, y + d2, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawLaserAndBlaster(Canvas c, float w, float h, float u, float kick) {
        float length = weapon == 0 ? 38 : weapon == 1 ? 56 : 74;
        float angle = 22f + kick * (weapon == 2 ? 12f : weapon == 1 ? 5f : 7.5f);
        float baseX = w + kick * (weapon == 2 ? 8 : 5) * u;
        float baseY = h + kick * (weapon == 2 ? 6.5f : 3.5f) * u + reloadAnim * 18 * u;
        float tipLocalX = -length - 8;
        float tipLocalY = -29.5f;
        double rad = Math.toRadians(angle);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float muzzleX = baseX + (tipLocalX * cos - tipLocalY * sin) * u;
        float muzzleY = baseY + (tipLocalX * sin + tipLocalY * cos) * u;
        float cx = w / 2f;
        float cy = h / 2f;

        int weaponAccent = weapon == 2 ? 0xB388FF : weapon == 1 ? 0xFFD54A : 0x00E5FF;
        int beamRgb = lastHit && kick > 0 ? 0xFF3B30
                : target >= 0 ? (teamColor(target) & 0xFFFFFF)
                : weaponAccent;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        // Aiming laser sight
        if (reloadAnim < 0.2f) {
            paint.setColor((target >= 0 ? 0xBB000000 : 0x44000000) | beamRgb);
            paint.setStrokeWidth((target >= 0 ? 0.55f : 0.35f) * u);
            c.drawLine(muzzleX, muzzleY, cx, cy, paint);
        }
        // Multi-layer laser blast beam
        if (kick > 0.02f) {
            int glowA = (int) (135 * kick);
            int midA = (int) (240 * kick);
            int coreA = (int) (255 * kick);
            float scale = weapon == 2 ? 2.0f : weapon == 1 ? 0.95f : 1.25f;

            paint.setColor((glowA << 24) | beamRgb);
            paint.setStrokeWidth(4.0f * u * scale);
            c.drawLine(muzzleX, muzzleY, cx, cy, paint);

            paint.setColor((midA << 24) | beamRgb);
            paint.setStrokeWidth(1.6f * u * scale);
            c.drawLine(muzzleX, muzzleY, cx, cy, paint);

            paint.setColor(Color.argb(coreA, 255, 255, 255));
            paint.setStrokeWidth(0.55f * u * scale);
            c.drawLine(muzzleX, muzzleY, cx, cy, paint);

            // Expanding impact ring at crosshair
            float ringR = (2.5f + (1f - kick) * 9.0f) * u * scale;
            paint.setColor((glowA << 24) | beamRgb);
            paint.setStrokeWidth(0.65f * u);
            c.drawCircle(cx, cy, ringR, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor((glowA << 24) | beamRgb);
            c.drawCircle(cx, cy, (2.2f + 2.6f * kick) * u * scale, paint);
            paint.setColor(Color.argb(coreA, 255, 255, 255));
            c.drawCircle(cx, cy, (1.0f + 1.3f * kick) * u, paint);
            c.drawCircle(muzzleX, muzzleY, (2.0f + 2.2f * kick) * u, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // Cyber blaster model
        c.save();
        c.translate(baseX, baseY);
        c.rotate(angle);

        polygon(c, u, 0xFF121620, -24, -22, -12, -22, -5, 10, -20, 10);   // grip
        polygon(c, u, 0xFF2B3242, -42, -37, 8, -37, 8, -17, -42, -19);    // receiver
        polygon(c, u, 0xFF1A1F2A, -length - 8, -33, -42, -34, -42, -23, -length - 8, -26); // barrel
        polygon(c, u, 0xFF53607A, -42, -37, 8, -37, 8, -32, -42, -32);    // top rail
        polygon(c, u, 0xFF000000 | weaponAccent, -38, -27, -6, -27, -6, -24.5f, -38, -24.5f); // energy strip

        if (weapon == 1) {
            polygon(c, u, 0xFF121620, -37, -19, -27, -19, -31, 2, -41, 0); // rifle foregrip
            polygon(c, u, 0xFF000000 | weaponAccent, -58, -31, -46, -31, -46, -28.5f, -58, -28.5f);
        } else if (weapon == 2) {
            polygon(c, u, 0xFF11151E, -38, -46, -4, -46, -4, -38, -38, -38); // scope
            polygon(c, u, 0xFF000000 | weaponAccent, -74, -31.5f, -46, -31.5f, -46, -28f, -74, -28f); // rail coils
        }

        if (kick > 0.25f) {
            float tip = -length - 8;
            polygon(c, u, 0xFFFFE066, tip, -33, tip - 16, -40, tip - 8, -31,
                    tip - 20, -29, tip - 8, -26, tip - 15, -19, tip, -26);
        }
        c.restore();
    }

    private void drawSparks(Canvas c, float w, float h, float u, long now) {
        Iterator<Spark> it = sparks.iterator();
        while (it.hasNext()) {
            Spark s = it.next();
            float age = (now - s.born) / 360f;
            if (age >= 1f) {
                it.remove();
                continue;
            }
            float x = (s.x + s.vx * age) * w;
            float y = (s.y + s.vy * age + 0.08f * age * age) * h;
            int a = (int) ((1f - age) * 255);
            paint.setColor((a << 24) | (s.color & 0xFFFFFF));
            c.drawCircle(x, y, (1.1f * (1f - age * 0.6f)) * u, paint);
        }
    }

    private void polygon(Canvas c, float u, int color, float... points) {
        path.rewind();
        path.moveTo(points[0] * u, points[1] * u);
        for (int i = 2; i < points.length; i += 2) {
            path.lineTo(points[i] * u, points[i + 1] * u);
        }
        path.close();
        paint.setColor(color);
        c.drawPath(path, paint);
    }

    private void drawSpots(Canvas c, float w, float h, long now) {
        Iterator<Spot> it = spots.iterator();
        while (it.hasNext()) {
            Spot s = it.next();
            float life = 1 - (now - s.born) / 1800f;
            if (life <= 0) {
                it.remove();
                continue;
            }
            paint.setColor(Color.argb((int) (185 * life), 190, 0, 20));
            float x = s.x * w;
            float y = s.y * h;
            float r = s.r * h;
            c.drawCircle(x, y, r, paint);
            c.drawCircle(x + r, y + r * 0.4f, r * 0.45f, paint);
            c.drawCircle(x - r * 0.7f, y - r * 0.8f, r * 0.35f, paint);
        }
    }

    private void drawTeamHud(Canvas c, float w, float h, float u, Protocol.Player me) {
        int redHp = 0, blueHp = 0, redCount = 0, blueCount = 0;
        for (Protocol.Player p : players) {
            if (p.color == 0) {
                redCount++;
                redHp = Math.max(redHp, p.hp);
            } else {
                blueCount++;
                blueHp = Math.max(blueHp, p.hp);
            }
        }

        // Top-center RED vs BLUE tactical HP bars
        float cx = w / 2f;
        float barW = 28 * u;
        float barH = 4.2f * u;
        float top = 3.2f * u;
        float gap = 5.5f * u;

        // RED bar (left, fills toward center)
        paint.setColor(0xAA0A1020);
        c.drawRoundRect(cx - gap - barW, top, cx - gap, top + barH, 1.2f * u, 1.2f * u, paint);
        float redFrac = redCount > 0 ? Math.min(1f, redHp / (float) Protocol.MAX_HP) : 0f;
        paint.setColor(0xFFFF453A);
        c.drawRoundRect(cx - gap - barW * redFrac, top, cx - gap, top + barH, 1.2f * u, 1.2f * u, paint);
        text(c, "RED " + redHp, cx - gap - barW * 0.5f, top + 3.2f * u, 2.8f * u,
                Color.WHITE, Paint.Align.CENTER);

        // BLUE bar (right, fills outward)
        paint.setColor(0xAA0A1020);
        c.drawRoundRect(cx + gap, top, cx + gap + barW, top + barH, 1.2f * u, 1.2f * u, paint);
        float blueFrac = blueCount > 0 ? Math.min(1f, blueHp / (float) Protocol.MAX_HP) : 0f;
        paint.setColor(0xFF3A8BFF);
        c.drawRoundRect(cx + gap, top, cx + gap + barW * blueFrac, top + barH, 1.2f * u, 1.2f * u, paint);
        text(c, "BLUE " + blueHp, cx + gap + barW * 0.5f, top + 3.2f * u, 2.8f * u,
                Color.WHITE, Paint.Align.CENTER);

        // Center score badge
        paint.setColor(0xCC0A1428);
        c.drawRoundRect(cx - 4.8f * u, top - 0.4f * u, cx + 4.8f * u, top + barH + 0.4f * u,
                1.5f * u, 1.5f * u, paint);
        text(c, redWins + " : " + blueWins, cx, top + 3.2f * u, 2.8f * u,
                0xFF00E5FF, Paint.Align.CENTER);

        // Compact player list top-left (capped above fire controls)
        float y = 6.5f * u;
        float maxY = h * 0.52f;
        int hidden = 0;
        for (Protocol.Player p : players) {
            if (y > maxY) { hidden++; continue; }
            String tag = p.name + (p.id == myId ? "★" : "") + "  K:" + p.kills;
            text(c, tag, 4.2f * u, y, 3.2f * u, teamColor(p.color), Paint.Align.LEFT);
            y += 4.6f * u;
        }
        if (hidden > 0) {
            text(c, "+" + hidden + " more", 4.2f * u, y, 2.9f * u, Color.LTGRAY, Paint.Align.LEFT);
        }

        // Bottom-center Weapon & Ammo Pip card
        if (me == null || !playing) return;
        float cardW = 36 * u;
        float cardH = 9.5f * u;
        float cardTop = h - cardH - 2.6f * u;
        paint.setColor(0xBB091224);
        c.drawRoundRect(cx - cardW / 2f, cardTop, cx + cardW / 2f, cardTop + cardH,
                2f * u, 2f * u, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.4f * u);
        paint.setColor(0x6600E5FF);
        c.drawRoundRect(cx - cardW / 2f, cardTop, cx + cardW / 2f, cardTop + cardH,
                2f * u, 2f * u, paint);
        paint.setStyle(Paint.Style.FILL);

        String wLabel = Weapon.NAMES[weapon] + "   "
                + (reloading ? "RELOADING..." : ammo + "/" + magazine);
        text(c, wLabel, cx, cardTop + 4.3f * u, 3.4f * u, Color.WHITE, Paint.Align.CENTER);

        // Ammo pips bar
        float pipAreaW = cardW - 6 * u;
        float gapPip = 0.6f * u;
        float pipW = (pipAreaW - gapPip * (magazine - 1)) / magazine;
        float pipTop = cardTop + 6.0f * u;
        float pipBottom = cardTop + 7.8f * u;
        float startX = cx - pipAreaW / 2f;
        for (int i = 0; i < magazine; i++) {
            paint.setColor(reloading ? 0x5500E5FF : (i < ammo ? 0xFF00E5FF : 0x33FFFFFF));
            c.drawRect(startX + i * (pipW + gapPip), pipTop,
                    startX + i * (pipW + gapPip) + pipW, pipBottom, paint);
        }
    }

    private void drawPillMessage(Canvas c, float cx, float cy, float u, String msg, long now) {
        float fade = Math.min(1f, (messageUntil - now) / 400f);
        paint.setTextSize(4.2f * u);
        float tw = paint.measureText(msg);
        float pw = tw + 6 * u;
        float ph = 6.5f * u;
        paint.setColor(Color.argb((int) (190 * fade), 8, 16, 34));
        c.drawRoundRect(cx - pw / 2f, cy - ph * 0.72f, cx + pw / 2f, cy + ph * 0.28f,
                2f * u, 2f * u, paint);
        text(c, msg, cx, cy, 4.2f * u, Color.argb((int) (255 * fade), 255, 255, 255),
                Paint.Align.CENTER);
    }

    private void drawWinnerBanner(Canvas c, float w, float h, float u, Protocol.Player me) {
        float cx = w / 2f;
        float cy = h * 0.40f;
        float bw = 68 * u;
        float bh = 22 * u;
        boolean won = me != null && winner.contains(Protocol.COLOR_NAMES[me.color]);
        int accent = winner.contains("RED") ? 0xFFFF453A
                : winner.contains("BLUE") ? 0xFF3A8BFF : 0xFFFFD54A;

        paint.setColor(0xDD081122);
        c.drawRoundRect(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f,
                3f * u, 3f * u, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.75f * u);
        paint.setColor(accent);
        c.drawRoundRect(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f,
                3f * u, 3f * u, paint);
        paint.setStyle(Paint.Style.FILL);

        String title = me == null ? winner : (won ? "VICTORY!" : "DEFEAT");
        text(c, title, cx, cy - 2 * u, 7.2f * u, accent, Paint.Align.CENTER);
        text(c, "WINNER: " + winner, cx, cy + 4.0f * u, 3.8f * u, Color.WHITE, Paint.Align.CENTER);
        int acc = roundShots > 0 ? Math.round(100f * roundHits / roundShots) : 0;
        text(c, "HITS " + roundHits + "/" + roundShots + "  (" + acc + "%)",
                cx, cy + 8.6f * u, 3.1f * u, 0xFFB0C7DE, Paint.Align.CENTER);
    }

    private void text(Canvas c, String value, float x, float y, float size,
                      int color, Paint.Align align) {
        paint.setTextSize(size);
        paint.setTextAlign(align);
        paint.setColor(color);
        paint.setShadowLayer(size / 5, 0, 0, Color.BLACK);
        c.drawText(value, x, y, paint);
        paint.clearShadowLayer();
    }
}
