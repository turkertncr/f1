package org.app.f1.customredis;

import org.app.f1.service.CustomRedisService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Shared bits for the tests that talk to a real Redis on 127.0.0.1:6379.
 * They self-skip when it is not reachable, so `./mvnw test` stays green without it.
 */
final class RedisTestSupport {

    static final String HOST = "127.0.0.1";
    static final int PORT = 6379;

    private RedisTestSupport() {
    }

    static boolean redisReachable() {
        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress(HOST, PORT), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static String skipMessage() {
        return "no redis at " + HOST + ":" + PORT + " — start it to run the cache integration tests";
    }

    /** Short TTL so stray test keys expire on their own. */
    static CustomRedisService newService() {
        return new CustomRedisService(true, HOST, PORT, 2000, "").expireAfter(60, TimeUnit.SECONDS);
    }

    /** Unique per call, so parallel or repeated runs never share state. */
    static String uniqueKey(String prefix) {
        return "f1-test:" + prefix + ":" + UUID.randomUUID();
    }

    /** Flattens the nested RESP replies the client returns into the members themselves. */
    static List<Object> flatten(List<Object> replies) {
        List<Object> members = new ArrayList<>();
        for (Object reply : replies) {
            if (reply instanceof List<?> list) {
                members.addAll(list);
            }
        }
        return members;
    }
}
