/** 平台超级管理员角色名（与后端 sys_role.role_name / role_key='superadmin' 对应） */
export const SUPER_ADMIN_ROLE_NAME = '超级管理员'

/**
 * 是否平台超级管理员。
 *
 * 以个人资料接口返回的 roleGroup 为准（数据库角色表），与后端公告发布接口的
 * superadmin 角色判定保持一致；不再按用户名/昵称硬编码白名单。
 */
export function isSuperAdmin(roleGroup?: string | null): boolean {
  return (roleGroup ?? '')
    .split(',')
    .map((name) => name.trim())
    .includes(SUPER_ADMIN_ROLE_NAME)
}

/** RuoYi 框架内置超管 userId（LoginHelper.isSuperAdmin 的硬编码口径） */
export const BUILTIN_ADMIN_USER_ID = Number('1761100000000000001')

/**
 * 后台入口判定：数据库角色 superadmin 或框架内置 admin。
 *
 * <p>与后端 DicegoAdminController 的双口径校验一致。userId 超过 JS 安全整数范围，
 * 字面量与后端 JSON 反序列化都会落到同一个近似值，故用 Number 比较。
 */
export function hasAdminAccess(roleGroup?: string | null, userId?: number | null): boolean {
  return isSuperAdmin(roleGroup) || (userId != null && Number(userId) === BUILTIN_ADMIN_USER_ID)
}
