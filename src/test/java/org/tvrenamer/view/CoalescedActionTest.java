package org.tvrenamer.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

public class CoalescedActionTest {

    private static void drain(Queue<Runnable> queue) {
        while (!queue.isEmpty()) {
            queue.poll().run();
        }
    }

    @Test
    @DisplayName("Several requests before the scheduler runs produce one action")
    void coalesces() {
        Queue<Runnable> queue = new ArrayDeque<>();
        AtomicInteger runs = new AtomicInteger();
        CoalescedAction c = new CoalescedAction(queue::add, runs::incrementAndGet);
        for (int i = 0; i < 7; i++) {
            c.request();
        }
        assertEquals(1, queue.size());
        drain(queue);
        assertEquals(1, runs.get());
    }

    @Test
    @DisplayName("A request after the action ran schedules a new run")
    void runsAgainAfterwards() {
        Queue<Runnable> queue = new ArrayDeque<>();
        AtomicInteger runs = new AtomicInteger();
        CoalescedAction c = new CoalescedAction(queue::add, runs::incrementAndGet);
        c.request();
        drain(queue);
        c.request();
        c.request();
        drain(queue);
        assertEquals(2, runs.get());
    }

    @Test
    @DisplayName("A request made by the action itself is not lost")
    void reentrantRequest() {
        Queue<Runnable> queue = new ArrayDeque<>();
        AtomicInteger runs = new AtomicInteger();
        CoalescedAction[] holder = new CoalescedAction[1];
        holder[0] = new CoalescedAction(queue::add, () -> {
            if (runs.incrementAndGet() == 1) {
                holder[0].request();
            }
        });
        holder[0].request();
        drain(queue);
        assertEquals(2, runs.get());
    }
}
