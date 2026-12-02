package org.dromara.web.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.PageResult;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.helper.DataPermissionHelper;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.game.common.controller.OnlineController;
import org.dromara.game.common.enums.RoomStatus;
import org.dromara.game.common.match.entity.GameMatchEntity;
import org.dromara.game.common.match.mapper.GameMatchMapper;
import org.dromara.game.common.room.GameRoom;
import org.dromara.game.common.room.GameRoomManager;
import org.dromara.system.api.model.LoginUser;
import org.dromara.system.domain.bo.SysRoleBo;
import org.dromara.system.domain.bo.SysUserBo;
import org.dromara.system.domain.vo.SysRoleVo;
import org.dromara.system.domain.vo.SysUserVo;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.service.ISysRoleService;
import org.dromara.system.service.ISysUserService;
import org.dromara.web.domain.vo.AdminDailyCountVO;
import org.dromara.web.domain.vo.AdminGameStatsVO;
import org.dromara.web.domain.vo.AdminOverviewVO;
import org.dromara.web.domain.vo.AdminPlayerGameStatVO;
import org.dromara.web.domain.vo.AdminPlayerMatchVO;
import org.dromara.web.domain.vo.AdminPlayerOptionVO;
import org.dromara.web.domain.vo.AdminPlayerStatsVO;
import org.dromara.web.domain.vo.AdminRoomVO;
import org.dromara.web.mapper.DicegoAdminMapper;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 管理员后台（统计 + 用户管理）。
 *
 * <p>超管校验采用双口径：框架内置 admin（userId 硬编码）或数据库角色 role_key=superadmin，
 * 与公告发布接口的业务超管口径保持一致。前端 roleGroup 判定只用于隐藏入口，
 * 这里才是真正的数据防线。
 *
 * <p>房间数据来自各游戏的内存 GameRoomManager（game_room 表并未被游戏模块使用），
 * 对局统计来自 game_match / game_match_player，用户总数来自 sys_user。
 */
@Slf4j
@RestController
@RequestMapping("/api/dicego/admin")
@RequiredArgsConstructor
public class DicegoAdminController {

    /** 平台超级管理员角色 key，与 DicegoNoticeController 保持一致 */
    private static final String SUPER_ADMIN_ROLE_KEY = "superadmin";

    /** 房间管理器 Bean 名到数据库 game_code 的映射 */
    private static final Map<String, String> BEAN_GAME_CODES = Map.of(
        "xiangqiRoomManager", "xiangqi",
        "splendorRoomManager", "splendor",
        "halliGalliRoomManager", "halli_galli",
        "magicalAthleteRoomManager", "magical_athlete",
        "incanGoldRoomManager", "incan_gold",
        "rootRoomManager", "root",
        "throneRoomManager", "dice_throne",
        "ludoRoomManager", "ludo",
        "unoRoomManager", "uno"
    );

    private final DicegoAdminMapper adminMapper;
    private final SysUserMapper userMapper;
    private final ISysUserService sysUserService;
    private final ISysRoleService sysRoleService;
    private final GameMatchMapper matchMapper;
    private final OnlineController onlineController;
    private final Map<String, GameRoomManager<?>> roomManagers;

    /** 后台编辑用户入参：账号、部门、头像与密码不在此开放 */
    public record AdminUserEditBody(
        Long userId,
        String nickName,
        String email,
        String phoneNumber,
        String gender,
        Integer age,
        String favGameTypes,
        String status,
        Long[] roleIds
    ) {
    }

    /** 平台总览：用户数 / 对局数 / 在线人数 / 进行中房间 + 近 7 日趋势 */
    @GetMapping("/overview")
    public R<AdminOverviewVO> overview() {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        AdminOverviewVO vo = new AdminOverviewVO();
        vo.setTotalUsers(userMapper.selectCount(null));
        vo.setTotalMatches(matchMapper.selectCount(
            Wrappers.lambdaQuery(GameMatchEntity.class).eq(GameMatchEntity::getDelFlag, "0")));
        vo.setOnlineCount(onlineCount());
        vo.setPlayingRooms(allRooms().stream()
            .filter(room -> room.getStatus() == RoomStatus.PLAYING)
            .count());
        List<AdminDailyCountVO> trend = adminMapper.selectMatchTrend();
        // SQL 用 date(start_time) 分组以兼容 only_full_group_by，这里转成前端要的 MM-dd
        trend.forEach(point -> {
            String day = point.getDay();
            if (day != null && day.length() >= 10) {
                point.setDay(day.substring(5, 10));
            }
        });
        vo.setTrend(trend);
        return R.ok(vo);
    }

    /** 游戏列表 + 各游戏游玩数据与热度 */
    @GetMapping("/games/stats")
    public R<List<AdminGameStatsVO>> gameStats() {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        List<AdminGameStatsVO> stats = adminMapper.selectGameStats();
        Map<String, Integer[]> roomsByGame = roomCounts();

        long maxRecent = stats.stream().mapToLong(s -> nvl(s.getRecentMatches())).max().orElse(0L);
        long maxRooms = stats.stream().mapToLong(s -> roomsByGame.getOrDefault(s.getGameCode(), new Integer[]{0, 0})[0]).max().orElse(0L);
        long maxConnected = stats.stream().mapToLong(s -> roomsByGame.getOrDefault(s.getGameCode(), new Integer[]{0, 0})[1]).max().orElse(0L);

        for (AdminGameStatsVO stat : stats) {
            Integer[] counts = roomsByGame.getOrDefault(stat.getGameCode(), new Integer[]{0, 0});
            stat.setActiveRooms(counts[0]);
            stat.setConnectedRooms(counts[1]);
            // 热度 = 近 7 日场次 60% + 活跃房间 30% + 有人连接的房间 10%，归一化到 0-100
            double heat = 100.0 * (
                0.6 * ratio(nvl(stat.getRecentMatches()), maxRecent)
                    + 0.3 * ratio(counts[0], maxRooms)
                    + 0.1 * ratio(counts[1], maxConnected));
            stat.setHeat((int) Math.round(heat));
        }
        return R.ok(stats);
    }

    /**
     * 切换游戏上线状态：只改 game_definition.playable，不动 del_flag / status。
     * 前端大厅目录每次加载都读这张表，下线的游戏立即从目录消失。
     */
    @PutMapping("/games/{gameCode}/playable")
    public R<Void> setGamePlayable(@PathVariable String gameCode, @RequestParam Integer playable) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        if (playable == null || (playable != 0 && playable != 1)) {
            return R.fail("上线状态只能是 0 或 1");
        }
        if (adminMapper.updateGamePlayable(gameCode, String.valueOf(playable)) == 0) {
            return R.fail("游戏不存在或状态未变更");
        }
        log.info("管理员{}游戏: gameCode={}, operator={}", playable == 1 ? "上线" : "下线",
            gameCode, LoginHelper.getUsername());
        return R.ok();
    }

    /** 关闭某款游戏的全部内存房间（等同于逐个解散，会广播 ROOM_CLOSED 并断连） */
    @PostMapping("/games/{gameCode}/rooms/close")
    public R<Integer> closeGameRooms(@PathVariable String gameCode) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        GameRoomManager<?> manager = roomManagerByGameCode(gameCode);
        if (manager == null) {
            return R.fail("该游戏没有房间管理器");
        }
        int closed = 0;
        for (String roomId : manager.listRoomIds()) {
            if (manager.closeRoom(roomId, "管理员关闭")) {
                closed++;
            }
        }
        log.info("管理员关闭游戏房间: gameCode={}, count={}, operator={}", gameCode, closed,
            LoginHelper.getUsername());
        return R.ok(closed);
    }

    /** 关闭单个房间：gameCode 用于定位管理器，避免不同游戏房间号撞车 */
    @PostMapping("/rooms/{gameCode}/{roomId}/close")
    public R<Void> closeRoom(@PathVariable String gameCode, @PathVariable String roomId) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        GameRoomManager<?> manager = roomManagerByGameCode(gameCode);
        if (manager == null || !manager.closeRoom(roomId, "管理员关闭")) {
            return R.fail("房间不存在或已被关闭");
        }
        log.info("管理员关闭房间: gameCode={}, roomId={}, operator={}", gameCode, roomId,
            LoginHelper.getUsername());
        return R.ok();
    }

    /** 实时房间列表（内存对象，重启后清空） */
    @GetMapping("/rooms")
    public R<List<AdminRoomVO>> rooms() {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        List<AdminRoomVO> rooms = new ArrayList<>();
        roomManagers.forEach((beanName, manager) -> {
            String gameCode = BEAN_GAME_CODES.getOrDefault(beanName, beanName);
            for (String roomId : manager.listRoomIds()) {
                GameRoom room = managerRoom(manager, roomId);
                if (room == null) {
                    continue;
                }
                AdminRoomVO vo = new AdminRoomVO();
                vo.setRoomId(room.getRoomId());
                vo.setGameCode(gameCode);
                vo.setHostName(room.getHostName());
                vo.setStatus(room.getStatus() == null ? "" : room.getStatus().name());
                vo.setOnline(room.hasConnectedPlayers());
                vo.setCreatedAt(LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(room.getCreatedAt()), java.time.ZoneId.systemDefault()));
                vo.setLastActivityAt(LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(room.getLastActivityAt()), java.time.ZoneId.systemDefault()));
                rooms.add(vo);
            }
        });
        rooms.sort(Comparator.comparing(AdminRoomVO::getLastActivityAt,
            Comparator.nullsLast(Comparator.reverseOrder())));
        return R.ok(rooms);
    }

    /**
     * 用户列表：绕过 @DataPermission 的数据范围过滤。
     *
     * <p>原生 /system/user/list 在 Mapper 上带 @DataPermission，按 create_by / dept_id 过滤。
     * 框架的放行只认内置 admin（硬编码 userId），业务超管 role_key=superadmin 会被
     * 当成普通账号过滤，导致 create_by=0 的注册用户全部不可见。
     * 管理后台已通过 isSuperAdmin() 做过硬校验，这里安全地使用 ignore 查看全量用户。
     */
    @GetMapping("/users")
    public R<PageResult<SysUserVo>> listUsers(SysUserBo query, PageQuery pageQuery) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        return R.ok(DataPermissionHelper.ignore(() -> sysUserService.selectPageUserList(query, pageQuery)));
    }

    /** 用户详情：列表查询不返回角色，编辑身份前按此接口补齐角色 */
    @GetMapping("/users/{userId}")
    public R<SysUserVo> userDetail(@PathVariable Long userId) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        SysUserVo user = sysUserService.selectUserById(userId);
        return user == null ? R.fail("用户不存在") : R.ok(user);
    }

    /** 可分配的角色列表：业务超管没有 system:role:list 菜单权限，走后台专用接口 */
    @GetMapping("/roles")
    public R<List<SysRoleVo>> roles() {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        return R.ok(sysRoleService.selectRoleList(new SysRoleBo()));
    }

    /** 玩家搜索：账号 / 昵称 / 用户ID 模糊匹配，供「游玩数据」选择特定玩家 */
    @GetMapping("/players/search")
    public R<List<AdminPlayerOptionVO>> searchPlayers(@RequestParam String keyword) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty()) {
            return R.ok(List.of());
        }
        return R.ok(adminMapper.searchPlayers(text));
    }

    /** 指定玩家的游戏数据：总览 + 分游戏统计 + 最近对局 */
    @GetMapping("/players/{userId}/stats")
    public R<AdminPlayerStatsVO> playerStats(@PathVariable Long userId) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        SysUserVo user = sysUserService.selectUserById(userId);
        if (user == null) {
            return R.fail("玩家不存在");
        }
        AdminPlayerStatsVO stats = adminMapper.selectPlayerSummary(userId);
        if (stats == null) {
            stats = new AdminPlayerStatsVO();
        }
        stats.setUserId(user.getUserId());
        stats.setUserName(user.getUserName());
        stats.setNickName(user.getNickName());
        stats.setRegisterTime(user.getCreateTime());
        stats.setGames(adminMapper.selectPlayerGameStats(userId));
        stats.setMatches(adminMapper.selectPlayerMatches(userId));
        return R.ok(stats);
    }

    /**
     * 编辑用户。
     *
     * <p>只开放昵称、联系方式、年龄、偏好、状态与角色；账号、部门、头像、密码保持原值，
     * 避免后台误操作破坏登录凭据。写操作走本控制器的 superadmin 校验，
     * 因此业务超管无需 sys_user:edit 菜单权限。
     */
    @PutMapping("/users")
    public R<Void> updateUser(@RequestBody AdminUserEditBody body) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        if (body.userId() == null) {
            return R.fail("用户ID不能为空");
        }
        if (isProtectedUser(body.userId())) {
            return R.fail("不允许修改超级管理员或当前登录用户");
        }
        SysUserVo existing = sysUserService.selectUserById(body.userId());
        if (existing == null) {
            return R.fail("用户不存在");
        }
        String nickName = body.nickName() == null ? existing.getNickName() : body.nickName().trim();
        if (StringUtils.isBlank(nickName)) {
            return R.fail("用户昵称不能为空");
        }

        SysUserBo bo = new SysUserBo();
        bo.setUserId(existing.getUserId());
        bo.setDeptId(existing.getDeptId());
        bo.setUserName(existing.getUserName());
        bo.setUserType(existing.getUserType());
        bo.setNickName(nickName);
        bo.setEmail(body.email() == null ? existing.getEmail() : body.email().trim());
        bo.setPhoneNumber(body.phoneNumber() == null ? existing.getPhoneNumber() : body.phoneNumber().trim());
        bo.setGender(body.gender() == null ? existing.getGender() : body.gender());
        bo.setAge(body.age() == null ? existing.getAge() : body.age());
        bo.setFavGameTypes(body.favGameTypes() == null ? existing.getFavGameTypes() : body.favGameTypes());
        bo.setAvatar(existing.getAvatar());
        bo.setStatus(body.status() == null ? existing.getStatus() : body.status());
        bo.setRemark(existing.getRemark());
        Long[] roleIds = body.roleIds() != null && body.roleIds().length > 0
            ? body.roleIds() : existing.getRoleIds();
        if (roleIds == null || roleIds.length == 0) {
            return R.fail("用户角色不能为空");
        }
        bo.setRoleIds(roleIds);
        bo.setPostIds(existing.getPostIds());

        sysUserService.checkUserAllowed(body.userId());
        // 业务超管的数据范围过滤只认内置 admin，这里已做 isSuperAdmin 硬校验，绕过数据范围
        DataPermissionHelper.ignore(() -> sysUserService.checkUserDataScope(body.userId()));
        if (!sysUserService.checkUserNameUnique(bo)) {
            return R.fail("登录账号已存在");
        }
        if (StringUtils.isNotBlank(bo.getPhoneNumber()) && !sysUserService.checkPhoneUnique(bo)) {
            return R.fail("手机号码已存在");
        }
        if (StringUtils.isNotBlank(bo.getEmail()) && !sysUserService.checkEmailUnique(bo)) {
            return R.fail("邮箱已存在");
        }
        sysUserService.updateUser(bo);
        log.info("管理员修改用户: userId={}, operator={}", body.userId(), LoginHelper.getUsername());
        return R.ok();
    }

    /** 删除用户：禁止删除内置 admin、业务超管和当前登录用户 */
    @DeleteMapping("/users/{userIds}")
    public R<Void> deleteUsers(@PathVariable Long[] userIds) {
        if (!isSuperAdmin()) {
            return R.fail(403, "仅平台超级管理员可访问");
        }
        if (userIds == null || userIds.length == 0) {
            return R.fail("未选择用户");
        }
        for (Long userId : userIds) {
            if (userId == null || isProtectedUser(userId)) {
                return R.fail("不允许删除超级管理员或当前登录用户");
            }
        }
        // deleteUserByIds 内部逐个 checkUserDataScope，业务超管需绕过按 create_by 的过滤
        DataPermissionHelper.ignore(() -> sysUserService.deleteUserByIds(userIds));
        log.info("管理员删除用户: userIds={}, operator={}", java.util.Arrays.toString(userIds), LoginHelper.getUsername());
        return R.ok();
    }

    /** 全部内存房间（忽略已并发摘除的房间） */
    private List<GameRoom> allRooms() {
        List<GameRoom> rooms = new ArrayList<>();
        roomManagers.values().forEach(manager -> {
            for (String roomId : manager.listRoomIds()) {
                GameRoom room = managerRoom(manager, roomId);
                if (room != null) {
                    rooms.add(room);
                }
            }
        });
        return rooms;
    }

    /** 每个游戏：[房间总数, 有人连接的房间数] */
    private Map<String, Integer[]> roomCounts() {
        Map<String, Integer[]> counts = new java.util.HashMap<>();
        roomManagers.forEach((beanName, manager) -> {
            String gameCode = BEAN_GAME_CODES.getOrDefault(beanName, beanName);
            Integer[] value = counts.computeIfAbsent(gameCode, key -> new Integer[]{0, 0});
            for (String roomId : manager.listRoomIds()) {
                GameRoom room = managerRoom(manager, roomId);
                if (room == null) {
                    continue;
                }
                value[0]++;
                if (room.hasConnectedPlayers()) {
                    value[1]++;
                }
            }
        });
        return counts;
    }

    /** 数据库 game_code → 对应游戏的房间管理器（BEAN_GAME_CODES 的反向查找） */
    private GameRoomManager<?> roomManagerByGameCode(String gameCode) {
        if (gameCode == null) return null;
        for (Map.Entry<String, String> entry : BEAN_GAME_CODES.entrySet()) {
            if (gameCode.equals(entry.getValue())) {
                return roomManagers.get(entry.getKey());
            }
        }
        return roomManagers.get(gameCode);
    }

    private GameRoom managerRoom(GameRoomManager<?> manager, String roomId) {
        try {
            return manager.getRoom(roomId);
        } catch (RuntimeException e) {
            log.debug("读取房间 {} 失败: {}", roomId, e.getMessage());
            return null;
        }
    }

    private long onlineCount() {
        Object value = onlineController.count().get("onlineCount");
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static long nvl(Number value) {
        return value == null ? 0L : value.longValue();
    }

    private static double ratio(long value, long max) {
        return max <= 0 ? 0.0 : (double) value / max;
    }

    /**
     * 写操作保护对象：内置 admin、当前登录用户、以及任何拥有 superadmin 角色的人。
     *
     * <p>仅靠 checkUserAllowed 只能挡住内置 admin，业务超管是数据库角色赋权的，
     * 必须在这里显式挡住，否则超管可以把自己或其他超管删掉。
     */
    private boolean isProtectedUser(Long userId) {
        if (LoginHelper.isSuperAdmin(userId)) {
            return true;
        }
        try {
            if (userId.equals(LoginHelper.getUserId())) {
                return true;
            }
        } catch (Exception e) {
            log.debug("读取当前登录用户失败: {}", e.getMessage());
        }
        SysUserVo user = sysUserService.selectUserById(userId);
        return user != null && user.getRoles() != null
            && user.getRoles().stream()
                .anyMatch(role -> SUPER_ADMIN_ROLE_KEY.equals(role.getRoleKey()));
    }

    /**
     * 超管判定：内置 admin 走 LoginHelper 的硬编码 userId，
     * 业务超管走 sys_role.role_key=superadmin，与公告发布接口一致。
     */
    private boolean isSuperAdmin() {
        try {
            if (LoginHelper.isSuperAdmin()) {
                return true;
            }
            LoginUser loginUser = LoginHelper.getLoginUser();
            return loginUser != null && loginUser.getRoles() != null
                && loginUser.getRoles().stream()
                    .anyMatch(role -> SUPER_ADMIN_ROLE_KEY.equals(role.getRoleKey()));
        } catch (Exception e) {
            log.debug("管理员权限校验失败: {}", e.getMessage());
            return false;
        }
    }
}
