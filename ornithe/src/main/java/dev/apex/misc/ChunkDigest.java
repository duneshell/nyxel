package dev.apex.misc;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

public final class ChunkDigest {
    public static final class Result {
        public final World world;
        public final WorldChunk chunk;

        Result(World world, WorldChunk chunk) {
            this.world = world;
            this.chunk = chunk;
        }
    }

    private static final AtomicInteger THREAD_ID = new AtomicInteger();
    private static final int DIGEST_THREADS = 2;
    private static final ThreadPoolExecutor POOL =
            new ThreadPoolExecutor(
                    DIGEST_THREADS,
                    DIGEST_THREADS,
                    30L,
                    TimeUnit.SECONDS,
                    new LinkedBlockingQueue<Runnable>(),
                    new ThreadFactory() {
                        @Override
                        public Thread newThread(Runnable r) {
                            Thread t = new Thread(r, "Nyxel-Chunk-" + THREAD_ID.incrementAndGet());
                            t.setDaemon(true);
                            t.setPriority(Thread.NORM_PRIORITY - 1);
                            return t;
                        }
                    });

    static {
        POOL.allowCoreThreadTimeOut(true);
    }

    private static final DigestTable<Result> TABLE = new DigestTable<Result>(POOL, 384);

    private ChunkDigest() {}

    public static void submit(
            final ClientWorld world, final int x, final int z, final byte[] bytes, final int mask) {
        TABLE.submit(
                bytes,
                mask,
                new java.util.concurrent.Callable<Result>() {
                    @Override
                    public Result call() {
                        WorldChunk scratch = new WorldChunk(world, x, z);
                        scratch.update(bytes, mask, true);
                        return new Result(world, scratch);
                    }
                });
    }

    public static Result take(byte[] bytes, int mask) {
        return TABLE.take(bytes, mask);
    }
}
