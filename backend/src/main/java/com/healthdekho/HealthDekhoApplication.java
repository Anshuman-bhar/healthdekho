package com.healthdekho;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class HealthDekhoApplication {
    public static void main(String[] args) {
        SpringApplication.run(HealthDekhoApplication.class, args);
    }

    @Bean
    Clock businessClock(@Value("${app.business-zone}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
