package org.dromara.ek.config;

import org.dromara.ek.manager.EKRoom;
import org.dromara.game.common.room.GameRoomManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 爆炸猫房间管理器。建房必须走 EKController#createRoom 携带容量与 recorder。 */
@Configuration
public class EKRoomConfig {

    @Bean
    public GameRoomManager<EKRoom> ekRoomManager() {
        return new GameRoomManager<>(id -> {
            throw new IllegalStateException("爆炸猫建房必须携带容量参数（见 EKController#createRoom）");
        });
    }
}
