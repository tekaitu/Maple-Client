package dev.mapleclient.core.runtime;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** The few threads that read, download and prepare pictures and lists, so that the game never waits. They end when there is nothing to do. */
public final class Background {
    private static final AtomicInteger NUMBER = new AtomicInteger();
    public static final ThreadPoolExecutor THREADS = new ThreadPoolExecutor(3, 3, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), new ThreadFactory() {
        @Override public Thread newThread(Runnable work) {
            Thread thread = new Thread(work, "Maple background " + NUMBER.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            return thread;
        }
    });

    static { THREADS.allowCoreThreadTimeOut(true); }

    private Background() { }
}
