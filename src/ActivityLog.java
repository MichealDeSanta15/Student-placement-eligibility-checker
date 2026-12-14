import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Background activity logger - the classic PRODUCER / CONSUMER pattern.
 *
 * Why this exists (Lectures 15-16, inter-thread communication):
 *  - The HTTP request threads PRODUCE log lines with record() and return immediately.
 *  - One background CONSUMER thread removes lines and writes them to disk.
 *  - Disk I/O therefore never blocks a request.
 *
 * Syllabus keywords used here:
 *  - synchronized block  -> the monitor / guarded block
 *  - while (queue.isEmpty()) queue.wait();  -> wait in a LOOP, never a single if
 *  - queue.notifyAll()   -> wakes the consumer after an enqueue
 *  - ArrayDeque          -> the bounded buffer (wait/notify are built into Object,
 *                           so any collection can be a monitor)
 *  - daemon thread       -> stops automatically when the JVM exits
 *
 * Viva answer for "why while and not if?":
 *  A thread can wake up spuriously, or another thread can consume the item first.
 *  Re-checking the condition in a loop guarantees we only proceed when the buffer
 *  really has data. That is the "guarded block" rule.
 */
public class ActivityLog {

    private static final int MAX_LINES = 500;
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Deque<String> queue = new ArrayDeque<>();
    private final Path file;
    private final Thread worker;
    private boolean running = true;

    public ActivityLog(String fileName) {
        this.file = Path.of(fileName);
        this.worker = new Thread(this::consumeLoop, "activity-log-writer");
        // Daemon: it will not keep the JVM alive, so the server can still exit.
        this.worker.setDaemon(true);
    }

    public void start() {
        worker.start();
    }

    /** Called by request threads. Must be fast: only enqueue, never do I/O. */
    public void record(String event) {
        String line = LocalDateTime.now().format(STAMP) + "  " + event;
        synchronized (queue) {
            // Bounded buffer: drop the oldest line instead of growing forever.
            if (queue.size() >= MAX_LINES) {
                queue.removeFirst();
            }
            queue.addLast(line);
            // Wake up every thread waiting on this monitor (the consumer).
            queue.notifyAll();
        }
    }

    /** The consumer thread body: guarded block around wait(). */
    private void consumeLoop() {
        List<String> batch = new ArrayList<>();
        while (true) {
            synchronized (queue) {
                // Release the monitor and sleep until someone calls notifyAll().
                while (queue.isEmpty() && running) {
                    try {
                        queue.wait();
                    } catch (InterruptedException e) {
                        // Restore the interrupt flag and stop cleanly.
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                if (queue.isEmpty() && !running) {
                    return;
                }
                // Drain everything available into a local batch.
                while (!queue.isEmpty()) {
                    batch.add(queue.removeFirst());
                }
            }
            // I/O happens OUTSIDE the synchronized block, so producers never wait on disk.
            append(batch);
            batch.clear();
        }
    }

    private void append(List<String> lines) {
        // try-with-resources: the writer is closed even if an exception is thrown.
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND)) {
            for (String line : lines) {
                writer.write(line);
                writer.newLine();
            }
        } catch (IOException e) {
            System.out.println("Activity log could not be written: " + e.getMessage());
        }
    }

    /** Stops the consumer and flushes the remaining lines. */
    public void stop() {
        synchronized (queue) {
            running = false;
            queue.notifyAll();
        }
        try {
            worker.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Snapshot of what is still waiting, used by the /activity page. */
    public List<String> pending() {
        synchronized (queue) {
            return new ArrayList<>(queue);
        }
    }

    public Path getFile() {
        return file;
    }
}
