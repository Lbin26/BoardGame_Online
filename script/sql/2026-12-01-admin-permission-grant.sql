-- ------------------------------------------------------------
-- 管理员授权：为所有 superadmin 角色账号补齐完整菜单与按钮权限
--
-- 背景：框架只把内置 admin（userId = 1761100000000000001）当作超管，
--       直接放行 *:*:*；业务超管「欧洲小跪族」虽然 role_key = 'superadmin'，
--       但 sys_role_menu 里没有任何记录，访问 /system/user/list、
--       system:user:edit / system:user:remove 等原生接口会被 403。
--
-- 执行库：boardgame_online（与 ry_vue.sql 同库）
-- 幂等：可重复执行；按 role_key 定位角色，已存在的授权不会重复插入。
-- ------------------------------------------------------------

SET @super_role_id = (
    SELECT role_id FROM sys_role
     WHERE role_key = 'superadmin' AND del_flag = '0'
     LIMIT 1
);

-- 1. 给 superadmin 角色授予全部在用菜单与按钮权限。
--    效果等价于框架内置超管的 *:*:*，且以后新加到该角色下的账号自动继承。
--    sys_menu 没有 del_flag 列，用 status='0' 过滤停用菜单。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT @super_role_id, m.menu_id
  FROM sys_menu m
 WHERE m.status = '0'
   AND NOT EXISTS (
       SELECT 1 FROM sys_role_menu rm
        WHERE rm.role_id = @super_role_id
          AND rm.menu_id = m.menu_id
   );

-- 2. 自检：应能看到用户管理菜单及修改/删除按钮权限
-- SELECT r.role_name, r.role_key, m.perms
--   FROM sys_role r
--   JOIN sys_role_menu rm ON rm.role_id = r.role_id
--   JOIN sys_menu m ON m.menu_id = rm.menu_id
--  WHERE r.role_key = 'superadmin'
--    AND m.perms IN ('system:user:list', 'system:user:edit', 'system:user:remove');

-- 3. 自检：当前所有管理员账号（拥有 superadmin 角色的用户）
-- SELECT u.user_name, u.nick_name, r.role_name
--   FROM sys_user u
--   JOIN sys_user_role ur ON ur.user_id = u.user_id
--   JOIN sys_role r ON r.role_id = ur.role_id
--  WHERE u.del_flag = '0' AND r.role_key = 'superadmin';

-- 4. 新增管理员：把某个在用账号加入 superadmin 角色（按需取消注释）
-- INSERT INTO sys_user_role (user_id, role_id)
-- SELECT u.user_id, @super_role_id
--   FROM sys_user u
--  WHERE u.del_flag = '0'
--    AND u.user_name = '这里填账号'
--    AND NOT EXISTS (
--        SELECT 1 FROM sys_user_role ur
--         WHERE ur.user_id = u.user_id AND ur.role_id = @super_role_id
--    );
