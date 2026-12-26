package com.tagarena.game;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/** Saari awaazein code se banti hain (SoundPool + WAV cache), koi external file nahi chahiye. */
public class SoundFx {

    private static final int RATE = 22050;

    private final Vibrator vibrator;
    private final SoundPool pool;
    private final int[] shots = new int[Weapon.NAMES.length];
    private final int hurt;
    private final int reload;
    private final int hit;
    private final int kill;
    private final int swap;
    private final int empty;
    private final int beep;
    private final int go;
    private final int win;

    public SoundFx(Context context) {
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        pool = new SoundPool.Builder()
                .setMaxStreams(8)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();

        File dir = context.getCacheDir();
        shots[0] = load(dir, "shot_pistol.wav", synthSweep(170, 1900, 210, 0.10f, 1.6f));
        shots[1] = load(dir, "shot_rifle.wav", synthSweep(95, 1450, 340, 0.18f, 1.7f));
        shots[2] = load(dir, "shot_sniper.wav", synthSweep(520, 2500, 65, 0.24f, 2.0f));
        hurt = load(dir, "hurt.wav", synthSweep(260, 190, 72, 0.25f, 1.8f));
        reload = load(dir, "reload.wav", synthChime(new int[]{700, 1050}, 65));
        hit = load(dir, "hit.wav", synthSweep(65, 2200, 1500, 0.04f, 1.2f));
        kill = load(dir, "kill.wav", synthChime(new int[]{660, 880, 1320}, 90));
        swap = load(dir, "swap.wav", synthSweep(55, 620, 960, 0.08f, 1.1f));
        empty = load(dir, "empty.wav", synthSweep(40, 420, 180, 0.35f, 1.3f));
        beep = load(dir, "beep.wav", synthSweep(120, 780, 780, 0.02f, 1.0f));
        go = load(dir, "go.wav", synthChime(new int[]{880, 1320}, 120));
        win = load(dir, "win.wav", synthChime(new int[]{523, 659, 784, 1046}, 120));
    }

    public void shot(int weapon) {
        if (weapon >= 0 && weapon < shots.length) play(shots[weapon], 1f);
        vibrate(weapon == 2 ? 90 : weapon == 1 ? 18 : 30);
    }

    public void hit() { play(hit, 0.85f); }
    public void kill() { play(kill, 1f); vibrate(140); }
    public void swap() { play(swap, 0.7f); }
    public void empty() { play(empty, 0.75f); }
    public void beep(boolean isGo) { play(isGo ? go : beep, 0.9f); }
    public void win() { play(win, 1f); }

    public void damage() {
        play(hurt, 1f);
        vibrate(280);
    }

    public void reload() {
        play(reload, 0.9f);
    }

    public void release() {
        pool.release();
    }

    private int load(File dir, String name, short[] samples) {
        File file = new File(dir, name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            int dataBytes = samples.length * 2;
            ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            header.put(new byte[]{'R', 'I', 'F', 'F'});
            header.putInt(36 + dataBytes);
            header.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
            header.putInt(16);
            header.putShort((short) 1);
            header.putShort((short) 1);
            header.putInt(RATE);
            header.putInt(RATE * 2);
            header.putShort((short) 2);
            header.putShort((short) 16);
            header.put(new byte[]{'d', 'a', 't', 'a'});
            header.putInt(dataBytes);
            out.write(header.array());

            ByteBuffer pcm = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
            for (short s : samples) pcm.putShort(s);
            out.write(pcm.array());
        } catch (IOException e) {
            return 0;
        }
        return pool.load(file.getAbsolutePath(), 1);
    }

    private short[] synthSweep(int ms, int startHz, int endHz, float noise, float drive) {
        short[] data = new short[RATE * ms / 1000];
        Random random = new Random(1);
        double phase = 0;
        for (int i = 0; i < data.length; i++) {
            float t = (float) i / data.length;
            double hz = startHz * Math.pow((double) endHz / startHz, t);
            phase += 2 * Math.PI * hz / RATE;

            double tone = Math.sin(phase) + 0.4 * Math.sin(2 * phase)
                    + 0.25 * Math.sin(0.5 * phase);
            double hiss = random.nextFloat() * 2 - 1;
            double click = i < RATE / 100 ? hiss * 0.75 : 0;
            double value = tone * (1 - noise) + hiss * noise + click;

            value = Math.tanh(value * drive);
            data[i] = (short) (value * Math.pow(1 - t, 1.45) * 30000);
        }
        return data;
    }

    private short[] synthChime(int[] freqs, int noteMs) {
        int noteLen = RATE * noteMs / 1000;
        short[] data = new short[noteLen * freqs.length];
        for (int n = 0; n < freqs.length; n++) {
            double phase = 0;
            for (int i = 0; i < noteLen; i++) {
                float t = (float) i / noteLen;
                phase += 2 * Math.PI * freqs[n] / RATE;
                double env = Math.min(1f, t * 12f) * Math.pow(1 - t, 1.2);
                double value = Math.sin(phase) + 0.3 * Math.sin(2 * phase);
                data[n * noteLen + i] = (short) (Math.tanh(value) * env * 25000);
            }
        }
        return data;
    }

    private void play(int id, float volume) {
        if (id != 0) pool.play(id, volume, volume, 1, 0, 1f);
    }

    @SuppressWarnings("deprecation")
    private void vibrate(int ms) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms,
                    VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            vibrator.vibrate(ms);
        }
    }
}
