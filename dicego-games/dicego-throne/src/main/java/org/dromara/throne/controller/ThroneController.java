package org.dromara.throne.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.game.common.domain.bo.CreateRoomBO;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.system.api.model.LoginUser;
import org.dromara.throne.domain.bo.ThroneSeatBO;
import org.dromara.throne.handler.ThroneWebSocketHandler;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 王权投铸房间生命周期 REST：建房（2-4 人）/入座/起身/查询。开局走 WS 的 START_GAME。 */
@Slf4j
@RestController
@RequestMapping("/api/dice-throne")
@RequiredArgsConstructor
public class ThroneController {

    private final GameRoomManager<ThroneMatchRoom> roomManager;
    private final ThroneWebSocketHandler webSocketHandler;

    @PostMapping("/rooms")
    public Map<String, Object> createRoom(@RequestBody CreateRoomBO bo, HttpServletRequest request) {
        Map<String, Object> result = new HashMap<>();
        String playerName = bo.getPlayerName();
        if (playerName == null || playerName.isBlank()) {
            result.put("success", false);
            result.put("error", "玩家名不能为空");
            return result;
        }
        int maxPlayers = bo.getMaxPlayers() == null
            ? ThroneMatchRoom.MAX_PLAYERS : bo.getMaxPlayers();
        if (maxPlayers < ThroneMatchRoom.MIN_PLAYERS || maxPlayers > ThroneMatchRoom.MAX_PLAYERS) {
            result.put("success", false);
            result.put("error", "房间容量必须 2-4");
            return result;
        }
        ThroneMatchRoom room = roomManager.createRoom(playerName,
            id -> new ThroneMatchRoom(id, playerName, maxPlayers));
        room.takeSeat(playerName, 1);
        room.bindUser(playerName, resolveUserId(request));
        result.put("success", true);
        result.put("room", room.toVO(playerName));
        return result;
    }

    @PostMapping("/rooms/{roomId}/seat")
    public Map<String, Object> takeSeat(@PathVariable String roomId, @RequestBody ThroneSeatBO bo,
                                        HttpServletRequest request) {
        Map<String, Object> result = new HashMap<>();
        ThroneMatchRoom room = roomManager.getRoom(roomId);
        if (room == null) {
            return fail("房间不存在");
        }
        String playerName = bo.getPlayerName();
        if (playerName == null || playerName.isBlank()) {
            result.put("success", false);
            result.put("error", "玩家名不能为空");
            result.put("room", room.toVO(null));
            return result;
        }
        ThroneMatchRoom.SeatResult seatResult = room.takeSeat(playerName, bo.getSeatNo());
        if (seatResult == ThroneMatchRoom.SeatResult.SUCCESS) {
            room.bindUser(playerName, resolveUserId(request));
            webSocketHandler.broadcastSeatChange(roomId, room, playerName);
            result.put("success", true);
        } else {
            result.put("success", false);
            result.put("error", switch (seatResult) {
                case NOT_WAITING -> "对局已开始，无法入座";
                case SEAT_TAKEN -> "该座位已被占用";
                case ROOM_FULL -> "房间已满（最多 " + room.getMaxPlayers() + " 人）";
                default -> "座位号非法";
            });
        }
        result.put("room", room.toVO(playerName));
        return result;
    }

    @PostMapping("/rooms/{roomId}/stand")
    public Map<String, Object> standUp(@PathVariable String roomId, @RequestBody ThroneSeatBO bo) {
        Map<String, Object> result = new HashMap<>();
        ThroneMatchRoom room = roomManager.getRoom(roomId);
        if (room == null) {
            return fail("房间不存在");
        }
        if (room.standUp(bo.getPlayerName())) {
            webSocketHandler.broadcastSeatChange(roomId, room, bo.getPlayerName());
            result.put("success", true);
        } else {
            result.put("success", false);
            result.put("error", "当前无法起身");
        }
        result.put("room", room.toVO(bo.getPlayerName()));
        return result;
    }

    @GetMapping("/rooms/{roomId}")
    public Map<String, Object> getRoom(@PathVariable String roomId,
                                       @RequestParam(required = false) String playerName) {
        ThroneMatchRoom room = roomManager.getRoom(roomId);
        if (room == null) {
            return fail("房间不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("room", room.toVO(playerName));
        return result;
    }

    @GetMapping("/rooms")
    public Map<String, Object> listRooms() {
        Map<String, Object> result = new HashMap<>();
        List<Map<String, Object>> rooms = new ArrayList<>();
        for (String roomId : roomManager.listRoomIds()) {
            ThroneMatchRoom room = roomManager.getRoom(roomId);
            if (room == null) {
                continue;
            }
            rooms.add(Map.of(
                "roomId", room.getRoomId(),
                "hostName", room.getHostName(),
                "maxPlayers", room.getMaxPlayers(),
                "seatedCount", room.seatedCount(),
                "status", room.getStatus()
            ));
        }
        result.put("rooms", rooms);
        result.put("waitingCount", roomManager.countWaiting());
        result.put("playingCount", roomManager.countPlaying());
        return result;
    }

    private Map<String, Object> fail(String message) {
        Map<String, Object> result = new HashMap<>();
        result.put("success", false);
        result.put("error", message);
        return result;
    }

    /** 白名单路由上的 token 还原：无 token / 过期 / 异常按游客（0）处理。 */
    private Long resolveUserId(HttpServletRequest request) {
        if (request == null) {
            return 0L;
        }
        try {
            String auth = request.getHeader("Authorization");
            if (auth == null || !auth.startsWith("Bearer ")) {
                return 0L;
            }
            LoginUser user = LoginHelper.getLoginUser(auth.substring(7).trim());
            return user == null || user.getUserId() == null ? 0L : user.getUserId();
        } catch (Exception e) {
            log.debug("token 还原用户失败（按游客处理）: {}", e.getMessage());
            return 0L;
        }
    }
}
