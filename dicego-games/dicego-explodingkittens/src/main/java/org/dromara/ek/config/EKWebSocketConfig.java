package org.dromara.ek.config;

import lombok.RequiredArgsConstructor;
import org.dromara.ek.handler.EKWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** 爆炸猫 WS 端点：/ws/ek?roomId=..&playerName=.. */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class EKWebSocketConfig implements WebSocketConfigurer {

    private final EKWebSocketHandler ekWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(ekWebSocketHandler, "/ws/ek")
            .setAllowedOrigins("*");
    }
}
