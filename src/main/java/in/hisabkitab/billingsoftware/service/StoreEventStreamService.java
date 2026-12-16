package in.hisabkitab.billingsoftware.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@Slf4j
public class StoreEventStreamService {
    private static final long STREAM_TIMEOUT_MS = 30 * 60 * 1000L;
    private final Map<String, CopyOnWriteArrayList<SseEmitter>> storeEmitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String storeId) {
        String key = (storeId == null || storeId.isBlank()) ? "store-default" : storeId;
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list = storeEmitters.computeIfAbsent(key, ignored -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable cleanup = () -> list.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of("storeId", key, "status", "live")));
        } catch (IOException ex) {
            cleanup.run();
        }
        return emitter;
    }

    public void publish(String storeId, String eventName, Map<String, Object> payload) {
        if (storeId == null || storeId.isBlank()) return;
        List<SseEmitter> emitters = storeEmitters.get(storeId);
        if (emitters == null || emitters.isEmpty()) return;

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (Exception ex) {
                emitters.remove(emitter);
                log.debug("Removed disconnected SSE client for store {}", storeId);
            }
        }
    }
}
