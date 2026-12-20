package common;

import java.util.LinkedList;
import java.util.Queue;

/**
 * Потокобезопасная FIFO-очередь задач официанта.
 * Сообщения приходят асинхронно (CyclicBehaviour), а обрабатываются
 * последовательно (FSMBehaviour), когда официант свободен.
 */
public class TaskQueue<T> {

    private final Queue<T> queue = new LinkedList<>();

    public synchronized void offer(T task) {
        queue.offer(task);
    }

    public synchronized T poll() {
        return queue.poll();
    }

    public synchronized boolean isEmpty() {
        return queue.isEmpty();
    }

    public synchronized int size() {
        return queue.size();
    }
}