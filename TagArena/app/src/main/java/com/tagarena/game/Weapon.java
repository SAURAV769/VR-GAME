package com.tagarena.game;

/** Teen guns: damage, speed, magazine aur reload. */
public class Weapon {

    public static final String[] NAMES = {"PISTOL", "RIFLE", "SNIPER"};
    public static final int[] DAMAGE = {15, 8, 50};
    public static final int[] DELAY_MS = {350, 120, 1200};
    public static final int[] MAGAZINE = {12, 30, 4};
    public static final int[] RELOAD_MS = {1200, 2000, 2500};

    private final int[] ammo = MAGAZINE.clone();
    private int index;
    private long nextShotAt;
    private long reloadUntil;
    private int reloading = -1; // kaunsi gun reload ho rahi hai

    public int index() { return index; }
    public String name() { return NAMES[index]; }
    public int ammo() { update(); return ammo[index]; }
    public int magazine() { return MAGAZINE[index]; }
    public boolean isReloading() { update(); return reloading == index; }
    public boolean isAutomatic() { return index == 1; }

    /** 0..1 reload progress for HUD ring. */
    public float reloadProgress() {
        update();
        if (reloading != index) return 0f;
        float remaining = reloadUntil - System.currentTimeMillis();
        float total = RELOAD_MS[index];
        return Math.max(0f, Math.min(1f, 1f - remaining / total));
    }

    public void reset() {
        System.arraycopy(MAGAZINE, 0, ammo, 0, ammo.length);
        reloading = -1;
        nextShotAt = 0;
    }

    public void next() {
        update();
        reloading = -1; // gun badli to reload cancel
        index = (index + 1) % NAMES.length;
        nextShotAt = System.currentTimeMillis() + 300;
    }

    /** Goli chali to true. */
    public boolean fire() {
        update();
        long now = System.currentTimeMillis();
        if (reloading == index || now < nextShotAt) return false;
        if (ammo[index] <= 0) {
            reload();
            return false;
        }
        ammo[index]--;
        nextShotAt = now + DELAY_MS[index];
        return true;
    }

    public void reload() {
        update();
        if (reloading == index || ammo[index] == MAGAZINE[index]) return;
        reloading = index;
        reloadUntil = System.currentTimeMillis() + RELOAD_MS[index];
    }

    private void update() {
        if (reloading >= 0 && System.currentTimeMillis() >= reloadUntil) {
            ammo[reloading] = MAGAZINE[reloading];
            reloading = -1;
        }
    }
}