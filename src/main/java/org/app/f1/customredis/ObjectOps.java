package org.app.f1.customredis;

import org.app.f1.service.CustomRedisService;
import org.springframework.cache.Cache;
import org.springframework.cache.support.SimpleValueWrapper;
import tools.jackson.databind.ObjectMapper;

public class ObjectOps<T> implements RedisCacheOps<T> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final CustomRedisService redisService;
    private final Class<T> type;

    public ObjectOps(CustomRedisService redisService, Class<T> type) {
        this.redisService = redisService;
        this.type = type;
    }

    @Override
    public void put(String realKey, Object value) {
        redisService.redisStringSet(realKey, value);
    }

    @Override
    public Cache.ValueWrapper get(String realKey) {
        String json = fetchObjectAsJson(redisService, realKey);
        if (json == null) return null; // cache miss
        return new SimpleValueWrapper(MAPPER.readValue(json, type));
    }

    @Override
    public void evict(String realKey) {
        redisService.redisDel(realKey);
    }
}
