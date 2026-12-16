package in.hisabkitab.billingsoftware.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class ForecastCacheService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final String REDIS_PREFIX = "hisabkitab:forecast:";

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, LocalEntry> localCache = new ConcurrentHashMap<>();

    @Value("${app.redis.enabled:false}")
    private boolean redisEnabled;

    private record LocalEntry(Map<String, Object> data, String catalogSignature, long expiresAtMs) {}

    private record RedisPayload(String catalogSignature, Map<String, Object> data) {}

    public ForecastCacheService(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplateProvider = redisTemplateProvider;
    }

    public Map<String, Object> get(String cacheKey, String catalogSignature) {
        if (redisEnabled) {
            StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
            if (redis != null) {
                try {
                    String raw = redis.opsForValue().get(REDIS_PREFIX + cacheKey);
                    if (raw != null && !raw.isBlank()) {
                        RedisPayload payload = objectMapper.readValue(raw, new TypeReference<>() {});
                        if (Objects.equals(payload.catalogSignature(), catalogSignature)) {
                            return payload.data();
                        }
                    }
                } catch (Exception ex) {
                    log.debug("Redis forecast cache read fell back to memory: {}", ex.getMessage());
                }
            }
        }
        LocalEntry hit = localCache.get(cacheKey);
        if (hit != null && System.currentTimeMillis() < hit.expiresAtMs()
                && Objects.equals(hit.catalogSignature(), catalogSignature)) {
            return hit.data();
        }
        return null;
    }

    public void put(String cacheKey, String catalogSignature, Map<String, Object> data) {
        localCache.put(cacheKey, new LocalEntry(data, catalogSignature, System.currentTimeMillis() + CACHE_TTL.toMillis()));
        if (redisEnabled) {
            StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
            if (redis != null) {
                try {
                    String json = objectMapper.writeValueAsString(new RedisPayload(catalogSignature, data));
                    redis.opsForValue().set(REDIS_PREFIX + cacheKey, json, CACHE_TTL);
                } catch (Exception ex) {
                    log.debug("Redis forecast cache write fell back to memory: {}", ex.getMessage());
                }
            }
        }
    }
}
