package org.dromara.ludo.config;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.ludo.manager.LudoRoom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 飞行棋房间管理器。默认工厂仅占位：建房必须走
 * {@code createRoom(playerName, factory)} 携带容量（2-4），
 * 缺省工厂被调用说明调用方漏传参数，直接失败暴露问题。
 */
@Configuration
public class LudoRoomConfig {

    @Bean
    public GameRoomManager<LudoRoom> ludoRoomManager() {
        return new GameRoomManager<>(id -> {
            throw new IllegalStateException("飞行棋建房必须携带容量参数（见 LudoController#createRoom）");
        });
    }
}
