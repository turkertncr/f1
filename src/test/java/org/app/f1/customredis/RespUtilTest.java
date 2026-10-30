package org.app.f1.customredis;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The RESP codec every cache command goes through. A bug here corrupts every cache
 * entry, so it is covered without a running Redis.
 */
class RespUtilTest {

    private static InputStream resp(String raw) {
        return new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void encodesCommandAsArrayOfBulkStrings() {
        byte[] encoded = RespUtil.encodeArray(List.of("SET", "k", "v"));

        assertThat(new String(encoded, StandardCharsets.UTF_8))
                .isEqualTo("*3\r\n$3\r\nSET\r\n$1\r\nk\r\n$1\r\nv\r\n");
    }

    @Test
    void bulkLengthCountsBytesNotChars() {
        // "é" is two UTF-8 bytes; a char-based length would desync the whole stream.
        byte[] encoded = RespUtil.encodeArray(List.of("é"));

        assertThat(new String(encoded, StandardCharsets.UTF_8)).isEqualTo("*1\r\n$2\r\né\r\n");
    }

    @Test
    void decodesSimpleString() throws IOException {
        assertThat(RespUtil.decodeResp(resp("+OK\r\n"))).isEqualTo("OK");
    }

    @Test
    void decodesErrorAsRedisError() throws IOException {
        assertThat(RespUtil.decodeResp(resp("-ERR unknown command\r\n")))
                .isEqualTo(new RespUtil.RedisError("ERR unknown command"));
    }

    @Test
    void decodesInteger() throws IOException {
        assertThat(RespUtil.decodeResp(resp(":7\r\n"))).isEqualTo(7L);
    }

    @Test
    void decodesBulkString() throws IOException {
        assertThat(RespUtil.decodeResp(resp("$3\r\nabc\r\n"))).isEqualTo("abc");
    }

    @Test
    void decodesEmptyBulkString() throws IOException {
        assertThat(RespUtil.decodeResp(resp("$0\r\n\r\n"))).isEqualTo("");
    }

    @Test
    void decodesNullBulkStringAsNull() throws IOException {
        // This is a GET on a missing key: StringOps relies on it meaning "cache miss".
        assertThat(RespUtil.decodeResp(resp("$-1\r\n"))).isNull();
    }

    @Test
    void decodesArray() throws IOException {
        assertThat(RespUtil.decodeResp(resp("*2\r\n$1\r\na\r\n:7\r\n")))
                .isEqualTo(List.of("a", 7L));
    }

    @Test
    void decodesEmptyArray() throws IOException {
        // ZRANGEBYSCORE on a missing key: SortedSetOps reads this as a cache miss.
        assertThat(RespUtil.decodeResp(resp("*0\r\n"))).isEqualTo(List.of());
    }

    @Test
    void decodesNullArrayAsNull() throws IOException {
        assertThat(RespUtil.decodeResp(resp("*-1\r\n"))).isNull();
    }

    @Test
    void decodesNestedArray() throws IOException {
        assertThat(RespUtil.decodeResp(resp("*2\r\n*1\r\n$1\r\na\r\n:1\r\n")))
                .isEqualTo(List.of(List.of("a"), 1L));
    }

    @Test
    void decodesMultibyteBulkStringByByteLength() throws IOException {
        String json = "{\"name\":\"Nürburgring\"}";
        int bytes = json.getBytes(StandardCharsets.UTF_8).length;

        assertThat(RespUtil.decodeResp(resp("$" + bytes + "\r\n" + json + "\r\n"))).isEqualTo(json);
    }

    @Test
    void decodesCommandItEncoded() throws IOException {
        byte[] encoded = RespUtil.encodeArray(List.of("ZADD", "key", "1.0", "{\"a\":1}"));

        assertThat(RespUtil.decodeResp(new ByteArrayInputStream(encoded)))
                .isEqualTo(List.of("ZADD", "key", "1.0", "{\"a\":1}"));
    }

    @Test
    void failsOnTruncatedBulkString() {
        assertThatThrownBy(() -> RespUtil.decodeResp(resp("$5\r\nab")))
                .isInstanceOf(EOFException.class);
    }

    @Test
    void failsOnClosedConnection() {
        assertThatThrownBy(() -> RespUtil.decodeResp(resp("")))
                .isInstanceOf(EOFException.class)
                .hasMessageContaining("redis closed the connection");
    }

    @Test
    void failsOnUnterminatedLine() {
        assertThatThrownBy(() -> RespUtil.decodeResp(resp("+OK")))
                .isInstanceOf(EOFException.class);
    }

    @Test
    void failsOnMalformedLineTerminator() {
        assertThatThrownBy(() -> RespUtil.decodeResp(resp("+OK\rX")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("malformed RESP line terminator");
    }

    @Test
    void failsOnUnknownTypeByte() {
        assertThatThrownBy(() -> RespUtil.decodeResp(resp("!boom\r\n")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unknown RESP type byte");
    }
}
