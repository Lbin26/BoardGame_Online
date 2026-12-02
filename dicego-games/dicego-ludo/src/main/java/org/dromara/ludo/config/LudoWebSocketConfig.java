package org.dromara.ludo.config;

import lombok.RequiredArgsConstructor;
import org.dromara.ludo.handler.LudoWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 飞行棋 WS 端点：/ws/ludo?roomId=..&playerName=..
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class LudoWebSocketConfig implements WebSocketConfigurer {

    private final LudoWebSocketHandler ludoWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(ludoWebSocketHandler, "/ws/ludo")
            .setAllowedOrigins("*");
    }
}
