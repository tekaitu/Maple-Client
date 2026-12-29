package dev.mapleclient.core.server;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** The threads that ask, download and prepare what the server list shows. They end when there is nothing to do. */
final class ServerWork {
    private static final AtomicInteger NUMBER = new AtomicInteger();
    static final ThreadPoolExecutor THREADS = new ThreadPoolExecutor(3, 3, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), new ThreadFactory() {
        @Override public Thread newThread(Runnable work) {
            Thread thread = new Thread(work, "Maple server list " + NUMBER.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            return thread;
        }
    });

    static { THREADS.allowCoreThreadTimeOut(true); }

    private ServerWork() { }
}
