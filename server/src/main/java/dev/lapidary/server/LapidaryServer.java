package dev.lapidary.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * The Lapidary online server. People create games over the HTTP API, then play them over
 * WebSockets with the same protocol and rules engine as LAN games; the server is the authority
 * that checks every move and runs the computer players.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class LapidaryServer {

    public static void main(String[] args) {
        SpringApplication.run(LapidaryServer.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
