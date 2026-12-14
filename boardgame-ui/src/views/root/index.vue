<script setup lang="ts">
/**
 * 茂林源记（Root）展示板块 —— 策略/重策区。
 * 当前为骨架页：玩法信息已按官方 Law 规则书整理，游戏内美术素材以 ArtSlot 占位，
 * 后续素材到位后只需在 constants/rootBoard.ts 填入 slot.path（详见页面底部说明）。
 */
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { goBackOrLobby } from '@/utils/navigation'
import ArtSlot from '@/components/ArtSlot.vue'
import {
  ALL_ART_SLOTS,
  BOARD_BASE_SLOT,
  CARDS,
  CLEARINGS,
  CLEARING_SLOT,
  CRAFTING_PIECES,
  FACTIONS,
  HERO_SLOTS,
  PANELS,
  PATH_LINKS,
  PIECE_SLOTS,
  ROOT_ART_BASE,
  PLAYER_SETUPS,
  MAP_VIEW_H,
  MAP_VIEW_W,
  mapX,
  nodeRuinPath,
  nodeSlotRect,
  RULE_DIGEST,
  SETUP_STEPS,
  SUIT_SLOTS,
  WINTER_MAP,
  readySlotCount,
  slotUrl,
  type PanelInfo,
} from '@/constants/rootBoard'
import {
  LIBRARY_ASSETS,
  LIBRARY_CATEGORIES,
  LIBRARY_TOTAL,
  type LibraryAsset,
} from '@/constants/rootLibrary'
import {
  CARD_TRANSLATIONS,
  cardHoverInfo,
  cardTranslation,
  panelGuide,
  type PanelSection,
  type TranslatedLine,
} from '@/constants/rootTranslations'

const router = useRouter()

/** 嵌入规则页时只保留图鉴主体，隐藏独立板块的导航/Hero/页脚 */
defineProps<{ embedded?: boolean }>()

const readyCount = computed(() => readySlotCount())
const totalCount = computed(() => ALL_ART_SLOTS.length)

/** 道路连线：把 id 解析成含坐标的线段，供 SVG 渲染 */
const lines = computed(() =>
  PATH_LINKS.map(([a, b]) => {
    const from = CLEARINGS.find((c) => c.id === a)!
    const to = CLEARINGS.find((c) => c.id === b)!
    return { id: `${a}-${b}`, x1: mapX(from.x), y1: from.y, x2: mapX(to.x), y2: to.y }
  }),
)

/** 角色面板图鉴：默认只看正面，可切换到包含背面的全部 16 页 */
const showAllPanels = ref(false)
const frontPanelCount = PANELS.filter((p) => p.side === 'front').length
const visiblePanels = computed(() =>
  showAllPanels.value ? PANELS : PANELS.filter((p) => p.side === 'front'),
)

/** 通用放大查看器：角色面板与卡面共用 */
interface Lightbox {
  src: string
  title: string
  sub: string
  note: string
  /** 中文译文：逐条原文→译文对照 */
  translation: {
    title: string
    tagline?: string
    traits: TranslatedLine[]
    sections: PanelSection[]
    note?: string
  } | null
}
const lightbox = ref<Lightbox | null>(null)
/** 放大框是否显示中文译文（默认显示） */
const showTranslation = ref(true)

function openPanel(panel: PanelInfo): void {
  const key = `${panel.key}-${panel.side}`
  const guide = panelGuide(key)
  lightbox.value = {
    src: slotUrl(panel.slot),
    title: `${panel.name} · ${panel.side === 'front' ? '正面' : '背面'}`,
    sub: `${panel.en} · PDF 第 ${panel.page} 页`,
    note: panel.note,
    translation: guide
      ? {
          title: guide.title,
          tagline: guide.tagline,
          traits: guide.traits,
          sections: guide.sections,
          note: guide.note,
        }
      : null,
  }
  showTranslation.value = true
}
function openCard(card: (typeof CARDS)[number]): void {
  const tr = CARD_TRANSLATIONS[card.key]
  lightbox.value = {
    src: slotUrl(card.slot),
    title: `${card.nameZh} · ${card.name}`,
    sub: `${card.category} · ${card.suit === 'bunny' ? '兔' : { bird: '鸟', fox: '狐', mouse: '鼠' }[card.suit]}花色`,
    note: card.text,
    translation: tr
      ? {
          title: tr.name,
          sections: [{ heading: tr.kind === 'dominance' ? '支配卡' : tr.kind === 'ambush' ? '伏击牌' : '制作卡', lines: [{ en: card.name, zh: tr.text }] }],
          traits: [],
        }
      : null,
  }
  showTranslation.value = true
}

/** 官方素材资料库：按类别筛选，点击放大 */
const libraryCategory = ref('all')
const visibleLibrary = computed(() =>
  libraryCategory.value === 'all'
    ? LIBRARY_ASSETS
    : LIBRARY_ASSETS.filter((a) => a.category === libraryCategory.value),
)
function openAsset(asset: LibraryAsset): void {
  const tr = cardTranslation(asset.id)
  lightbox.value = {
    src: `${ROOT_ART_BASE}/library/${asset.path}`,
    title: tr ? tr.name : asset.label,
    sub: `${asset.categoryLabel} · ${asset.id}`,
    note: tr ? tr.text : '来源：LederCards/cards · Root 官方卡图',
    translation: tr
      ? {
          title: tr.name,
          sections: [{ heading: '卡牌译文', lines: [{ en: asset.label, zh: tr.text }] }],
          traits: [],
        }
      : null,
  }
  showTranslation.value = true
}
function closePanel(): void {
  lightbox.value = null
}

/** 鼠标悬浮卡牌译文：卡名 / 卡牌类型 / 效果 / 制作所需工坊费用 */
const cardTip = ref<ReturnType<typeof cardHoverInfo> | null>(null)
const tipPos = ref({ x: 0, y: 0 })
function showCardTip(event: MouseEvent, key: string, kind: string, fallbackEffect: string, suitZh?: string): void {
  cardTip.value = cardHoverInfo(key, { kind, effect: fallbackEffect, suitZh })
  tipPos.value = { x: event.clientX, y: event.clientY }
}
function hideCardTip(): void {
  cardTip.value = null
}
const SUIT_ZH_SHORT: Record<string, string> = { bird: '鸟', bunny: '兔', fox: '狐', mouse: '鼠' }
const CARD_CATEGORY_KIND: Record<string, string> = { 制作卡: 'craft', 支配卡: 'dominance', 伏击牌: 'ambush' }
function showGalleryTip(event: MouseEvent, card: (typeof CARDS)[number]): void {
  showCardTip(event, card.key, CARD_CATEGORY_KIND[card.category] ?? 'craft', card.text, SUIT_ZH_SHORT[card.suit])
}
function showLibraryTip(event: MouseEvent, asset: LibraryAsset): void {
  showCardTip(event, asset.id, 'craft', '官方卡面素材，暂无中文译文')
}
function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') closePanel()
}
onMounted(() => document.addEventListener('keydown', onKeydown))
onUnmounted(() => document.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="root-board-page" :class="{ 'is-embedded': embedded }">
    <!-- 顶部导航 -->
    <header v-if="!embedded" class="board-nav">
      <button type="button" class="back-btn" @click="goBackOrLobby(router)">⬅ 返回</button>
      <div class="nav-mid">
        <span class="nav-seal">⚙️</span>
        <span>策略 / 重策区</span>
        <span class="nav-sep">/</span>
        <strong>茂林源记</strong>
      </div>
      <button type="button" class="rules-btn" @click="router.push('/rules/root')">📖 规则</button>
    </header>

    <!-- Hero：海报剪影 + 标题 -->
    <section v-if="!embedded" class="board-hero">
      <div class="hero-poster" aria-hidden="true"></div>
      <div class="hero-body">
        <p class="hero-eyebrow">A GAME OF WOODLAND OIGHE AND RIGHTEOUSNESS</p>
        <h1>茂林源记 <span>Root</span></h1>
        <p class="hero-story">
          猫侯爵的伐木场吞食森林，鹰王朝垂涎旧日的王座，林地联盟在树根间点燃反抗，流浪者在各方之间穿行。
          四股势力以完全不同的方式争夺同一片林地——谁先把自己的旗帜插满森林，谁就是这里新的律法。
        </p>
        <div class="hero-tags">
          <span>1–4 人</span>
          <span>约 90 分钟</span>
          <span>不对称派系</span>
          <span>领地控制</span>
          <span>长线布局</span>
        </div>
        <div class="hero-status">
          <span class="status-badge">🚧 美术整合中 · 对战引擎筹备中</span>
          <span class="slot-progress">素材槽 {{ readyCount }}/{{ totalCount }} 已到位</span>
        </div>
      </div>
      <!-- 海报素材槽（当前用官方封面占位） -->
      <div class="hero-art-slot">
        <ArtSlot :slot="HERO_SLOTS[0]" />
      </div>
    </section>

    <!-- 板块主体 -->
    <main class="board-main">
      <!-- 森林版图骨架 -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">壹</span>森林版图</h2>
          <p>13 处清空地、22 条道路，1:1 复刻线稿布局：圆内方块为建筑槽，菱形为遗迹。</p>
        </div>

        <div class="map-frame">
          <ArtSlot :slot="BOARD_BASE_SLOT" class="map-base" />
          <svg
            class="map-graph"
            :viewBox="`0 0 ${MAP_VIEW_W} ${MAP_VIEW_H}`"
            preserveAspectRatio="xMidYMid meet"
            aria-hidden="true"
          >
            <line
              v-for="line in lines"
              :key="line.id"
              :x1="line.x1" :y1="line.y1" :x2="line.x2" :y2="line.y2"
              class="map-path"
            />
            <g v-for="c in CLEARINGS" :key="c.id" class="map-node" :title="`${c.id} · ${c.name} · ${c.suit} · ${c.slots} 槽`">
              <circle :cx="mapX(c.x)" :cy="c.y" :r="c.r" class="map-node-circle" />
              <rect
                v-for="(p, i) in c.slotPos"
                :key="i"
                :x="nodeSlotRect(c, p).x" :y="nodeSlotRect(c, p).y"
                width="3" height="2.4" rx="0.6"
                class="map-node-slot"
              />
              <path v-if="c.ruin" :d="nodeRuinPath(c)" class="map-node-ruin" />
            </g>
          </svg>
        </div>
        <p class="map-legend">
          <span><i class="dot suit-fox"></i>狐</span>
          <span><i class="dot suit-rabbit"></i>兔</span>
          <span><i class="dot suit-mouse"></i>鼠</span>
          <span>▢ 建筑槽</span>
          <span>◇ 遗迹</span>
          <span class="legend-note">清空地底图槽：<code>{{ CLEARING_SLOT.file }}</code></span>
        </p>
      </section>

      <!-- 四大派系 -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">贰</span>四大派系</h2>
          <p>每名玩家选择不同派系，规则、行动节奏与得分方式都不相同。派系卡图已接入你提供的官方面板裁切图。</p>
        </div>
        <div class="faction-grid">
          <article v-for="f in FACTIONS" :key="f.id" class="faction-card">
            <div class="faction-art"><ArtSlot :slot="f.slot" /></div>
            <div class="faction-body">
              <div class="faction-title">
                <span class="faction-icon" aria-hidden="true">{{ f.icon }}</span>
                <div>
                  <h3>{{ f.name }}</h3>
                  <p class="faction-en">{{ f.en }}</p>
                </div>
              </div>
              <p class="faction-summary">{{ f.summary }}</p>
              <p class="faction-score">得分方式：{{ f.score }}</p>
            </div>
          </article>
        </div>
      </section>

      <!-- 角色面板图鉴（用户提供的 16 页 PDF） -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">叁</span>角色面板图鉴</h2>
          <p>
            素材来自你提供的《角色面板》PDF，共 16 页：{{ frontPanelCount }} 张正面为可游玩面板，其余为背面布置说明。
            点击任意卡片可放大查看，图片均已登记为素材槽。
          </p>
        </div>
        <div class="panel-toolbar">
          <div class="panel-tabs">
            <button
              type="button"
              :class="{ active: !showAllPanels }"
              @click="showAllPanels = false"
            >
              仅正面 · {{ frontPanelCount }}
            </button>
            <button
              type="button"
              :class="{ active: showAllPanels }"
              @click="showAllPanels = true"
            >
              全部页面 · {{ PANELS.length }}
            </button>
          </div>
          <span class="panel-hint">1100×853 WebP · 已登记 {{ PANELS.length }} 个面板槽位</span>
        </div>
        <div class="panel-grid">
          <button
            v-for="p in visiblePanels"
            :key="p.slot.id"
            type="button"
            class="panel-card"
            :title="`放大查看：${p.slot.label}`"
            @click="openPanel(p)"
          >
            <span class="panel-thumb">
              <img :src="slotUrl(p.slot)" :alt="p.slot.label" loading="lazy" />
              <span class="panel-page">P{{ p.page }}</span>
            </span>
            <span class="panel-meta">
              <strong>{{ p.name }}</strong>
              <span class="panel-side">{{ p.side === 'front' ? '正面' : '背面' }}</span>
            </span>
            <span class="panel-en">{{ p.en }}</span>
            <span class="panel-trans-badge">📖 含中文逐条译文</span>
            <span class="panel-note">{{ p.note }}</span>
          </button>
        </div>
      </section>

      <!-- 卡牌花色与棋子 -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">肆</span>卡牌与棋子</h2>
          <p>
            四种花色构成牌库，鸟牌为万能牌。卡面图来自 LederCards/cards 官方数据（基础游戏），点击可放大；棋子与物品槽仍为占位。
          </p>
        </div>
        <div class="card-gallery">
          <article v-for="c in CARDS" :key="c.key" class="card-gallery-item">
            <button
              type="button"
              class="card-gallery-btn"
              @click="openCard(c)"
              @mouseenter="showGalleryTip($event, c)"
              @mouseleave="hideCardTip"
            >
              <img :src="slotUrl(c.slot)" :alt="c.slot.label" loading="lazy" />
            </button>
            <div class="card-gallery-meta">
              <strong>{{ CARD_TRANSLATIONS[c.key]?.name ?? c.nameZh }}</strong>
              <span class="card-cat">{{ c.category }}</span>
            </div>
            <p class="card-gallery-en">{{ c.name }}</p>
            <p class="card-gallery-text">{{ CARD_TRANSLATIONS[c.key]?.text ?? c.text }}</p>
          </article>
        </div>
        <div class="asset-columns">
          <div class="asset-col">
            <h3 class="asset-title">卡牌花色</h3>
            <div class="card-grid">
              <ArtSlot v-for="s in SUIT_SLOTS" :key="s.id" :slot="s" />
            </div>
          </div>
          <div class="asset-col">
            <h3 class="asset-title">棋子 / 物品</h3>
            <div class="piece-grid">
              <ArtSlot v-for="p in PIECE_SLOTS" :key="p.id" :slot="p" />
            </div>
          </div>
        </div>
      </section>

      <!-- 官方素材资料库 -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">伍</span>官方素材资料库</h2>
          <p>
            来自 LederCards/cards 仓库的 Root 官方卡图，共 {{ LIBRARY_TOTAL }} 张，已全部下载并转为 WebP。
            按类别筛选，点击任意图片可放大查看。注意：该仓库不含森林版图素材，版图槽仍待补。
          </p>
        </div>
        <div class="panel-toolbar">
          <div class="panel-tabs library-tabs">
            <button
              type="button"
              :class="{ active: libraryCategory === 'all' }"
              @click="libraryCategory = 'all'"
            >
              全部 · {{ LIBRARY_TOTAL }}
            </button>
            <button
              v-for="cat in LIBRARY_CATEGORIES"
              :key="cat.key"
              type="button"
              :class="{ active: libraryCategory === cat.key }"
              @click="libraryCategory = cat.key"
            >
              {{ cat.label }}
            </button>
          </div>
          <span class="panel-hint">当前显示 {{ visibleLibrary.length }} 张</span>
        </div>
        <div class="library-grid">
          <button
            v-for="asset in visibleLibrary"
            :key="asset.id"
            type="button"
            class="library-card"
            @click="openAsset(asset)"
            @mouseenter="showLibraryTip($event, asset)"
            @mouseleave="hideCardTip"
          >
            <img :src="`${ROOT_ART_BASE}/library/${asset.path}`" :alt="asset.label" loading="lazy" />
            <span class="library-label">{{ cardTranslation(asset.id)?.name ?? asset.label }}</span>
          </button>
        </div>
      </section>

      <!-- 规则精要 -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">陆</span>规则精要</h2>
          <p>
            依据官方《Root: The Law of Root》（2020 第五版）与 LederCards/rules 的最新规则（2025-10-08 更新）整理；下一节的入门内容来自《Learning to Play》。完整规则见顶部「规则」页。
          </p>
        </div>
        <div class="digest-grid">
          <article v-for="(sec, i) in RULE_DIGEST" :key="sec.title" class="digest-card">
            <h3><span class="digest-no">{{ i + 1 }}</span>{{ sec.title }}</h3>
            <p v-for="(para, j) in sec.paragraphs" :key="j" class="digest-para">{{ para }}</p>
            <ul v-if="sec.bullets" class="digest-list">
              <li v-for="(b, j) in sec.bullets" :key="j">{{ b }}</li>
            </ul>
          </article>
        </div>
      </section>

      <!-- 新手上路（Learning to Play） -->
      <section class="board-section">
        <div class="section-head">
          <h2><span class="sec-no">柒</span>新手上路</h2>
          <p>依据官方《Learning to Play》整理：从零布置到人数配置，第一次开局照着做即可。</p>
        </div>

        <div class="starter-grid">
          <!-- 设置流程 -->
          <article class="starter-card setup-card">
            <h3><span class="mini-no">1</span>布置流程</h3>
            <ol class="setup-steps">
              <li v-for="(step, i) in SETUP_STEPS" :key="i">{{ step }}</li>
            </ol>
          </article>

          <!-- 人数配置 -->
          <article class="starter-card">
            <h3><span class="mini-no">2</span>人数配置</h3>
            <div class="player-setups">
              <div v-for="p in PLAYER_SETUPS" :key="p.count" class="player-row">
                <span class="player-count">{{ p.count }}</span>
                <div>
                  <p class="player-factions">{{ p.factions }}</p>
                  <p class="player-tip">{{ p.tip }}</p>
                </div>
              </div>
            </div>
          </article>

          <!-- 制作件对照 -->
          <article class="starter-card">
            <h3><span class="mini-no">3</span>各派系制作件</h3>
            <p class="starter-note">制作卡牌时，需激活与卡牌花色对应的制作件；每个制作件每回合只能激活一次。</p>
            <div class="craft-table">
              <div v-for="c in CRAFTING_PIECES" :key="c.faction" class="craft-row">
                <span>{{ c.faction }}</span>
                <span class="craft-arrow">→</span>
                <strong>{{ c.piece }}</strong>
              </div>
            </div>
          </article>

          <!-- 冬季地图 -->
          <article class="starter-card winter-card">
            <h3><span class="mini-no">4</span>{{ WINTER_MAP.title }}</h3>
            <p v-for="(para, i) in WINTER_MAP.paragraphs" :key="i" class="starter-note">{{ para }}</p>
            <ul class="winter-list">
              <li v-for="(b, i) in WINTER_MAP.bullets" :key="i">{{ b }}</li>
            </ul>
          </article>
        </div>
      </section>

      <!-- 素材接入说明 -->
      <section class="board-section handoff-section">
        <div class="section-head">
          <h2><span class="sec-no">捌</span>美术素材槽清单</h2>
          <p>海报、四大派系卡、16 页角色面板与 16 张官方卡面已接入；版图底图与棋子仍为占位。后续按下列槽位一一替换即可，无需改动页面结构。</p>
        </div>
        <div class="handoff-steps">
          <ol>
            <li>把图片放入 <code>boardgame-ui/public/art/root/</code> 下的对应目录（文件名见下表）。</li>
            <li>在 <code>src/constants/rootBoard.ts</code> 中找到对应 slot，把 <code>path: ''</code> 改成实际相对路径，例如 <code>path: 'hero/poster.webp'</code>。</li>
            <li>刷新页面，占位框会自动替换为图片；顶部「素材槽 N/M 已到位」同步更新。</li>
          </ol>
        </div>
        <div class="slot-table-wrap">
          <table class="slot-table">
            <thead>
              <tr><th>槽位 ID</th><th>位置</th><th>建议文件名</th><th>规格建议</th><th>状态</th></tr>
            </thead>
            <tbody>
              <tr v-for="slot in ALL_ART_SLOTS" :key="slot.id">
                <td><code>{{ slot.id }}</code></td>
                <td>{{ slot.label }}</td>
                <td><code>{{ slot.file }}</code></td>
                <td>{{ slot.spec }}</td>
                <td>
                  <span class="slot-state" :class="slot.path ? 'ok' : 'todo'">
                    {{ slot.path ? '已到位' : '待补' }}
                  </span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </main>

    <!-- 角色面板放大查看 -->
    <div
      v-if="lightbox"
      class="panel-modal"
      role="dialog"
      aria-modal="true"
      :aria-label="lightbox.title"
      @click.self="closePanel"
    >
      <div class="panel-modal-inner">
        <button type="button" class="panel-modal-close" aria-label="关闭" @click="closePanel">✕</button>
        <img :src="lightbox.src" :alt="lightbox.title" />
        <div class="panel-modal-caption">
          <div class="caption-head">
            <div>
              <strong>{{ lightbox.title }}</strong>
              <span>{{ lightbox.sub }}</span>
            </div>
            <button
              v-if="lightbox.translation"
              type="button"
              class="trans-toggle"
              @click="showTranslation = !showTranslation"
            >
              {{ showTranslation ? '中文译文 ▾' : '查看译文 ▸' }}
            </button>
          </div>
          <p>{{ lightbox.note }}</p>
          <!-- 中文译文对照 -->
          <div v-if="lightbox.translation && showTranslation" class="trans-block">
            <div class="trans-intro">
              <strong>{{ lightbox.translation.title }}</strong>
              <p v-if="lightbox.translation.tagline">{{ lightbox.translation.tagline }}</p>
            </div>
            <div v-if="lightbox.translation.traits.length" class="trans-traits">
              <div v-for="(t, i) in lightbox.translation.traits" :key="i" class="trans-trait">
                <span class="trans-en">{{ t.en }}</span>
                <span class="trans-arrow">→</span>
                <span class="trans-zh">{{ t.zh }}</span>
              </div>
            </div>
            <div v-for="(sec, si) in lightbox.translation.sections" :key="si" class="trans-section">
              <h4>{{ sec.heading }}</h4>
              <div v-for="(line, li) in sec.lines" :key="li" class="trans-line">
                <span class="trans-en">{{ line.en }}</span>
                <span class="trans-zh">{{ line.zh }}</span>
              </div>
            </div>
            <p v-if="lightbox.translation.note" class="trans-footnote">{{ lightbox.translation.note }}</p>
          </div>
        </div>
      </div>
    </div>

    <footer v-if="!embedded" class="board-footer">
      <span>茂林源记 Root · 策略/重策区板块</span>
      <span class="footer-note">资料来源：Law of Root、Learning to Play、LederCards 卡面/规则仓库与用户提供的角色面板 PDF</span>
    </footer>

    <div
      v-if="cardTip"
      class="card-hover-tip"
      :style="{ left: `${tipPos.x + 14}px`, top: `${tipPos.y + 14}px` }"
    >
      <strong class="cht-name">{{ cardTip.name }}</strong>
      <div class="cht-row"><span>卡牌类型</span><b>{{ cardTip.type }}</b></div>
      <div class="cht-row"><span>制作费用</span><b>{{ cardTip.workshopCost }}</b></div>
      <p class="cht-effect">{{ cardTip.effect }}</p>
    </div>
  </div>
</template>

<style scoped lang="scss">
.root-board-page {
  min-height: 100vh;
  padding-bottom: 40px;
  color: var(--ink);
}

/* ---- 顶部导航 ---- */
.board-nav {
  display: flex;
  align-items: center;
  gap: 16px;
  max-width: 1180px;
  margin: 0 auto;
  padding: 18px 20px 0;
}
.back-btn,
.rules-btn {
  flex: none;
  font: inherit;
  font-size: 13px;
  color: var(--muted);
  background: transparent;
  border: 1px solid var(--line);
  border-radius: 999px;
  padding: 6px 14px;
  cursor: pointer;
  transition: border-color 0.2s, color 0.2s;
  &:hover {
    border-color: var(--accent-hover);
    color: var(--ink);
  }
}
.rules-btn {
  color: var(--color-primary);
  border-color: var(--accent-line, var(--line));
  background: var(--accent-soft);
}
.nav-mid {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--muted);
  margin-right: auto;
}
.nav-seal {
  font-size: 16px;
}
.nav-sep {
  opacity: 0.5;
}
.nav-mid strong {
  color: var(--ink);
}

/* ---- Hero ---- */
.board-hero {
  position: relative;
  max-width: 1140px;
  margin: 18px auto 0;
  padding: 36px clamp(20px, 4vw, 48px);
  border: 1px solid var(--line);
  border-radius: 18px;
  overflow: hidden;
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}
.hero-poster {
  position: absolute;
  inset: 0;
  background-image: url('/posters/root.webp');
  background-repeat: no-repeat;
  background-position: right center;
  background-size: auto 130%;
  filter: saturate(1.1) brightness(0.82);
  opacity: 0.28;
  -webkit-mask-image: linear-gradient(90deg, #000 0%, rgba(0, 0, 0, 0.45) 45%, transparent 78%);
  mask-image: linear-gradient(90deg, #000 0%, rgba(0, 0, 0, 0.45) 45%, transparent 78%);
  pointer-events: none;
}
.hero-body {
  position: relative;
  z-index: 1;
  max-width: 660px;
}
.hero-eyebrow {
  margin: 0 0 8px;
  font-size: 11px;
  letter-spacing: 0.16em;
  color: var(--color-primary);
  opacity: 0.9;
}
.board-hero h1 {
  margin: 0 0 14px;
  font-family: var(--font-display);
  font-size: clamp(30px, 4.4vw, 50px);
  font-weight: 400;
  line-height: 1.1;
  span {
    font-size: 0.7em;
    opacity: 0.7;
    margin-left: 6px;
  }
}
.hero-story {
  margin: 0 0 18px;
  font-size: 14px;
  line-height: 1.8;
  color: var(--muted);
}
.hero-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 18px;
  span {
    font-size: 12px;
    padding: 3px 11px;
    border-radius: 999px;
    border: 1px solid var(--line);
    background: var(--surface-2);
    color: var(--ink);
  }
}
.hero-status {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.status-badge {
  font-size: 12px;
  padding: 4px 12px;
  border-radius: 999px;
  background: var(--accent-soft);
  border: 1px solid var(--accent-line, var(--line));
  color: var(--color-primary);
}
.slot-progress {
  font-size: 12px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.hero-art-slot {
  position: absolute;
  right: 28px;
  top: 50%;
  transform: translateY(-50%);
  width: 150px;
  height: 150px;
  border-radius: 12px;
  overflow: hidden;
  z-index: 1;
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.22);
  :deep(.art-slot) {
    width: 100%;
    height: 100%;
  }
}

/* ---- 主体区块 ---- */
.board-main {
  max-width: 1140px;
  margin: 0 auto;
  padding: 0 20px;
}
.root-board-page.is-embedded {
  padding-bottom: 0;
  .board-main { max-width: none; padding: 0; }
  .board-section:first-child { margin-top: 0; }
}
.board-section {
  margin-top: 44px;
}
.section-head {
  margin-bottom: 18px;
  h2 {
    display: flex;
    align-items: center;
    gap: 10px;
    margin: 0 0 6px;
    font-family: var(--font-display);
    font-size: clamp(22px, 2.6vw, 28px);
    font-weight: 400;
  }
  p {
    margin: 0;
    font-size: 13px;
    line-height: 1.7;
    color: var(--muted);
  }
}
.sec-no {
  display: inline-grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--accent-soft);
  border: 1px solid var(--accent-line, var(--line));
  color: var(--color-primary);
  font-size: 16px;
}

/* ---- 版图骨架：1:1 线稿风格 ---- */
.map-frame {
  position: relative;
  width: 100%;
  max-width: 720px;
  margin-inline: auto;
  aspect-ratio: 1 / 1;
  border: 2px solid #222;
  border-radius: 14px;
  background: #fffdf8;
  overflow: hidden;
}
.map-base {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.map-base :deep(.art-slot) {
  border-radius: 0;
  opacity: 0.35;
}
.map-graph {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.map-path {
  stroke: #222;
  stroke-width: 1.6;
  opacity: 0.9;
  vector-effect: non-scaling-stroke;
}
.map-node-circle,
.map-node-slot,
.map-node-ruin {
  fill: #fff;
  stroke: #222;
  stroke-width: 1.6;
  vector-effect: non-scaling-stroke;
}
.map-node-slot,
.map-node-ruin {
  stroke-width: 1.4;
}
.suit-fox { color: #e08a3c; }
.suit-rabbit { color: #6aa84f; }
.suit-mouse { color: #7b8fb5; }

.map-legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  margin: 10px 2px 0;
  font-size: 12px;
  color: var(--muted);
  span {
    display: inline-flex;
    align-items: center;
    gap: 5px;
  }
  .dot {
    width: 9px;
    height: 9px;
    border-radius: 50%;
    background: currentColor;
    display: inline-block;
  }
}
.legend-note {
  margin-left: auto;
}
code {
  font-size: 0.92em;
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--surface-3, var(--surface-2));
  border: 1px solid var(--line);
}

/* ---- 派系 ---- */
.faction-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 14px;
}
.faction-card {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--line);
  border-radius: 14px;
  overflow: hidden;
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}
.faction-art {
  height: 150px;
  :deep(.art-slot) {
    width: 100%;
    height: 100%;
    border-radius: 0;
  }
  :deep(img) {
    object-fit: cover;
    object-position: center top;
  }
}
.faction-body {
  padding: 14px 16px 16px;
}
.faction-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.faction-icon {
  font-size: 26px;
}
.faction-title h3 {
  margin: 0;
  font-size: 17px;
}
.faction-en {
  margin: 2px 0 0;
  font-size: 11px;
  color: var(--muted);
}
.faction-summary {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.faction-score {
  margin: 0;
  font-size: 12px;
  color: var(--color-primary);
}

/* ---- 角色面板图鉴 ---- */
.panel-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
}
.panel-tabs {
  display: inline-flex;
  padding: 3px;
  gap: 3px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface-2);
  button {
    font: inherit;
    font-size: 12px;
    padding: 5px 14px;
    border: none;
    border-radius: 999px;
    background: transparent;
    color: var(--muted);
    cursor: pointer;
    transition: background 0.2s, color 0.2s;
    &.active {
      background: var(--accent-soft);
      color: var(--color-primary);
    }
    &:hover {
      color: var(--color-primary);
    }
  }
}
.panel-hint {
  font-size: 12px;
  color: var(--muted);
}
.panel-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 14px;
}
.panel-card {
  display: flex;
  flex-direction: column;
  padding: 0 0 12px;
  font: inherit;
  text-align: left;
  color: var(--ink);
  background: var(--surface-1);
  border: 1px solid var(--line);
  border-radius: 12px;
  overflow: hidden;
  cursor: pointer;
  box-shadow: var(--shadow-1);
  transition: transform 0.2s, border-color 0.2s;
  &:hover {
    transform: translateY(-2px);
    border-color: var(--accent-hover);
  }
  &:focus-visible {
    outline: 2px solid var(--color-primary);
    outline-offset: 2px;
  }
}
.panel-thumb {
  position: relative;
  display: block;
  width: 100%;
  aspect-ratio: 1100 / 853;
  overflow: hidden;
  background: var(--surface-2);
  img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }
}
.panel-page {
  position: absolute;
  right: 8px;
  bottom: 8px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10px;
  color: #fff;
  background: rgba(16, 22, 34, 0.78);
}
.panel-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px 2px;
  font-size: 14px;
}
.panel-side {
  flex: none;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 10px;
  color: var(--color-primary);
  background: var(--accent-soft);
  border: 1px solid var(--accent-line, var(--line));
}
.panel-en,
.panel-note {
  display: block;
  padding: 0 12px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--muted);
}
.panel-en {
  margin-top: 2px;
  opacity: 0.8;
}
.panel-trans-badge {
  display: inline-block;
  margin: 6px 12px 0;
  align-self: flex-start;
  font-size: 10px;
  padding: 2px 7px;
  border-radius: 999px;
  color: var(--color-primary);
  background: var(--accent-soft);
  border: 1px solid var(--accent-line, var(--line));
}
.panel-note {
  margin-top: 6px;
}

.panel-modal {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: grid;
  place-items: center;
  padding: 24px;
  background: rgba(12, 16, 24, 0.72);
  backdrop-filter: blur(3px);
}
.panel-modal-inner {
  position: relative;
  width: min(100%, 1000px);
  max-height: 90vh;
  overflow: auto;
  padding: 14px;
  border-radius: 14px;
  background: var(--surface-1);
  border: 1px solid var(--line);
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.35);
  img {
    display: block;
    width: 100%;
    height: auto;
    border-radius: 8px;
  }
}
.panel-modal-close {
  position: absolute;
  top: 20px;
  right: 20px;
  z-index: 1;
  width: 32px;
  height: 32px;
  font-size: 14px;
  color: #fff;
  background: rgba(16, 22, 34, 0.82);
  border: none;
  border-radius: 50%;
  cursor: pointer;
}
.panel-modal-caption {
  padding: 12px 4px 2px;
  strong {
    font-size: 15px;
  }
  span {
    font-size: 12px;
    color: var(--muted);
  }
  p {
    margin: 6px 0 0;
    font-size: 12px;
    line-height: 1.7;
    color: var(--muted);
  }
}
.caption-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  > div {
    display: flex;
    flex-direction: column;
    gap: 2px;
    min-width: 0;
  }
  span {
    margin-left: 0;
  }
}
.trans-toggle {
  flex: none;
  font: inherit;
  font-size: 12px;
  color: var(--color-primary);
  background: var(--accent-soft);
  border: 1px solid var(--accent-line, var(--line));
  border-radius: 999px;
  padding: 5px 12px;
  cursor: pointer;
  &:hover {
    border-color: var(--accent-hover);
  }
}

/* ---- 中文译文对照 ---- */
.trans-block {
  margin-top: 14px;
  padding: 14px 16px;
  border: 1px solid var(--accent-line, var(--line));
  border-radius: 12px;
  background: var(--surface-2);
}
.trans-intro {
  strong {
    font-size: 16px;
    color: var(--color-primary);
  }
  p {
    margin-top: 4px;
  }
}
.trans-traits {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 12px 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--surface-1);
}
.trans-trait {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
  line-height: 1.6;
}
.trans-en {
  color: var(--muted);
  font-family: Georgia, 'Times New Roman', serif;
}
.trans-arrow {
  color: var(--color-primary);
  flex: none;
}
.trans-zh {
  color: var(--ink);
  font-weight: 500;
}
.trans-section {
  margin-top: 12px;
  h4 {
    margin: 0 0 6px;
    font-size: 13px;
    color: var(--color-primary);
    padding-bottom: 4px;
    border-bottom: 1px dashed var(--line);
  }
}
.trans-line {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px 10px;
  padding: 3px 0;
  font-size: 12px;
  line-height: 1.6;
  .trans-en {
    flex: 1 1 45%;
  }
  .trans-zh {
    flex: 1 1 45%;
  }
}
.trans-footnote {
  margin-top: 10px !important;
  padding-top: 8px;
  border-top: 1px dashed var(--line);
}

/* ---- 官方素材资料库 ---- */
.library-tabs {
  flex-wrap: wrap;
  gap: 6px;
}
.library-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(132px, 1fr));
  gap: 12px;
  max-height: 720px;
  overflow-y: auto;
  padding: 4px 6px 4px 2px;
}
.library-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px;
  font: inherit;
  text-align: left;
  color: var(--ink);
  background: var(--surface-1);
  border: 1px solid var(--line);
  border-radius: 10px;
  cursor: pointer;
  transition: transform 0.2s, border-color 0.2s;
  &:hover {
    transform: translateY(-2px);
    border-color: var(--accent-hover);
  }
  &:focus-visible {
    outline: 2px solid var(--color-primary);
    outline-offset: 2px;
  }
  img {
    width: 100%;
    aspect-ratio: 5 / 7;
    object-fit: contain;
    display: block;
    background: var(--surface-2);
    border-radius: 6px;
  }
}
.library-label {
  font-size: 11px;
  line-height: 1.4;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---- 卡面图鉴 ---- */
.card-gallery {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 14px;
  margin-bottom: 22px;
}
.card-gallery-item {
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}
.card-gallery-btn {
  display: block;
  width: 100%;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  border-radius: 8px;
  overflow: hidden;
  img {
    display: block;
    width: 100%;
    aspect-ratio: 537 / 749;
    object-fit: cover;
    transition: transform 0.25s;
  }
  &:hover img {
    transform: scale(1.03);
  }
  &:focus-visible {
    outline: 2px solid var(--color-primary);
    outline-offset: 2px;
  }
}
.card-gallery-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 8px;
  font-size: 13px;
}
.card-cat {
  flex: none;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 10px;
  color: var(--color-primary);
  background: var(--accent-soft);
  border: 1px solid var(--accent-line, var(--line));
}
.card-gallery-en {
  margin: 2px 0 6px;
  font-size: 10px;
  color: var(--muted);
  opacity: 0.8;
}
.card-gallery-text {
  margin: 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--muted);
}

/* ---- 卡牌 / 棋子 ---- */
.asset-columns {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}
.asset-title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 600;
}
.card-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  :deep(.art-slot) {
    aspect-ratio: 5 / 7;
    width: 100%;
  }
}
.piece-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  :deep(.art-slot) {
    aspect-ratio: 1;
    width: 100%;
  }
}

/* ---- 规则精要 ---- */
.digest-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 14px;
}
.digest-card {
  padding: 18px 20px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface-1);
  h3 {
    display: flex;
    align-items: center;
    gap: 9px;
    margin: 0 0 12px;
    font-size: 16px;
  }
}
.digest-no {
  display: inline-grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 6px;
  background: var(--accent-soft);
  color: var(--color-primary);
  font-size: 12px;
}
.digest-para {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--muted);
}
.digest-list {
  margin: 0;
  padding-left: 18px;
  li {
    margin-bottom: 6px;
    font-size: 13px;
    line-height: 1.7;
    color: var(--muted);
  }
}

/* ---- 新手上路 ---- */
.starter-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 14px;
}
.starter-card {
  padding: 18px 20px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface-1);
  h3 {
    display: flex;
    align-items: center;
    gap: 9px;
    margin: 0 0 14px;
    font-size: 16px;
  }
}
.mini-no {
  display: inline-grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 6px;
  background: var(--accent-soft);
  color: var(--color-primary);
  font-size: 12px;
}
.setup-card {
  grid-column: span 1;
}
.setup-steps {
  margin: 0;
  padding-left: 20px;
  li {
    margin-bottom: 8px;
    font-size: 13px;
    line-height: 1.7;
    color: var(--muted);
    &::marker {
      color: var(--color-primary);
      font-weight: 600;
    }
    &:last-child {
      margin-bottom: 0;
    }
  }
}
.player-setups {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.player-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding-bottom: 10px;
  border-bottom: 1px dashed var(--line);
  &:last-child {
    padding-bottom: 0;
    border-bottom: none;
  }
}
.player-count {
  flex: none;
  min-width: 44px;
  text-align: center;
  font-family: var(--font-display);
  font-size: 16px;
  color: var(--color-primary);
  padding: 2px 8px;
  border-radius: 8px;
  background: var(--accent-soft);
}
.player-factions {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 600;
}
.player-tip {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--muted);
}
.starter-note {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--muted);
}
.craft-table {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}
.craft-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  font-size: 12px;
  color: var(--muted);
  strong {
    color: var(--ink);
  }
}
.craft-arrow {
  color: var(--color-primary);
}
.winter-list {
  margin: 0;
  padding-left: 18px;
  li {
    margin-bottom: 6px;
    font-size: 12px;
    line-height: 1.7;
    color: var(--muted);
  }
}

/* ---- 素材接入说明 ---- */
.handoff-steps {
  padding: 16px 20px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-2);
  ol {
    margin: 0;
    padding-left: 20px;
    li {
      margin-bottom: 8px;
      font-size: 13px;
      line-height: 1.8;
      color: var(--muted);
      &:last-child {
        margin-bottom: 0;
      }
    }
  }
}
.slot-table-wrap {
  margin-top: 14px;
  overflow-x: auto;
  border: 1px solid var(--line);
  border-radius: 12px;
}
.slot-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  th,
  td {
    padding: 9px 12px;
    text-align: left;
    border-bottom: 1px solid var(--line);
    white-space: nowrap;
  }
  th {
    background: var(--surface-3, var(--surface-2));
    color: var(--muted);
    font-weight: 600;
  }
  tr:last-child td {
    border-bottom: none;
  }
}
.slot-state {
  display: inline-block;
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
  &.todo {
    color: var(--muted);
    border: 1px dashed var(--muted);
  }
  &.ok {
    color: var(--color-primary);
    background: var(--accent-soft);
    border: 1px solid var(--accent-line, var(--line));
  }
}

.board-footer {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  max-width: 1140px;
  margin: 48px auto 0;
  padding: 18px 20px 0;
  border-top: 1px solid var(--line);
  font-size: 12px;
  color: var(--muted);
}
.footer-note {
  opacity: 0.8;
}

.card-hover-tip {
  position: fixed; z-index: 3000; width: 232px; padding: 10px 12px; pointer-events: none;
  border: 1px solid var(--line); border-radius: 8px;
  background: var(--surface-1); color: var(--ink); box-shadow: var(--shadow-1);
  .cht-name { display: block; margin-bottom: 6px; font-size: 14px; }
  .cht-row { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; line-height: 1.8;
    span { color: var(--muted); }
    b { font-weight: 600; }
  }
  .cht-effect { margin: 6px 0 0; padding-top: 6px; border-top: 1px dashed var(--line); font-size: 12px; line-height: 1.6; }
}

@media (max-width: 820px) {
  .asset-columns {
    grid-template-columns: 1fr;
  }
  .hero-art-slot {
    display: none;
  }
  .legend-note {
    margin-left: 0;
  }
}
</style>
