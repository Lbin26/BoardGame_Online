package org.dromara.uno.config;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.uno.manager.UnoRoom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * UNO 房间管理器。默认工厂仅占位：建房必须走
 * {@code createRoom(playerName, factory)} 携带容量（2-6）与 recorder，
 * 缺省工厂被调用说明调用方漏传参数，直接失败暴露问题。
 */
@Configuration
public class UnoRoomConfig {

    @Bean
    public GameRoomManager<UnoRoom> unoRoomManager() {
        return new GameRoomManager<>(id -> {
            throw new IllegalStateException("UNO 建房必须携带容量参数（见 UnoController#createRoom）");
        });
    }
}
