package com.berkaykomur.auditorservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient accountRestClient(@Value("${services.account.base-url}") String baseUrl) {
        return RestClient.builder().baseUrl(baseUrl).build();
    }

    @Bean
    public RestClient transferRestClient(@Value("${services.transfer.base-url}") String baseUrl) {
        return RestClient.builder().baseUrl(baseUrl).build();
    }
}