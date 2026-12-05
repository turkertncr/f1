package org.app.f1.config;

import org.app.f1.service.CustomRedisService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Service;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the invariants of the cache wiring itself. SimpleCacheManager only serves the
 * caches listed in CacheConfig, so a @Cacheable naming an unregistered cache fails at
 * request time with "Cannot find cache named ..." — these tests catch that at build time.
 *
 * No Redis needed: the client is pointed at a closed port, which it tolerates by design.
 */
class CacheConfigTest {

    private static final String SERVICE_PACKAGE = "org.app.f1.service";
    private static final String RESPONSE_PACKAGE = "org.app.f1.dto.response";

    private static SimpleCacheManager cacheManager;
    private static List<Method> cacheableMethods;

    @BeforeAll
    static void setUp() throws Exception {
        CustomRedisService offline = new CustomRedisService(true, "127.0.0.1", 1, 50, "");
        cacheManager = (SimpleCacheManager) new CacheConfig(offline).cacheManager();
        cacheManager.afterPropertiesSet();
        cacheableMethods = findCacheableMethods();
    }

    @Test
    void thereAreCacheableMethodsToCheck() {
        // Guards the reflection below: an empty scan would make every other test vacuous.
        assertThat(cacheableMethods).isNotEmpty();
    }

    @Test
    void everyCacheableNameIsRegistered() {
        List<String> missing = new ArrayList<>();

        for (Method method : cacheableMethods) {
            for (String name : cacheNames(method)) {
                if (cacheManager.getCache(name) == null) {
                    missing.add(name + " (" + method.getDeclaringClass().getSimpleName()
                            + "." + method.getName() + ")");
                }
            }
        }

        assertThat(missing).as("caches used by @Cacheable but not registered in CacheConfig").isEmpty();
    }

    @Test
    void everyRegisteredCacheIsUsed() {
        Set<String> used = new TreeSet<>();
        cacheableMethods.forEach(method -> used.addAll(cacheNames(method)));

        assertThat(new TreeSet<>(cacheManager.getCacheNames()))
                .as("caches registered in CacheConfig that no @Cacheable references")
                .isEqualTo(used);
    }

    @Test
    void everyCacheableMethodReturnsResponseDtos() {
        List<String> offenders = new ArrayList<>();

        for (Method method : cacheableMethods) {
            if (!returnsListOfResponses(method)) {
                offenders.add(method.getDeclaringClass().getSimpleName() + "." + method.getName()
                        + " returns " + method.getGenericReturnType().getTypeName());
            }
        }

        // Entities cannot be cached: the ops layer serializes to JSON, and lazy JPA
        // associations blow up or drag the whole graph into Redis.
        assertThat(offenders).as("@Cacheable methods not returning List<*Response>").isEmpty();
    }

    @Test
    void everyCacheableMethodIsPubliclyProxyable() {
        List<String> offenders = new ArrayList<>();

        for (Method method : cacheableMethods) {
            if (!Modifier.isPublic(method.getModifiers()) || Modifier.isFinal(method.getModifiers())) {
                offenders.add(method.getDeclaringClass().getSimpleName() + "." + method.getName());
            }
        }

        // Spring's proxy cannot intercept non-public or final methods: the annotation
        // would be silently ignored.
        assertThat(offenders).as("@Cacheable methods Spring cannot intercept").isEmpty();
    }

    @Test
    void everyCacheUsesStringOps() {
        // Every cache is read and replaced whole, and the repo queries already return
        // rows in order, so there is nothing for a sorted set to do. SortedSetOps is
        // kept for a future range read (a window of one session's telemetry), but
        // nothing is wired to it.
        assertThat(opsClassNames("StringOps"))
                .containsExactlyInAnyOrder("car_data", "locations", "laps", "meeting_responses",
                        "sessions_responses", "drivers", "paces", "results", "stints",
                        "drivers_standings", "teams_standings");
        assertThat(opsClassNames("SortedSetOps")).isEmpty();
    }

    private static List<String> opsClassNames(String opsSimpleName) {
        List<String> names = new ArrayList<>();
        for (String name : cacheManager.getCacheNames()) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null && opsOf(cache).getClass().getSimpleName().equals(opsSimpleName)) {
                names.add(name);
            }
        }
        return names;
    }

    private static Object opsOf(Cache cache) {
        try {
            var field = CustomRedisCache.class.getDeclaredField("ops");
            field.setAccessible(true);
            return field.get(cache);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("CustomRedisCache no longer holds its ops in a field named 'ops'", e);
        }
    }

    private static Set<String> cacheNames(Method method) {
        Cacheable annotation = AnnotatedElementUtils.findMergedAnnotation(method, Cacheable.class);
        Set<String> names = new LinkedHashSet<>();
        if (annotation != null) {
            names.addAll(List.of(annotation.cacheNames()));
            names.addAll(List.of(annotation.value()));
        }
        return names;
    }

    private static boolean returnsListOfResponses(Method method) {
        if (!List.class.isAssignableFrom(method.getReturnType())) {
            return false;
        }
        if (!(method.getGenericReturnType() instanceof ParameterizedType parameterized)) {
            return false;
        }
        Type[] arguments = parameterized.getActualTypeArguments();
        return arguments.length == 1
                && arguments[0] instanceof Class<?> element
                && RESPONSE_PACKAGE.equals(element.getPackageName())
                && element.getSimpleName().endsWith("Response");
    }

    private static List<Method> findCacheableMethods() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Service.class));

        List<Method> methods = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(SERVICE_PACKAGE)) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            for (Method method : type.getDeclaredMethods()) {
                if (AnnotatedElementUtils.findMergedAnnotation(method, Cacheable.class) != null) {
                    methods.add(method);
                }
            }
        }
        return methods;
    }
}
