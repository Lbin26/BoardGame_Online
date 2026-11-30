package org.dromara.root.config;

import lombok.RequiredArgsConstructor;
import org.dromara.root.handler.RootWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** 茂林源记 WS 端点：/ws/root?roomId=..&playerName=.. */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class RootWebSocketConfig implements WebSocketConfigurer {

    private final RootWebSocketHandler rootWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(rootWebSocketHandler, "/ws/root")
            .setAllowedOrigins("*");
    }
}
