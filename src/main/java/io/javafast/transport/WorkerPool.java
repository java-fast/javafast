package io.javafast.transport;

import io.javafast.util.Utils;

import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;

final class WorkerPool {

    private static final Logger log = Logger.getLogger(WorkerPool.class.getName());

    private final SocketSelector owner;

    private final class Worker implements Runnable {

        private volatile boolean mightBeDead = false;
        private final Thread thread;

        private SocketConnection conn; // ready connection to dispatch
        private TransportBuffer.Writer writer;
        private long sequence;
        private volatile boolean ready;

        // private final AtomicReference<Runnable> task = new AtomicReference<>();

        private Worker() {
            this.thread = Thread.ofVirtual().unstarted(this);
            this.thread.start();
            owner.metrics.incrementVirtualThreadsStarted();
        }

        boolean submit(SocketConnection conn) {
            if (this.mightBeDead || this.ready) {
                return false;
            }
            this.conn = conn;
            this.sequence = conn.publishedSequence;
            this.writer = conn.published;
            this.ready = true;
            LockSupport.unpark(this.thread);
            return true;
        }

        @Override
        public void run() {
            while (!Thread.currentThread().isInterrupted()) {
                while (!this.ready) {
                    if (Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    LockSupport.park();
                }
                try {
                    final var conn = this.conn;
                    final long sequence = this.sequence;
                    final TransportBuffer.Writer writer = this.writer;
                    this.ready = false;
                    owner.dispatch(sequence, writer, conn);
                    owner.metrics.incrementVirtualTasksCompleted();
                } catch (Exception e) {
                    log.log(Level.WARNING, "Exception in worker task", e);
                    // for extra safety in case the task doesn't handle exceptions,
                    // so we let the worker live
                } catch (Error e) {
                    log.log(Level.SEVERE, "Worker task failed unexpectedly", e);
                    this.mightBeDead = true;
                }
            }
        }
    }

    private final Worker[] workers;
    private final int mask;
    private int nextWorker;

    WorkerPool(int size, SocketSelector selector) {
        if (Utils.isNotPowerOfTwo(size)) {
            throw new IllegalArgumentException("size must be a power of two");
        }
        this.owner = selector;
        this.mask = size - 1;
        this.workers = new Worker[size];
        for (int i = 0; i < size; i++) {
            this.workers[i] = new Worker();
        }
    }

    void submit(SocketConnection conn) {
        final int start = this.nextWorker++;
        for (int i = 0; i < this.workers.length; i++) {
            final int index = (start + i) & this.mask;
            if (this.workers[index].submit(conn)) {
                return;
            }
        }
        final long sequence = conn.publishedSequence;
        final TransportBuffer.Writer writer = conn.published;
        Thread.ofVirtual().start(() -> { // fallback, all workers are full, then we create a new VT
            this.owner.dispatch(sequence, writer, conn);
            this.owner.metrics.incrementVirtualTasksCompleted();
        });
        this.owner.metrics.incrementVirtualThreadsStarted();
    }
}
