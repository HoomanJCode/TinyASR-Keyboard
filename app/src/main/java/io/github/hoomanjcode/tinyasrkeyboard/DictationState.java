package io.github.hoomanjcode.tinyasrkeyboard;

/** One take. The reader must close its recorder whenever its ticket expires, even on fast resume. */
final class DictationState {
    enum Phase { IDLE, LISTENING, PAUSED, FINISHING, REVIEW }
    private volatile Phase phase = Phase.IDLE;
    private int ticket;
    private boolean full;

    Phase phase() { return phase; }
    boolean idle() { return phase == Phase.IDLE; }
    boolean finishing() { return phase == Phase.FINISHING; }
    boolean keepAwake(boolean visible) { return visible && phase == Phase.LISTENING; }

    private void move(Phase to) {
        phase = to;
        ticket++;
        notifyAll();
    }
    synchronized boolean start() {
        if (ticket != 0) return false;
        move(Phase.LISTENING);
        return true;
    }
    synchronized boolean pause() {
        if (phase != Phase.LISTENING) return false;
        move(Phase.PAUSED);
        return true;
    }
    synchronized void limit() {
        full = true;
        pause();
    }
    synchronized boolean resume() {
        if (full || phase != Phase.PAUSED) return false;
        move(Phase.LISTENING);
        return true;
    }
    synchronized boolean accept() {
        if (phase != Phase.LISTENING && phase != Phase.PAUSED) return false;
        move(Phase.FINISHING);
        return true;
    }
    // Only after the worker has returned the final transcript and closed capture.
    synchronized boolean review() {
        if (!finishing()) return false;
        move(Phase.REVIEW);
        return true;
    }
    synchronized boolean insert() {
        if (phase != Phase.REVIEW) return false;
        move(Phase.IDLE);
        return true;
    }
    synchronized boolean complete() {
        if (!finishing()) return false;
        move(Phase.IDLE);
        return true;
    }
    synchronized void cancel() { move(Phase.IDLE); }
    synchronized int awaitCapture() throws InterruptedException {
        while (phase == Phase.PAUSED) wait();
        return phase == Phase.LISTENING ? ticket : -1;
    }
    synchronized boolean recording(int id) {
        return phase == Phase.LISTENING && ticket == id;
    }
}
