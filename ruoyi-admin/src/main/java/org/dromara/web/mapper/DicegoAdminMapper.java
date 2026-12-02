package org.dromara.web.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.dromara.web.domain.vo.AdminDailyCountVO;
import org.dromara.web.domain.vo.AdminGameStatsVO;
import org.dromara.web.domain.vo.AdminPlayerGameStatVO;
import org.dromara.web.domain.vo.AdminPlayerMatchVO;
import org.dromara.web.domain.vo.AdminPlayerOptionVO;
import org.dromara.web.domain.vo.AdminPlayerStatsVO;

import java.util.List;

/**
 * 管理员后台统计查询。
 *
 * <p>只读，全部基于既有表；game_match / game_match_player 的 del_flag 必须显式过滤，
 * 这两张表没有 @TableLogic 注解，不会被 MyBatis-Plus 自动带上逻辑删除条件。
 */
@Mapper
public interface DicegoAdminMapper {

    /**
     * 近 7 日按天聚合的对局数；没有对局的日期由前端补零。
     *
     * <p>SELECT 与 GROUP BY 必须用完全相同的表达式，否则 MySQL 8 的 only_full_group_by
     * 会拒绝 date_format(start_time, ...) 这类非聚合列。这里只取 date(start_time)，
     * 由 Controller 转成 MM-dd 交给前端。
     */
    @Select("""
        select date(start_time) as day,
               count(*) as `count`
          from game_match
         where del_flag = '0'
           and start_time >= date_sub(now(), interval 7 day)
         group by date(start_time)
         order by date(start_time) asc
        """)
    List<AdminDailyCountVO> selectMatchTrend();

    /**
     * 游戏定义 + 对局聚合。
     *
     * <p>以 game_definition 为主表，保证未上线/零对局的游戏也出现在后台列表里；
     * 游客用负座位哨兵，统计参与人数时排除。
     */
    @Select("""
        select g.game_code   as gameCode,
               g.game_name   as gameName,
               g.zone_code   as zoneCode,
               case when g.playable = '1' then 1 else 0 end as playable,
               g.sort_no     as sortNo,
               g.create_time as createTime,
               count(m.id)   as totalMatches,
               sum(case when m.start_time >= date_sub(now(), interval 7 day) then 1 else 0 end) as recentMatches,
               round(avg(case when m.match_status = '2' and m.end_time is not null
                              then timestampdiff(second, m.start_time, m.end_time) / 60.0 end), 1) as avgMinutes,
               count(distinct case when mp.user_id > 0 then mp.user_id end) as players,
               round(100.0 * sum(case when mp.win_flag = '1' then 1 else 0 end)
                     / nullif(count(mp.id), 0), 1) as winRate
          from game_definition g
          left join game_match m on m.game_code = g.game_code and m.del_flag = '0'
          left join game_match_player mp on mp.match_id = m.id and mp.del_flag = '0'
         where g.status = '0' and g.del_flag = '0'
         group by g.game_code, g.game_name, g.zone_code, g.playable, g.sort_no, g.create_time, g.id
         order by g.sort_no asc, g.id asc
        """)
    List<AdminGameStatsVO> selectGameStats();

    /** 管理员切换游戏上线状态；返回受影响行数 */
    @Update("""
        update game_definition
           set playable = #{playable}, update_time = now()
         where game_code = #{gameCode} and del_flag = '0'
        """)
    int updateGamePlayable(@Param("gameCode") String gameCode, @Param("playable") String playable);

    /** 玩家搜索（账号 / 昵称 / 用户ID），最多 20 条 */
    @Select("""
        select user_id as userId, user_name as userName, nick_name as nickName
          from sys_user
         where del_flag = '0'
           and (user_name like concat('%', #{keyword}, '%')
                or nick_name like concat('%', #{keyword}, '%')
                or cast(user_id as char) like concat('%', #{keyword}, '%'))
         order by user_id desc
         limit 20
        """)
    List<AdminPlayerOptionVO> searchPlayers(@Param("keyword") String keyword);

    /** 指定玩家的对局总览 */
    @Select("""
        select count(mp.id) as totalMatches,
               sum(case when mp.win_flag = '1' then 1 else 0 end) as wins,
               round(100.0 * sum(case when mp.win_flag = '1' then 1 else 0 end)
                     / nullif(count(mp.id), 0), 1) as winRate,
               round(avg(case when mp.rank_no > 0 then mp.rank_no end), 1) as avgRank,
               sum(case when mp.final_score is null then 0 else mp.final_score end) as totalScore,
               max(m.start_time) as lastPlayAt
          from game_match_player mp
          join game_match m on m.id = mp.match_id and m.del_flag = '0'
         where mp.user_id = #{userId} and mp.del_flag = '0'
        """)
    AdminPlayerStatsVO selectPlayerSummary(@Param("userId") Long userId);

    /** 指定玩家的分游戏统计 */
    @Select("""
        select m.game_code as gameCode,
               coalesce(g.game_name, m.game_code) as gameName,
               count(mp.id) as matches,
               sum(case when mp.win_flag = '1' then 1 else 0 end) as wins,
               round(100.0 * sum(case when mp.win_flag = '1' then 1 else 0 end)
                     / nullif(count(mp.id), 0), 1) as winRate,
               round(avg(case when mp.rank_no > 0 then mp.rank_no end), 1) as avgRank,
               max(m.start_time) as lastPlayAt
          from game_match_player mp
          join game_match m on m.id = mp.match_id and m.del_flag = '0'
          left join game_definition g on g.game_code = m.game_code and g.del_flag = '0'
         where mp.user_id = #{userId} and mp.del_flag = '0'
         group by m.game_code, g.game_name
         order by matches desc
        """)
    List<AdminPlayerGameStatVO> selectPlayerGameStats(@Param("userId") Long userId);

    /** 指定玩家最近 20 场对局 */
    @Select("""
        select m.match_no as matchNo,
               m.game_code as gameCode,
               m.player_count as playerCount,
               mp.seat_no as seatNo,
               mp.rank_no as rankNo,
               mp.final_score as score,
               mp.win_flag = '1' as win,
               m.match_status as status,
               m.start_time as startTime,
               m.end_time as endTime
          from game_match_player mp
          join game_match m on m.id = mp.match_id and m.del_flag = '0'
         where mp.user_id = #{userId} and mp.del_flag = '0'
         order by mp.id desc
         limit 20
        """)
    List<AdminPlayerMatchVO> selectPlayerMatches(@Param("userId") Long userId);
}
