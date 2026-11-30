package org.dromara.root.config;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.root.manager.RootRoom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 茂林源记房间管理器。默认工厂仅占位：建房必须走
 * {@code createRoom(playerName, factory)} 携带容量（2-4），
 * 缺省工厂被调用说明调用方漏传参数，直接失败暴露问题。
 */
@Configuration
public class RootRoomConfig {

    @Bean
    public GameRoomManager<RootRoom> rootRoomManager() {
        return new GameRoomManager<>(id -> {
            throw new IllegalStateException("茂林源记建房必须携带容量参数（见 RootController#createRoom）");
        });
    }
}
