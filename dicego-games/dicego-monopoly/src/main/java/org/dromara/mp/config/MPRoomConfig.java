package org.dromara.mp.config;

import org.dromara.game.common.room.GameRoomManager;
import org.dromara.mp.manager.MPRoom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 大富翁房间管理器。建房必须走 MPController#createRoom 携带容量与 recorder。 */
@Configuration
public class MPRoomConfig {

    @Bean
    public GameRoomManager<MPRoom> mpRoomManager() {
        return new GameRoomManager<>(id -> {
            throw new IllegalStateException("大富翁建房必须携带容量参数（见 MPController#createRoom）");
        });
    }
}
