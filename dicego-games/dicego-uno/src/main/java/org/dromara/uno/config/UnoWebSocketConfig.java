package org.dromara.uno.config;

import lombok.RequiredArgsConstructor;
import org.dromara.uno.handler.UnoWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * UNO WS 端点：/ws/uno?roomId=..&playerName=..
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class UnoWebSocketConfig implements WebSocketConfigurer {

    private final UnoWebSocketHandler unoWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(unoWebSocketHandler, "/ws/uno")
            .setAllowedOrigins("*");
    }
}
