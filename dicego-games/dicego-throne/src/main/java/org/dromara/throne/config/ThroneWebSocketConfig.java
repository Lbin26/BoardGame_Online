package org.dromara.throne.config;

import lombok.RequiredArgsConstructor;
import org.dromara.throne.handler.ThroneWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** 王权投铸 WS 端点：/ws/dice-throne?roomId=..&playerName=.. */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class ThroneWebSocketConfig implements WebSocketConfigurer {

    private final ThroneWebSocketHandler handler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/dice-throne").setAllowedOrigins("*");
    }
}
