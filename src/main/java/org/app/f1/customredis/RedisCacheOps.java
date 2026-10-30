package org.app.f1.customredis;

import org.app.f1.service.CustomRedisService;
import org.springframework.cache.Cache;

public interface RedisCacheOps<T> {
    void put(String realKey, Object value);
    Cache.ValueWrapper get(String realKey);
    void evict(String realKey);

    default String fetchObjectAsJson(CustomRedisService redisService, String realKey) {
        var replies = redisService.redisStringGet(realKey);
        if (replies == null) return null;

        String json = null;
        for (Object reply : replies) {
            if (reply instanceof String s) {
                json = s;
                break;
            }
        }
        return json;
    }
}