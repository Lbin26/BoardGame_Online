import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'

import { pinia } from '@/store'
import { useUserStore } from '@/store/user'
import { hasAdminAccess } from '@/constants/admin'

export const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    // 根路径直接进大厅；原游戏选择页（象棋/五子棋卡片）已删除
    { path: '/', redirect: '/lobby' },
    { path: '/login', name: 'login', component: () => import('@/views/login/index.vue') },
    {
      path: '/register',
      name: 'register',
      component: () => import('@/views/register/index.vue'),
    },
    {
      path: '/lobby',
      name: 'lobby',
      component: () => import('@/views/lobby/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/rules/:gameKey',
      name: 'rules',
      component: () => import('@/views/rules/index.vue'),
    },
    {
      path: '/game/:roomId',
      name: 'game',
      component: () => import('@/views/game/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/splendor/:roomId',
      name: 'splendor',
      component: () => import('@/views/splendor/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/halli-galli/:roomId',
      name: 'halliGalli',
      component: () => import('@/views/halliGalli/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/magical-athlete/:roomId',
      name: 'magicalAthlete',
      component: () => import('@/views/magicalAthlete/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/dice-throne/:roomId',
      name: 'diceThrone',
      component: () => import('@/views/diceThrone/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/incan-gold/:roomId',
      name: 'incanGold',
      component: () => import('@/views/incanGold/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/ludo/:roomId',
      name: 'ludo',
      component: () => import('@/views/ludo/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/uno/:roomId',
      name: 'uno',
      component: () => import('@/views/uno/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/exploding-kittens/:roomId',
      name: 'explodingKittens',
      component: () => import('@/views/explodingKittens/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/monopoly/:roomId',
      name: 'monopoly',
      component: () => import('@/views/monopoly/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/root',
      name: 'rootBoard',
      component: () => import('@/views/root/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/root/:roomId',
      name: 'rootGame',
      component: () => import('@/views/rootGame/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/design',
      name: 'design',
      component: () => import('@/views/design/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/profile',
      name: 'profile',
      component: () => import('@/views/profile/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('@/views/admin/index.vue'),
      meta: { requiresAuth: true, requiresAdmin: true },
    },
  ],
})

/** 全局路由守卫：校验登录态 */
router.beforeEach(async (to) => {
  const userStore = useUserStore(pinia)

  // 需登录但未登录：重定向到登录页并携带回跳地址
  if (to.meta.requiresAuth && !userStore.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  // 施工中游戏：展示板块与对战房一律禁止进入，避免旧书签/直接敲 URL 绕过卡片
  if (to.meta.underConstruction) {
    ElMessage.warning('茂林源记施工中，暂未开放')
    return { path: '/lobby' }
  }

  // 后台入口：刷新页面时 roleGroup 不在 localStorage，先补拉个人资料再判定
  if (to.meta.requiresAdmin && userStore.isLogin) {
    if (!userStore.userInfo) {
      try {
        await userStore.fetchProfile()
      } catch {
        return { path: '/lobby' }
      }
    }
    if (!hasAdminAccess(userStore.roleGroup, userStore.userInfo?.userId)) {
      return { path: '/lobby' }
    }
  }

  // 已登录访问登录/注册页：重定向大厅
  if (userStore.isLogin && (to.path === '/login' || to.path === '/register')) {
    return { path: '/lobby' }
  }
})

export default router
