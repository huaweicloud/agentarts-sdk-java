package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.Frame;

import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A bounded cursor window for one viewer at a time. A disconnect frees the viewer, not the run. */
final class AguiJournal {
    private static final int SIZE = 8192;
    private static final Frame LOST =
            new Frame(
                    "data: {\"type\":\"RUN_ERROR\",\"code\":\"HISTORY_LOST\","
                            + "\"message\":\"Event history unavailable\"}\n\n");
    private final Frame[] window = new Frame[SIZE];
    private final Set<Viewer> viewers = new HashSet<>();
    private final int limit;
    private int first, next, bytes;
    private boolean done, attached;

    AguiJournal(int limit) {
        this.limit = limit;
    }

    private static int size(Frame frame) {
        return frame.wire().getBytes(StandardCharsets.UTF_8).length;
    }

    synchronized void next(Frame frame) {
        if (done) return;
        frame = numbered(next, frame);
        bytes += size(frame);
        while (first < next && (next - first == SIZE || bytes > limit)) {
            bytes -= size(window[first % SIZE]);
            window[first++ % SIZE] = null;
        }
        window[next % SIZE] = frame;
        next++;
        List.copyOf(viewers).forEach(Viewer::drain);
    }

    synchronized void finish() {
        done = true;
        List.copyOf(viewers).forEach(Viewer::drain);
    }

    private static Frame numbered(int index, Frame frame) {
        return new Frame("id: " + index + "\n" + frame.wire());
    }

    synchronized Flux<Frame> observe(long cursor) {
        if (done) throw new AguiHttp.Problem(409, "RUN_ALREADY_TERMINAL", "Run has ended");
        if (attached)
            throw new AguiHttp.Problem(
                    409, "RUN_ALREADY_ATTACHED", "Another connection is receiving events");
        if (cursor < first || cursor > next)
            throw new AguiHttp.Problem(
                    400, "INVALID_ATTACH", "Sequence is outside the event window");
        attached = true;
        return Flux.create(
                sink -> {
                    Viewer viewer = new Viewer(sink);
                    viewer.cursor = (int) cursor;
                    synchronized (this) {
                        viewers.add(viewer);
                        sink.onDispose(
                                () -> {
                                    synchronized (AguiJournal.this) {
                                        viewers.remove(viewer);
                                        attached = false;
                                    }
                                });
                        sink.onRequest(n -> viewer.drain());
                        viewer.drain();
                    }
                },
                FluxSink.OverflowStrategy.ERROR);
    }

    private final class Viewer {
        final FluxSink<Frame> sink;
        int cursor;

        Viewer(FluxSink<Frame> sink) {
            this.sink = sink;
        }

        void drain() {
            synchronized (AguiJournal.this) {
                while (!sink.isCancelled() && sink.requestedFromDownstream() > 0 && cursor < next) {
                    if (cursor < first) {
                        sink.next(numbered(cursor, LOST));
                        sink.complete();
                        return;
                    }
                    sink.next(window[cursor++ % SIZE]);
                }
                if (done && cursor == next) sink.complete();
            }
        }
    }
}
