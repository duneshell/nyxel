package dev.apex.audio;

import dev.apex.Apex;
import dev.apex.misc.AudioDevice;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.instance.TickableSoundInstance;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.SoundSystemLogger;
import paulscode.sound.codecs.CodecJOrbis;

public final class Audio {
    private Audio() {}

    public static volatile boolean failed;
    private static boolean wanted;
    private static SoundManager manager;
    private static GameOptions options;
    private static int ticks;
    private static final IdentityHashMap<SoundInstance, Voice> VOICES = new IdentityHashMap<>();
    private static final ArrayList<Voice> LIST = new ArrayList<>();
    private static final ArrayList<Object[]> DELAYED = new ArrayList<>();
    private static boolean fellBack;

    private static final ConcurrentLinkedQueue<Voice> INCOMING = new ConcurrentLinkedQueue<>();
    private static volatile Thread thread;
    private static volatile boolean stopThread, paused;
    private static volatile float master = 1.0F;
    private static volatile float lx, ly, lz, fx, fy, fz, ux, uy, uz = 0;
    private static volatile int listenerVersion;
    private static volatile int activeVoices;

    public static boolean active() {
        return !failed;
    }

    public static boolean fallBack() {
        if (failed && !fellBack) {
            fellBack = true;
            return true;
        }
        return false;
    }

    public static boolean running() {
        return thread != null;
    }

    public static int fill() {
        return activeVoices * 100 / Math.max(1, poolSize);
    }

    static final class Voice {
        final SoundInstance inst;
        final Sound sound;
        final SoundCategory cat;
        final Identifier file;
        final boolean loop, stream, relative;
        final float range;
        final int rank;
        volatile float gain, pitch, x, y, z;
        volatile boolean stopped, done, cancelled;
        int src = -1;
        Pcm pcm;
        StreamFeed feed;
        float aGain = -1, aPitch = -1, aX = Float.NaN, aY, aZ;
        long startedAt;
        int[] bufs;
        final java.util.ArrayDeque<Integer> free = new java.util.ArrayDeque<>();
        int queued;
        boolean pausedHere, ended;

        Voice(SoundInstance inst, Sound sound, SoundCategory cat, boolean loop, float range) {
            this.inst = inst;
            this.sound = sound;
            this.cat = cat;
            this.file = sound.getLocation();
            this.loop = loop;
            this.stream = sound.isStream();
            this.relative = inst.getAttenuationType() == SoundInstance.Attenuation.NONE;
            this.range = range;
            this.rank = rank(cat);
        }
    }

    private static int rank(SoundCategory c) {
        if (c == null) {
            return 5;
        }
        switch (c) {
            case MASTER:
                return 0;
            case MUSIC:
                return 1;
            case RECORDS:
                return 2;
            case PLAYERS:
                return 3;
            case MOBS:
                return 4;
            case BLOCKS:
                return 5;
            case ANIMALS:
                return 6;
            case WEATHER:
                return 7;
            default:
                return 8;
        }
    }

    public static void reload(SoundManager m, GameOptions o) {
        close();
        manager = m;
        options = o;
        wanted = true;
        failed = false;
        fellBack = false;
        stopThread = false;
        paused = false;
        master = o.getSoundCategoryVolume(SoundCategory.MASTER);
        final Thread t = new Thread(Audio::run, "Apex-Audio");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    public static void close() {
        if (!wanted) {
            return;
        }
        stop();
        wanted = false;
        stopThread = true;
        final Thread t = thread;
        if (t != null) {
            LockSupport.unpark(t);
            try {
                t.join(1500L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        thread = null;
        INCOMING.clear();
    }

    public static void stop() {
        if (!wanted) {
            return;
        }
        for (int i = 0; i < LIST.size(); i++) {
            LIST.get(i).stopped = true;
        }
        LIST.clear();
        VOICES.clear();
        DELAYED.clear();
        wake();
    }

    public static void stop(SoundInstance inst) {
        final Voice v = VOICES.get(inst);
        if (v != null) {
            v.cancelled = true;
            v.stopped = true;
            wake();
        }
    }

    public static boolean isPlaying(SoundInstance inst) {
        final Voice v = VOICES.get(inst);
        return v != null && !v.done;
    }

    public static void pause() {
        paused = true;
        wake();
    }

    public static void resume() {
        paused = false;
        wake();
    }

    public static void play(SoundInstance inst, int delay) {
        DELAYED.add(new Object[] {inst, ticks + delay});
    }

    public static void setVolume(SoundCategory cat, float f) {
        if (!wanted) {
            return;
        }
        if (cat == SoundCategory.MASTER) {
            master = f;
            wake();
            return;
        }
        for (int i = LIST.size() - 1; i >= 0; i--) {
            final Voice v = LIST.get(i);
            if (v.cat == cat) {
                final float g = volume(v.inst, v.sound, cat);
                if (g <= 0.0F) {
                    stop(v.inst);
                } else {
                    v.gain = g;
                }
            }
        }
        wake();
    }

    private static float volume(SoundInstance inst, Sound sound, SoundCategory c) {
        return (float) MathHelper.clamp(inst.getVolume() * sound.getPitch(), 0.0, 1.0)
                * (c != null && c != SoundCategory.MASTER
                        ? options.getSoundCategoryVolume(c)
                        : 1.0F);
    }

    private static float pitch(SoundInstance inst, Sound sound) {
        return (float) MathHelper.clamp(inst.getPitch() * sound.getVolume(), 0.5, 2.0);
    }

    public static void play(SoundInstance inst) {
        if (!wanted || failed) {
            return;
        }
        if (options.getSoundCategoryVolume(SoundCategory.MASTER) <= 0.0F) {
            return;
        }
        final SoundPool pool = manager.get(inst.getLocation());
        if (pool == null) {
            Apex.LOG.warn("Unable to play unknown soundEvent: {}", inst.getLocation());
            return;
        }
        final Sound sound = pool.get();
        if (sound == SoundManager.MISSING_SOUND) {
            Apex.LOG.warn("Unable to play empty soundEvent: {}", pool.getLocation());
            return;
        }
        final SoundCategory cat = pool.getCategory();
        final float vol = volume(inst, sound, cat);
        if (vol == 0.0F) {
            return;
        }
        float range = 16.0F;
        if (inst.getVolume() > 1.0F) {
            range *= inst.getVolume();
        }
        final boolean loop = inst.isLooping() && inst.getPeriod() == 0;
        final Voice v = new Voice(inst, sound, cat, loop, range);
        v.gain = vol;
        v.pitch = pitch(inst, sound);
        v.x = inst.getX();
        v.y = inst.getY();
        v.z = inst.getZ();
        VOICES.put(inst, v);
        LIST.add(v);
        INCOMING.add(v);
        wake();
    }

    public static void tick() {
        ticks++;
        if (!wanted) {
            return;
        }
        for (int i = 0, n = LIST.size(); i < n; i++) {
            final Voice v = LIST.get(i);
            if (v.inst instanceof TickableSoundInstance && !v.stopped) {
                final TickableSoundInstance t = (TickableSoundInstance) v.inst;
                t.tick();
                if (t.isStopped()) {
                    v.cancelled = true;
                    v.stopped = true;
                } else {
                    v.gain = volume(t, v.sound, v.cat);
                    v.pitch = pitch(t, v.sound);
                    v.x = t.getX();
                    v.y = t.getY();
                    v.z = t.getZ();
                }
            }
        }
        for (int i = LIST.size() - 1; i >= 0; i--) {
            final Voice v = LIST.get(i);
            if (v.done) {
                LIST.remove(i);
                VOICES.remove(v.inst);
                final int period = v.inst.getPeriod();
                if (!v.cancelled && v.inst.isLooping() && period > 0) {
                    DELAYED.add(new Object[] {v.inst, ticks + period});
                }
            }
        }
        for (Iterator<Object[]> it = DELAYED.iterator(); it.hasNext(); ) {
            final Object[] d = it.next();
            if (ticks >= (Integer) d[1]) {
                it.remove();
                final SoundInstance s = (SoundInstance) d[0];
                if (s instanceof TickableSoundInstance) {
                    ((TickableSoundInstance) s).tick();
                }
                play(s);
            }
        }
    }

    public static void updateListener(PlayerEntity p, float f) {
        if (!wanted || p == null) {
            return;
        }
        final float g = p.prevPitch + (p.pitch - p.prevPitch) * f;
        final float h = p.prevYaw + (p.yaw - p.prevYaw) * f;
        final double d = p.prevX + (p.x - p.prevX) * f;
        final double e = p.prevY + (p.y - p.prevY) * f + p.getEyeHeight();
        final double i = p.prevZ + (p.z - p.prevZ) * f;
        final float j = MathHelper.cos((h + 90.0F) * (float) (Math.PI / 180.0));
        final float k = MathHelper.sin((h + 90.0F) * (float) (Math.PI / 180.0));
        final float l = MathHelper.cos(-g * (float) (Math.PI / 180.0));
        final float m = MathHelper.sin(-g * (float) (Math.PI / 180.0));
        final float n = MathHelper.cos((-g + 90.0F) * (float) (Math.PI / 180.0));
        final float o = MathHelper.sin((-g + 90.0F) * (float) (Math.PI / 180.0));
        lx = (float) d;
        ly = (float) e;
        lz = (float) i;
        fx = j * l;
        fy = m;
        fz = k * l;
        ux = j * n;
        uy = o;
        uz = k * n;
        listenerVersion++;
    }

    private static void wake() {
        final Thread t = thread;
        if (t != null) {
            LockSupport.unpark(t);
        }
    }

    static final class Pcm {
        volatile byte[] data;
        volatile int channels, rate;
        volatile boolean bad;
        int buffer;
        int users;
        long used;
        int bytes;
    }

    private static final HashMap<Identifier, Pcm> CACHE = new HashMap<>();
    private static long cacheBytes;
    private static final long CACHE_MAX = 384L << 20;
    private static ExecutorService decoders;

    private static URL url(final Identifier id) {
        final String s =
                String.format("%s:%s:%s", "mcsounddomain", id.getNamespace(), id.getPath());
        final URLStreamHandler h =
                new URLStreamHandler() {
                    @Override
                    protected URLConnection openConnection(URL u) {
                        return new URLConnection(u) {
                            @Override
                            public void connect() {}

                            @Override
                            public InputStream getInputStream() throws IOException {
                                return Minecraft.getInstance()
                                        .getResourceManager()
                                        .getResource(id)
                                        .asStream();
                            }
                        };
                    }
                };
        try {
            return new URL(null, s, h);
        } catch (MalformedURLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Pcm pcm(final Identifier id) {
        Pcm p = CACHE.get(id);
        if (p == null) {
            final Pcm q = new Pcm();
            p = q;
            CACHE.put(id, q);
            final URL u = url(id);
            decoders.execute(
                    () -> {
                        CodecJOrbis c = new CodecJOrbis();
                        try {
                            if (!c.initialize(u)) {
                                q.bad = true;
                                return;
                            }
                            final SoundBuffer b = c.readAll();
                            if (b == null || b.audioData == null || b.audioData.length == 0) {
                                q.bad = true;
                                return;
                            }
                            q.channels = b.audioFormat.getChannels();
                            q.rate = (int) b.audioFormat.getSampleRate();
                            q.data = b.audioData;
                        } catch (Throwable t) {
                            q.bad = true;
                        } finally {
                            try {
                                c.cleanup();
                            } catch (Throwable ignored) {
                            }
                        }
                        LockSupport.unpark(thread);
                    });
        }
        p.used = System.nanoTime();
        return p;
    }

    static final class StreamFeed implements Runnable {
        final URL u;
        final boolean loop;
        final ConcurrentLinkedQueue<byte[]> chunks = new ConcurrentLinkedQueue<>();
        volatile int count;
        volatile boolean end, quit, started;
        volatile int channels = 2, rate = 44100;

        StreamFeed(URL u, boolean loop) {
            this.u = u;
            this.loop = loop;
        }

        @Override
        public void run() {
            CodecJOrbis c = null;
            try {
                while (!quit) {
                    if (c == null) {
                        c = new CodecJOrbis();
                        if (!c.initialize(u)) {
                            break;
                        }
                    }
                    if (count >= 4) {
                        Thread.sleep(15L);
                        continue;
                    }
                    final SoundBuffer b = c.read();
                    if (b == null || b.audioData == null || b.audioData.length == 0) {
                        if (loop && !quit) {
                            c.cleanup();
                            c = null;
                            continue;
                        }
                        break;
                    }
                    channels = b.audioFormat.getChannels();
                    rate = (int) b.audioFormat.getSampleRate();
                    chunks.add(b.audioData);
                    count++;
                    started = true;
                    LockSupport.unpark(thread);
                }
            } catch (Throwable t) {
            } finally {
                try {
                    if (c != null) {
                        c.cleanup();
                    }
                } catch (Throwable ignored) {
                }
                end = true;
                LockSupport.unpark(thread);
            }
        }
    }

    private static volatile int poolSize = 1;
    private static float aMaster = -1;
    private static int[] sources = new int[0];
    private static boolean[] used = new boolean[0];
    private static final ArrayList<Voice> ACTIVE = new ArrayList<>();
    private static final IntBuffer ONE = BufferUtils.createIntBuffer(1);
    private static final IntBuffer FOUR = BufferUtils.createIntBuffer(4);
    private static final FloatBuffer ORIENT = BufferUtils.createFloatBuffer(6);
    private static int seenListener;

    private static boolean initAl() throws Exception {
        AL.create();
        AL10.alGetError();
        sources = new int[64];
        int n = 0;
        for (; n < 64; n++) {
            try {
                ONE.clear();
                AL10.alGenSources(ONE);
                if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                    break;
                }
                sources[n] = ONE.get(0);
            } catch (Throwable t) {
                break;
            }
        }
        if (n < 4) {
            return false;
        }
        poolSize = n;
        used = new boolean[n];
        AL10.alDistanceModel(0xD004);
        AL10.alListenerf(AL10.AL_GAIN, master);
        aMaster = master;
        seenListener = -1;
        return true;
    }

    private static void shutdownAl() {
        try {
            for (int i = 0; i < ACTIVE.size(); i++) {
                release(ACTIVE.get(i), true);
            }
            ACTIVE.clear();
            for (Pcm p : CACHE.values()) {
                if (p.buffer != 0) {
                    ONE.clear();
                    ONE.put(p.buffer).flip();
                    AL10.alDeleteBuffers(ONE);
                }
            }
            CACHE.clear();
            cacheBytes = 0;
            for (int i = 0; i < poolSize && i < sources.length; i++) {
                if (sources[i] != 0) {
                    ONE.clear();
                    ONE.put(sources[i]).flip();
                    AL10.alDeleteSources(ONE);
                }
            }
            sources = new int[0];
            used = new boolean[0];
            activeVoices = 0;
        } catch (Throwable ignored) {
        }
        try {
            if (AL.isCreated()) {
                AL.destroy();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void run() {
        decoders =
                Executors.newFixedThreadPool(
                        2,
                        r -> {
                            final Thread t = new Thread(r, "Apex-AudioDecode");
                            t.setDaemon(true);
                            return t;
                        });
        try {
            SoundSystemConfig.setLogger(
                    new SoundSystemLogger() {
                        @Override
                        public void message(String s, int i) {}

                        @Override
                        public void importantMessage(String s, int i) {}

                        @Override
                        public void errorMessage(String c, String m, int i) {}
                    });
            AudioDevice.start();
            if (!initAl()) {
                throw new IllegalStateException("no OpenAL sources");
            }
        } catch (Throwable t) {
            Apex.LOG.warn(
                    "Nyxel audio engine could not start, using the vanilla one: {}",
                    String.valueOf(t));
            failed = true;
            shutdownAl();
            decoders.shutdownNow();
            return;
        }
        while (!stopThread) {
            try {
                loop();
                LockSupport.parkNanos(7_000_000L);
            } catch (Throwable t) {
                Apex.LOG.warn(
                        "Nyxel audio engine error, restarting the device: {}", String.valueOf(t));
                try {
                    reopen();
                } catch (Throwable t2) {
                    failed = true;
                    break;
                }
            }
        }
        shutdownAl();
        decoders.shutdownNow();
    }

    private static void reopen() throws Exception {
        for (int i = 0; i < ACTIVE.size(); i++) {
            ACTIVE.get(i).done = true;
        }
        shutdownAl();
        if (!initAl()) {
            throw new IllegalStateException("no OpenAL sources");
        }
    }

    private static void loop() throws Exception {
        if (AudioDevice.take()) {
            reopen();
        }
        final float mg = master;
        if (mg != aMaster) {
            aMaster = mg;
            AL10.alListenerf(AL10.AL_GAIN, mg);
        }
        final int lv = listenerVersion;
        if (lv != seenListener) {
            seenListener = lv;
            AL10.alListener3f(AL10.AL_POSITION, lx, ly, lz);
            ORIENT.clear();
            ORIENT.put(fx).put(fy).put(fz).put(ux).put(uy).put(uz).flip();
            AL10.alListener(AL10.AL_ORIENTATION, ORIENT);
        }
        Voice v;
        while ((v = INCOMING.poll()) != null) {
            if (v.stopped) {
                v.done = true;
                continue;
            }
            v.startedAt = System.nanoTime();
            if (v.stream) {
                v.feed = new StreamFeed(url(v.file), v.loop);
                decoders.execute(v.feed);
            } else {
                v.pcm = pcm(v.file);
                v.pcm.users++;
            }
            ACTIVE.add(v);
        }
        final boolean p = paused;
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            v = ACTIVE.get(i);
            if (v.done || v.stopped) {
                release(v, true);
                ACTIVE.remove(i);
                continue;
            }
            if (v.src < 0) {
                if (!attach(v)) {
                    if (v.done) {
                        ACTIVE.remove(i);
                    }
                    continue;
                }
            }
            apply(v);
            if (p != v.pausedHere) {
                v.pausedHere = p;
                if (p) {
                    AL10.alSourcePause(sources[v.src]);
                } else {
                    AL10.alSourcePlay(sources[v.src]);
                }
            }
            if (p) {
                continue;
            }
            if (v.stream) {
                pump(v);
            }
            if (AL10.alGetSourcei(sources[v.src], AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED
                            && !v.stream
                    || v.stream && v.ended) {
                release(v, false);
                ACTIVE.remove(i);
            }
        }
        int n = 0;
        for (int i = 0; i < poolSize; i++) {
            if (used[i]) {
                n++;
            }
        }
        activeVoices = n;
        evict();
    }

    private static boolean attach(Voice v) {
        if (v.stream) {
            if (v.feed.end && !v.feed.started) {
                v.done = true;
                finish(v);
                return false;
            }
            if (!v.feed.started) {
                return false;
            }
        } else {
            final Pcm c = v.pcm;
            if (c.bad) {
                v.done = true;
                finish(v);
                return false;
            }
            if (c.data == null && c.buffer == 0) {
                return false;
            }
        }
        int s = -1;
        for (int i = 0; i < poolSize; i++) {
            if (!used[i]) {
                s = i;
                break;
            }
        }
        if (s < 0) {
            s = steal(v);
            if (s < 0) {
                v.done = true;
                finish(v);
                return false;
            }
        }
        used[s] = true;
        v.src = s;
        final int src = sources[s];
        AL10.alSourceStop(src);
        AL10.alSourcei(src, AL10.AL_BUFFER, 0);
        AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, v.relative ? AL10.AL_TRUE : AL10.AL_FALSE);
        AL10.alSourcef(src, AL10.AL_ROLLOFF_FACTOR, v.relative ? 0.0F : 1.0F);
        AL10.alSourcef(src, AL10.AL_REFERENCE_DISTANCE, 0.0F);
        AL10.alSourcef(src, AL10.AL_MAX_DISTANCE, v.range);
        if (v.relative) {
            AL10.alSource3f(src, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
            v.aX = 0;
        } else {
            v.aX = Float.NaN;
        }
        v.aGain = -1;
        v.aPitch = -1;
        if (v.stream) {
            AL10.alSourcei(src, AL10.AL_LOOPING, AL10.AL_FALSE);
            v.bufs = new int[4];
            FOUR.clear();
            AL10.alGenBuffers(FOUR);
            for (int i = 0; i < 4; i++) {
                v.bufs[i] = FOUR.get(i);
                v.free.add(v.bufs[i]);
            }
            v.queued = 0;
            pump(v);
        } else {
            final Pcm c = v.pcm;
            if (c.buffer == 0) {
                upload(c);
            }
            AL10.alSourcei(src, AL10.AL_LOOPING, v.loop ? AL10.AL_TRUE : AL10.AL_FALSE);
            AL10.alSourcei(src, AL10.AL_BUFFER, c.buffer);
        }
        apply(v);
        v.pausedHere = paused;
        if (!paused) {
            AL10.alSourcePlay(src);
        }
        return true;
    }

    private static int steal(Voice incoming) {
        Voice victim = null;
        for (int i = 0; i < ACTIVE.size(); i++) {
            final Voice o = ACTIVE.get(i);
            if (o.src < 0 || o.stream || o.rank < incoming.rank) {
                continue;
            }
            if (o.rank == incoming.rank && System.nanoTime() - o.startedAt < 500_000_000L) {
                continue;
            }
            if (victim == null
                    || o.rank > victim.rank
                    || o.rank == victim.rank && o.startedAt < victim.startedAt) {
                victim = o;
            }
        }
        if (victim == null) {
            return -1;
        }
        final int s = victim.src;
        release(victim, true);
        return s;
    }

    private static void upload(Pcm c) {
        final byte[] d = c.data;
        final ByteBuffer b = BufferUtils.createByteBuffer(d.length);
        b.put(d).flip();
        ONE.clear();
        AL10.alGenBuffers(ONE);
        c.buffer = ONE.get(0);
        AL10.alBufferData(
                c.buffer,
                c.channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16,
                b,
                c.rate);
        c.bytes = d.length;
        cacheBytes += d.length;
        c.data = null;
    }

    private static void apply(Voice v) {
        final int src = sources[v.src];
        final float g = v.gain, pi = v.pitch;
        if (g != v.aGain) {
            v.aGain = g;
            AL10.alSourcef(src, AL10.AL_GAIN, g);
        }
        if (pi != v.aPitch) {
            v.aPitch = pi;
            AL10.alSourcef(src, AL10.AL_PITCH, pi);
        }
        if (!v.relative) {
            final float x = v.x, y = v.y, z = v.z;
            if (x != v.aX || y != v.aY || z != v.aZ) {
                v.aX = x;
                v.aY = y;
                v.aZ = z;
                AL10.alSource3f(src, AL10.AL_POSITION, x, y, z);
            }
        }
    }

    private static void pump(Voice v) {
        final int src = sources[v.src];
        int processed = AL10.alGetSourcei(src, AL10.AL_BUFFERS_PROCESSED);
        while (processed-- > 0) {
            ONE.clear();
            AL10.alSourceUnqueueBuffers(src, ONE);
            v.queued--;
            v.free.add(ONE.get(0));
        }
        while (!v.free.isEmpty() && v.feed.count > 0) {
            final int id = v.free.poll();
            if (!fill(v, id, src)) {
                v.free.add(id);
                break;
            }
        }
        if (v.queued > 0
                && !v.pausedHere
                && AL10.alGetSourcei(src, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
            AL10.alSourcePlay(src);
        }
        if (v.queued == 0 && v.feed.end && v.feed.chunks.isEmpty()) {
            v.ended = true;
        }
    }

    private static boolean fill(Voice v, int buffer, int src) {
        final byte[] d = v.feed.chunks.poll();
        if (d == null) {
            return false;
        }
        v.feed.count--;
        final ByteBuffer b = BufferUtils.createByteBuffer(d.length);
        b.put(d).flip();
        AL10.alBufferData(
                buffer,
                v.feed.channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16,
                b,
                v.feed.rate);
        ONE.clear();
        ONE.put(buffer).flip();
        AL10.alSourceQueueBuffers(src, ONE);
        v.queued++;
        return true;
    }

    private static void finish(Voice v) {
        if (v.pcm != null) {
            v.pcm.users--;
            v.pcm = null;
        }
        if (v.feed != null) {
            v.feed.quit = true;
        }
    }

    private static void release(Voice v, boolean stopped) {
        if (v.src >= 0) {
            final int src = sources[v.src];
            AL10.alSourceStop(src);
            AL10.alSourcei(src, AL10.AL_BUFFER, 0);
            used[v.src] = false;
            v.src = -1;
        }
        if (v.bufs != null) {
            FOUR.clear();
            for (int i = 0; i < 4; i++) {
                FOUR.put(v.bufs[i]);
            }
            FOUR.flip();
            AL10.alDeleteBuffers(FOUR);
            v.bufs = null;
        }
        finish(v);
        v.done = true;
    }

    private static void evict() {
        if (cacheBytes <= CACHE_MAX) {
            return;
        }
        final ArrayList<Map.Entry<Identifier, Pcm>> list = new ArrayList<>(CACHE.entrySet());
        list.sort((a, b) -> Long.compare(a.getValue().used, b.getValue().used));
        for (Map.Entry<Identifier, Pcm> e : list) {
            if (cacheBytes <= CACHE_MAX * 3 / 4) {
                break;
            }
            final Pcm p = e.getValue();
            if (p.users > 0 || p.buffer == 0) {
                continue;
            }
            ONE.clear();
            ONE.put(p.buffer).flip();
            AL10.alDeleteBuffers(ONE);
            cacheBytes -= p.bytes;
            CACHE.remove(e.getKey());
        }
    }
}
