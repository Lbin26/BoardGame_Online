package org.dromara.throne.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.throne.handler.ThroneWebSocketHandler;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 王权投铸行动超时任务：每 500ms 扫一遍对局中的房间，到点代当前行动者走一步。
 * 断线/AFK 时 {@link ThroneMatchRoom} 已把截止时间提前，因此短时间即可托管；
 * 在线玩家有完整的 20s 思考时间。与平台其它游戏同款自建 daemon 调度器，
 * 不依赖全局 {@code @EnableScheduling}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ThroneTimeoutTask {

    private static final long TICK_MS = 500;

    private final GameRoomManager<ThroneMatchRoom> roomManager;
    private final ThroneWebSocketHandler handler;

    private ScheduledExecutorService scheduler;

    @PostConstruct
    public void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "dice-throne-timeout");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(this::tick, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
        log.info("王权投铸行动超时任务启动（{}ms）", TICK_MS);
    }

    @PreDestroy
    public void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }

    /** 包级可见便于单测直接驱动，无需等待真实时钟。 */
    void tick() {
        long now = System.currentTimeMillis();
        for (String roomId : roomManager.listRoomIds()) {
            ThroneMatchRoom room = roomManager.getRoom(roomId);
            if (room == null || room.getStatus() != RoomStatus.PLAYING) {
                continue;
            }
            try {
                room.autoAction(now).ifPresent(action -> handler.broadcastAutoAction(roomId, room, action));
            } catch (Exception e) {
                log.warn("房间 {} 自动行动失败: {}", roomId, e.getMessage());
            }
        }
    }
}
