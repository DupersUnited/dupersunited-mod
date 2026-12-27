package wtf.dupers.dupersunited.features.fleet;

import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeUnit;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class FleetScheduler {
    private static final ScheduledThreadPoolExecutor EXEC = new ScheduledThreadPoolExecutor(1, r -> {
        Thread t = new Thread(r, "Fleet");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicLong session = new AtomicLong();

    public static void after(Runnable task, long delayMs) {
        long expectedSession = session.get();
        Runnable onClient = () -> mc.execute(() -> {
            if (session.get() == expectedSession) task.run();
        });
        if (delayMs <= 0) {
            onClient.run();
        } else {
            EXEC.schedule(onClient, delayMs, TimeUnit.MILLISECONDS);
        }
    }

    public static void cancelPending() {
        session.incrementAndGet();
        EXEC.getQueue().clear();
    }
}
