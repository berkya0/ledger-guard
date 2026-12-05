package com.berkaykomur.auditorservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AuditorServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuditorServiceApplication.class, args);
    }

}
