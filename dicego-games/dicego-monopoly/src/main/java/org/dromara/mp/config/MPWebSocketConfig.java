package org.dromara.mp.config;

import lombok.RequiredArgsConstructor;
import org.dromara.mp.handler.MPWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** 大富翁 WS 端点：/ws/mp?roomId=..&playerName=.. */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class MPWebSocketConfig implements WebSocketConfigurer {

    private final MPWebSocketHandler mpWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(mpWebSocketHandler, "/ws/mp")
            .setAllowedOrigins("*");
    }
}
