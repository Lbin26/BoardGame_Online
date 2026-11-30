package org.dromara.throne.config;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 王权投铸房间管理器。2-4 人局，默认工厂仅占位，建房走 Controller。 */
@Configuration
public class ThroneRoomConfig {

    @Bean
    public GameRoomManager<ThroneMatchRoom> throneRoomManager() {
        return new GameRoomManager<>(id -> {
            throw new IllegalStateException("王权投铸建房必须携带创建者（见 ThroneController#createRoom）");
        });
    }
}
