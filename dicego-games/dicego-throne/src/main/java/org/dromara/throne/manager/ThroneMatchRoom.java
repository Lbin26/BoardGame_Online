package org.dromara.throne.manager;

import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.room.GameRoom;
import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.config.ThroneConstants;
import org.dromara.throne.domain.AutoAction;
import org.dromara.throne.domain.DicePattern;
import org.dromara.throne.domain.GameState;
import org.dromara.throne.domain.PlayerPrivateState;
import org.dromara.throne.domain.SkillDefinition;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.domain.vo.ThroneRoomVO;
import org.dromara.throne.domain.vo.ThroneSnapshotVO;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 平台房间适配层。规则内核 ThroneRoom 保持纯 Java，不知道 GameRoom / WS / 登录；
 * 这里负责座位、在线状态、英雄选择、userId 绑定和按视角组装快照。
 * 身份统一用 playerName：入座时把它同时作为规则内核的 playerId。
 */
public class ThroneMatchRoom extends GameRoom {
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;

    public enum SeatResult { SUCCESS, NOT_WAITING, SEAT_TAKEN, ROOM_FULL, INVALID_SEAT }

    /** 建房时锁定的座位数（2-4），大厅容量选择由此生效。 */
    private final int maxPlayers;
    private final ThroneRoom engine;
    private final Map<Integer, String> seats = new TreeMap<>();
    private final Map<String, String> heroSelections = new LinkedHashMap<>();
    private final Map<String, Long> userIdByName = new HashMap<>();
    /** 终局结算幂等：GAME_OVER 广播与战绩落库都只走一次。 */
    private final AtomicBoolean settled = new AtomicBoolean(false);
    /** 对局记录主键与开局时间，终局补写 game_match 时使用。 */
    private Long matchId;
    private LocalDateTime startTime;

    public ThroneMatchRoom(String roomId, String hostName) {
        this(roomId, hostName, MAX_PLAYERS, new Random());
    }

    public ThroneMatchRoom(String roomId, String hostName, Random random) {
        this(roomId, hostName, MAX_PLAYERS, random);
    }

    /** 建房入口：容量由大厅选择后锁定。 */
    public ThroneMatchRoom(String roomId, String hostName, int maxPlayers) {
        this(roomId, hostName, maxPlayers, new Random());
    }

    /** 测试与建房共用：显式指定容量，便于注入固定随机源。 */
    public ThroneMatchRoom(String roomId, String hostName, int maxPlayers, Random random) {
        super(roomId, hostName);
        if (maxPlayers < MIN_PLAYERS || maxPlayers > MAX_PLAYERS) {
            throw new IllegalArgumentException("王权投铸房间容量必须 2-4: " + maxPlayers);
        }
        this.maxPlayers = maxPlayers;
        this.engine = new ThroneRoom(roomId, random);
    }

    public int getMaxPlayers() {
        return maxPlayers;
    }

    public ThroneRoom engine() {
        return engine;
    }

    public Integer seatOf(String playerName) {
        if (playerName == null) {
            return null;
        }
        for (Map.Entry<Integer, String> entry : seats.entrySet()) {
            if (playerName.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return null;
    }

    public int seatedCount() {
        return seats.size();
    }

    public String heroIdOf(String playerName) {
        return heroSelections.get(playerName);
    }

    public synchronized SeatResult takeSeat(String playerName, Integer seatNo) {
        if (status != RoomStatus.WAITING) {
            return SeatResult.NOT_WAITING;
        }
        if (seatOf(playerName) != null) {
            return SeatResult.SUCCESS;
        }
        if (seats.size() >= maxPlayers) {
            return SeatResult.ROOM_FULL;
        }
        int target = seatNo == null ? firstFreeSeat() : seatNo;
        if (target < 1 || target > maxPlayers) {
            return SeatResult.INVALID_SEAT;
        }
        if (seats.containsKey(target)) {
            return SeatResult.SEAT_TAKEN;
        }
        seats.put(target, playerName);
        return SeatResult.SUCCESS;
    }

    public synchronized boolean standUp(String playerName) {
        if (status != RoomStatus.WAITING || playerName == null || playerName.equals(getHostName())) {
            return false;
        }
        Integer seat = seatOf(playerName);
        if (seat == null) {
            return false;
        }
        seats.remove(seat);
        heroSelections.remove(playerName);
        userIdByName.remove(playerName);
        return true;
    }

    public synchronized boolean selectHero(String playerName, String heroId) {
        if (status != RoomStatus.WAITING || seatOf(playerName) == null || HeroRegistry.get(heroId) == null) {
            return false;
        }
        heroSelections.put(playerName, heroId);
        return true;
    }

    /** 至少两名玩家都选好英雄后启动规则内核；失败时房间状态不变。 */
    public synchronized boolean startGame() {
        if (status != RoomStatus.WAITING || seats.size() < MIN_PLAYERS) {
            return false;
        }
        for (String name : seats.values()) {
            if (heroSelections.get(name) == null) {
                return false;
            }
        }
        for (Map.Entry<Integer, String> entry : seats.entrySet()) {
            String name = entry.getValue();
            engine.addPlayer(name, name);
            engine.selectHero(name, heroSelections.get(name));
        }
        engine.startGame();
        settled.set(false);
        matchId = null;
        startTime = LocalDateTime.now();
        status = RoomStatus.PLAYING;
        return true;
    }

    public synchronized void markFinishedIfOver() {
        if (status == RoomStatus.PLAYING && engine.checkGameOver() != null) {
            status = RoomStatus.FINISHED;
        }
    }

    /** CAS 保证终局消息与战绩只结算一次；重复 checkGameOver 直接跳过。 */
    public boolean markSettledOnce() {
        return settled.compareAndSet(false, true);
    }

    public boolean isSettled() {
        return settled.get();
    }

    public List<String> playerNames() {
        return List.copyOf(seats.values());
    }

    /**
     * 同一真实账号用多个昵称入座时只保留首个绑定；其余降级为游客哨兵，
     * 避免终局补写 game_match_player 时撞 (match_id, user_id) 唯一键。
     */
    public synchronized void bindUser(String playerName, Long userId) {
        if (playerName == null || userId == null || userId <= 0) return;
        if (userIdByName.get(playerName) != null) {
            userIdByName.put(playerName, userId);
            return;
        }
        for (Map.Entry<String, Long> entry : userIdByName.entrySet()) {
            if (!entry.getKey().equals(playerName) && userId.equals(entry.getValue())) return;
        }
        userIdByName.put(playerName, userId);
    }

    /** 战绩聚合仍按真实账号统计；游客/多开降级账号返回 0，由公共服务跳过。 */
    public Long userIdOf(String playerName) {
        return userIdByName.get(playerName);
    }

    /** 对局明细使用：真实账号或负座位哨兵，保证同局 user_id 不重复。 */
    public long boundUserIdOf(String playerName) {
        Long bound = userIdByName.get(playerName);
        if (bound != null) return bound;
        Integer seat = seatOf(playerName);
        return seat == null ? 0L : -(long) seat;
    }

    public Long getMatchId() {
        return matchId;
    }

    public void adoptMatchId(Long matchId) {
        this.matchId = matchId;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public ThroneRoomVO toVO(String viewerName) {
        List<ThroneRoomVO.SeatVO> view = new ArrayList<>(maxPlayers);
        for (int seatNo = 1; seatNo <= maxPlayers; seatNo++) {
            String name = seats.get(seatNo);
            view.add(new ThroneRoomVO.SeatVO(seatNo, name,
                name != null && isConnected(name),
                name != null && isAfk(name),
                name == null ? null : heroSelections.get(name)));
        }
        return new ThroneRoomVO(getRoomId(), getHostName(), maxPlayers, getStatus(), view,
            seatOf(viewerName), Set.copyOf(afkPlayers()));
    }

    /** 等待阶段只给英雄选项；对局阶段 gameState 公共、self 私有，旁观者 self 为 null。 */
    public ThroneSnapshotVO snapshot(String viewerName) {
        List<ThroneSnapshotVO.HeroOptionVO> heroes = HeroRegistry.all().values().stream()
            .map(h -> new ThroneSnapshotVO.HeroOptionVO(h.id(), h.name(), h.description(),
                h.skills().stream().map(ThroneMatchRoom::toSkillOption).toList(),
                h.diceFaces().stream()
                    .map(f -> new ThroneSnapshotVO.DiceFaceVO(f.value(), f.name(), f.icon(), f.color()))
                    .toList(),
                h.tokens().stream()
                    .map(t -> new ThroneSnapshotVO.TokenOptionVO(
                        t.type().name(), t.name(), t.description(), t.maxStacks(), t.debuff()))
                    .toList()))
            .toList();
        if (!engine.isStarted()) {
            return new ThroneSnapshotVO(false, null, null, heroes);
        }
        GameState gameState = engine.gameState();
        PlayerPrivateState self = seatOf(viewerName) == null ? null : engine.playerView(viewerName).self();
        return new ThroneSnapshotVO(true, gameState, self, heroes);
    }

    /** 把技能定义里的骰型条件转成可展示的「骰面 × 数量」列表。 */
    private static ThroneSnapshotVO.SkillOptionVO toSkillOption(SkillDefinition skill) {
        List<ThroneSnapshotVO.DiceNeedVO> needs = diceNeeds(skill.requiredPattern());
        String text = needs.stream()
            .map(n -> n.faceName() + "×" + n.count() + (n.atLeast() ? "+" : ""))
            .collect(Collectors.joining("、"));
        return new ThroneSnapshotVO.SkillOptionVO(skill.id(), skill.name(), skill.description(), needs, text);
    }

    private static List<ThroneSnapshotVO.DiceNeedVO> diceNeeds(DicePattern pattern) {
        if (pattern == null || pattern.type() == null) {
            return List.of();
        }
        return switch (pattern.type()) {
            case COUNT -> pattern.faceName() == null
                ? List.of()
                : List.of(new ThroneSnapshotVO.DiceNeedVO(
                    pattern.faceName(), pattern.min() == null ? 0 : pattern.min(), true));
            case EXACT_SET -> pattern.faces() == null
                ? List.of()
                : pattern.faces().entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                    .map(e -> new ThroneSnapshotVO.DiceNeedVO(e.getKey(), e.getValue(), false))
                    .toList();
            case ALL_DIFFERENT -> List.of(new ThroneSnapshotVO.DiceNeedVO(
                "不同骰面", pattern.length() == null ? 5 : pattern.length(), true));
            case STRAIGHT -> List.of(new ThroneSnapshotVO.DiceNeedVO(
                "连续骰面", pattern.length() == null ? 5 : pattern.length(), true));
        };
    }

    @Override
    protected Collection<String> participantNames() {
        return List.copyOf(seats.values());
    }

    /**
     * 断线/重连同步到规则内核的 disconnected 标记，并调整当前行动者的倒计时。
     * 断线不清座位：同名重连由基类 selfSyncPayload 原位恢复画面。
     */
    @Override
    protected void onConnectedChanged(String playerName, boolean connected) {
        long now = System.currentTimeMillis();
        syncDisconnected(playerName);
        ThronePlayer active = engine.isStarted() ? engine.currentPlayer() : null;
        if (active == null || !active.id().equals(playerName)) {
            return;
        }
        if (connected && !isAfk(playerName)) {
            engine.resetDeadline(now);
        } else {
            engine.expediteDeadline(now, ThroneConstants.DISCONNECT_GRACE_MS);
        }
    }

    /** 前端 AFK 消息也走托管：等价于"人在但不操作"，同样提前倒计时。 */
    @Override
    public synchronized boolean setAfk(String playerName, boolean afk) {
        boolean changed = super.setAfk(playerName, afk);
        if (!changed || !engine.isStarted()) {
            return changed;
        }
        syncDisconnected(playerName);
        ThronePlayer active = engine.currentPlayer();
        if (active != null && active.id().equals(playerName)) {
            if (afk) {
                engine.expediteDeadline(System.currentTimeMillis(), ThroneConstants.DISCONNECT_GRACE_MS);
            } else {
                engine.resetDeadline(System.currentTimeMillis());
            }
        }
        return changed;
    }

    /** 超时任务入口：先按最新在线/AFK 状态刷新标记，再驱动一步自动动作。 */
    public Optional<AutoAction> autoAction(long now) {
        if (engine.isStarted()) {
            for (String name : seats.values()) {
                syncDisconnected(name);
            }
        }
        return engine.autoAction(now);
    }

    private void syncDisconnected(String playerName) {
        if (!engine.isStarted() || playerName == null) {
            return;
        }
        ThronePlayer player = engine.player(playerName);
        if (player != null) {
            player.setDisconnected(!isConnected(playerName) || isAfk(playerName));
        }
    }

    private int firstFreeSeat() {
        for (int i = 1; i <= maxPlayers; i++) {
            if (!seats.containsKey(i)) {
                return i;
            }
        }
        return -1;
    }
}
