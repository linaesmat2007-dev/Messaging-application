package com.csen503.chat.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import com.csen503.chat.transport.ChatSocketHandler;

/**
 * TRANSPORT LAYER setup.
 *
 * A WebSocket is a long-lived, two-way (full-duplex) TCP connection.
 * It starts as a normal HTTP request with "Upgrade: websocket"; the server answers
 * "101 Switching Protocols" and from then on both sides can send at any time over the same TCP socket.
 * That is why the server can PUSH new messages to a phone instantly (no refresh / polling).
 *
 * We open two endpoints, one per application-layer protocol. The handler picks the codec from the URL.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final ChatSocketHandler chatSocketHandler;

    public WebSocketConfig(ChatSocketHandler chatSocketHandler) {
        this.chatSocketHandler = chatSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(chatSocketHandler, "/ws/json", "/ws/text")
                .setAllowedOriginPatterns("*"); // phones open the page from the laptop's IP, allow it
    }

    /** Allow text messages up to 64 KB (the default limit is only 8 KB). */
    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(64 * 1024);
        return container;
    }
}