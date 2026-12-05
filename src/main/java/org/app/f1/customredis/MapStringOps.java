package org.app.f1.customredis;

import org.app.f1.service.CustomRedisService;
import org.springframework.cache.Cache;
import org.springframework.cache.support.SimpleValueWrapper;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.type.TypeFactory;

import java.util.List;
import java.util.Map;

public class MapStringOps<K, V> implements RedisCacheOps<Map<K, V>> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final CustomRedisService redisService;
    private final JavaType mapType;

    public MapStringOps(CustomRedisService redisService, Class<K> keyType, JavaType valueType) {
        this.redisService = redisService;
        TypeFactory tf = MAPPER.getTypeFactory();
        this.mapType = tf.constructMapType(Map.class, tf.constructType(keyType), valueType);
    }

    public MapStringOps(CustomRedisService redisService, Class<K> keyType, Class<V> valueType) {
        this(redisService, keyType, MAPPER.getTypeFactory().constructType(valueType));
    }

    public static <K, E> MapStringOps<K, List<E>> listValued(CustomRedisService redisService, Class<K> keyType, Class<E> elementType) {
        JavaType listType = MAPPER.getTypeFactory().constructCollectionType(List.class, elementType);
        return new MapStringOps<>(redisService, keyType, listType);
    }

    @Override
    public void put(String realKey, Object value) {
        redisService.redisStringSet(realKey, value);
    }

    @Override
    public Cache.ValueWrapper get(String realKey) {
        String json = fetchObjectAsJson(redisService, realKey);
        if (json == null) return null; // cache miss
        return new SimpleValueWrapper(MAPPER.readValue(json, mapType));
    }

    @Override
    public void evict(String realKey) {
        redisService.redisDel(realKey);
    }
}
