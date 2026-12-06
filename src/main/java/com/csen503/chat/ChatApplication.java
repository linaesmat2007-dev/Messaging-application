package com.csen503.chat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point of the chat server.
 *
 * The laptop runs this program. It starts an embedded web server (Tomcat) on port 8080 that:
 *  - serves the chat web page to the phones (files in src/main/resources/static)
 *  - accepts WebSocket connections on /ws/json and /ws/text (see config/WebSocketConfig)
 *
 * @EnableScheduling turns on the timers used by MetricsService (rates are re-calculated every second).
 */
@SpringBootApplication
@EnableScheduling
public class ChatApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChatApplication.class, args);
    }
}