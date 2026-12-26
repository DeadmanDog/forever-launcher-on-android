package com.winlator.xserver.extensions;

import java.util.LinkedHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Present buffers the renderer still holds. A client is told "buffer free" (Idle) only when the renderer says its frames are done;
 * each hold also has a STALL limit, so a renderer that never answers can not leave the client waiting for ever. The limit is a
 * safety net, not part of the protocol: it is long (the renderer polls the GPU itself, see VulkanRendererContext::renderLoop)
 * and reaching it is reported through [onExpired]. A hold's action runs exactly once, on whichever of release / stall limit /
 * releaseAll comes first.
 */
public final class PresentIdleHolds {
    static final java.util.concurrent.ScheduledThreadPoolExecutor TIMER = new java.util.concurrent.ScheduledThreadPoolExecutor(1, r -> {
        Thread t = new Thread(r, "PresentIdleHolds");
        t.setDaemon(true);
        return t;
    });
    // A released hold cancels its stall timer; without this the dead task stayed queued for the full limit and woke the timer
    // thread for nothing (about 60 times a second at 60 FPS).
    static { TIMER.setRemoveOnCancelPolicy(true); }

    private static final class Hold {
        final Runnable action;
        final long deadline;
        Hold(Runnable action, long deadline) { this.action = action; this.deadline = deadline; }
    }

    private final LinkedHashMap<Long, Hold> holds = new LinkedHashMap<>();
    private ScheduledFuture<?> alarm;
    private long alarmGeneration;
    private long next = 1;
    private final long limitMs;
    private final Runnable onExpired;

    public PresentIdleHolds(long limitMs) { this(limitMs, null); }

    /** [onExpired] runs (on the timer thread, after the action) each time a hold ended by reaching the stall limit. */
    public PresentIdleHolds(long limitMs, Runnable onExpired) {
        this.limitMs = limitMs;
        this.onExpired = onExpired;
    }

    /** Registers [action] and returns its token (never 0). */
    public synchronized long hold(Runnable action) {
        long token = next++;
        long now = System.nanoTime();
        long interval = TimeUnit.MILLISECONDS.toNanos(limitMs);
        holds.put(token, new Hold(action, now + interval));
        if (alarm == null) arm(interval);
        return token;
    }

    // All holds have the same timeout, so insertion order is deadline order.
    private void arm(long delayNs) {
        long generation = ++alarmGeneration;
        alarm = TIMER.schedule(() -> expire(generation), Math.max(0, delayNs), TimeUnit.NANOSECONDS);
    }

    private void expire(long generation) {
        Hold due;
        synchronized (this) {
            if (generation != alarmGeneration || holds.isEmpty()) return;
            var iterator = holds.values().iterator();
            due = iterator.next();
            long now = System.nanoTime();
            if (due.deadline - now > 0) {
                arm(due.deadline - now);
                return;
            }
            iterator.remove();
            alarm = null;
            if (iterator.hasNext()) arm(iterator.next().deadline - now);
        }
        try { due.action.run(); }
        finally { if (onExpired != null) onExpired.run(); }
    }

    /** Runs the action of [token] if it is still held (a second call, or an unknown token, does nothing). */
    public void release(long token) { runHold(token); }

    private boolean runHold(long token) {
        Hold hold;
        synchronized (this) {
            hold = holds.remove(token);
            if (hold != null && holds.isEmpty() && alarm != null) {
                alarmGeneration++;
                alarm.cancel(false);
                alarm = null;
            }
        }
        if (hold == null) return false;
        hold.action.run();
        return true;
    }

    /** Runs every remaining action (the renderer is going away). */
    public void releaseAll() {
        Long[] tokens;
        synchronized (this) {
            tokens = holds.keySet().toArray(new Long[0]);
        }
        RuntimeException failure = null;
        for (long token : tokens) {
            try {
                release(token);
            } catch (RuntimeException error) {
                if (failure == null) failure = error;
                else if (error != failure) failure.addSuppressed(error);
            }
        }
        if (failure != null) throw failure;
    }

    public synchronized int size() { return holds.size(); }
}
