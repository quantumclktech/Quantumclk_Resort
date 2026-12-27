package com.quantumclk.erp.pms.rooms.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The live room board (2.3-M5 plan §3.2; D-233, D-479): server-sent events to open boards and phone lists.
 * <ul>
 *   <li>A room change is sent only <b>after commit</b> ({@link RoomChanged}), so a rolled-back change never shows.</li>
 *   <li>Each subscriber gets the tile built with <b>its own permissions</b> (captured when the stream opens); holders of
 *       {@code housekeeping.tasks_read_own} without {@code rooms.read} get only the phone fields.</li>
 *   <li>The stream ends when the caller's token expires; the web reconnects with a fresh token and reloads once, so a
 *       removed permission ends at the next reconnect. At most {@code max-per-user} streams per person: the oldest closes.</li>
 *   <li>One pms-service instance today (ADR-009). A second instance would need to feed its streams from {@code rooms.events}.</li>
 * </ul>
 * Messages: {@code ready} on connect, {@code room} (a tile, or a phone room), {@code removed} {id} (archived),
 * {@code reload} (many rooms changed), {@code ping} every {@code erp.pms.stream.ping}.
 */
@Component
class BoardStream {
    private static final Logger log = LoggerFactory.getLogger(BoardStream.class);

    private record Subscriber(String sub, Set<String> held, boolean board, SseEmitter emitter, Instant opened) {}

    private final BoardService rooms;
    private final Clock clock;
    private final int maxPerUser;
    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("board-stream").factory());
    private final ScheduledExecutorService pinger = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("board-ping").factory());

    BoardStream(BoardService rooms, Clock clock, @Value("${erp.pms.stream.ping:PT25S}") Duration ping,
                @Value("${erp.pms.stream.max-per-user:5}") int maxPerUser) {
        this.rooms = rooms;
        this.clock = clock;
        this.maxPerUser = maxPerUser;
        pinger.scheduleAtFixedRate(this::ping, ping.toMillis(), ping.toMillis(), TimeUnit.MILLISECONDS);
    }

    SseEmitter open(Authentication auth) {
        Set<String> held = Held.now();
        Instant expires = auth instanceof JwtAuthenticationToken jwt && jwt.getToken().getExpiresAt() != null
                ? jwt.getToken().getExpiresAt() : clock.instant().plus(Duration.ofMinutes(5));
        long life = Math.max(1, Duration.between(clock.instant(), expires).toMillis());
        SseEmitter emitter = new SseEmitter(life);
        Subscriber s = new Subscriber(auth.getName(), held, held.contains("rooms.read"), emitter, clock.instant());
        emitter.onCompletion(() -> subscribers.remove(s));
        emitter.onError(e -> subscribers.remove(s));
        emitter.onTimeout(() -> {   // the token has expired: end the stream, the web reconnects with a new token
            subscribers.remove(s);
            emitter.complete();
        });
        List<Subscriber> mine = subscribers.stream().filter(x -> x.sub().equals(s.sub()))
                .sorted(Comparator.comparing(Subscriber::opened)).toList();
        for (int i = 0; i <= mine.size() - maxPerUser; i++) close(mine.get(i));
        subscribers.add(s);
        send(s, "ready", Map.of("at", clock.instant().toString(), "view", s.board() ? "board" : "phone"));
        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void changed(RoomChanged change) {
        if (subscribers.isEmpty()) return;
        sender.execute(() -> push(change.roomId()));
    }

    private void push(UUID roomId) {
        try {
            if (roomId == null) {
                subscribers.forEach(s -> send(s, "reload", Map.of()));
                return;
            }
            Optional<BoardService.Raw> raw = rooms.raw(roomId);
            for (Subscriber s : subscribers) {
                if (raw.isEmpty()) send(s, "removed", Map.of("id", roomId.toString()));
                else if (s.board()) send(s, "room", raw.get().tile(s.held()));
                else send(s, "room", raw.get().phone());
            }
        } catch (RuntimeException e) {
            log.warn("Room board: could not send the change of room {}", roomId, e);
        }
    }

    private void ping() {
        subscribers.forEach(s -> send(s, "ping", Map.of()));
    }

    private void send(Subscriber s, String name, Object data) {
        try {
            s.emitter().send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception gone) {   // the browser left (IOException) or the stream already ended (IllegalStateException)
            subscribers.remove(s);
        }
    }

    private void close(Subscriber s) {
        subscribers.remove(s);
        try {
            s.emitter().complete();
        } catch (RuntimeException ignored) {
            // already ended
        }
    }

    @PreDestroy
    void stop() {
        pinger.shutdownNow();
        sender.shutdownNow();
        subscribers.forEach(this::close);
    }
}
