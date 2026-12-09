package org.app.f1.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class RestClientConfig {

    private JdkClientHttpRequestFactory requestFactory(Duration connect, Duration read) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connect).build());
        factory.setReadTimeout(read);
        return factory;
    }

    @Bean
    RestClient openF1RestClient(RestClient.Builder builder, @Value("${openf1.base-url}") String
            base) {
        return builder.clone()
                .baseUrl(base)
                .requestFactory(requestFactory(Duration.ofSeconds(10), Duration.ofSeconds(30)))
                .build();
    }

    @Bean
    RestClient multiViewerRestClient(RestClient.Builder builder, @Value("${multiviewer.base-url}")
    String base) {
        return builder.clone()
                .baseUrl(base)
                .requestFactory(requestFactory(Duration.ofSeconds(10), Duration.ofSeconds(30)))
                .build();
    }
}
