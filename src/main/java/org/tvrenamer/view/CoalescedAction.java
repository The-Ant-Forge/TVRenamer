package org.tvrenamer.view;

import java.util.function.Consumer;

/**
 * Runs an action once for any number of requests made before it gets to run.
 *
 * The first {@link #request()} hands the action to the scheduler (the UI
 * thread's asyncExec in the app); further requests made before it runs are
 * absorbed. The flag is cleared just before the action runs, so a request made
 * by the action itself schedules another run. Not thread-safe: call it from
 * the thread that owns the scheduler, as the SWT UI thread does.
 */
final class CoalescedAction {
    private final Consumer<Runnable> scheduler;
    private final Runnable action;
    private boolean pending = false;

    CoalescedAction(Consumer<Runnable> scheduler, Runnable action) {
        this.scheduler = scheduler;
        this.action = action;
    }

    void request() {
        if (pending) {
            return;
        }
        pending = true;
        scheduler.accept(() -> {
            pending = false;
            action.run();
        });
    }
}
