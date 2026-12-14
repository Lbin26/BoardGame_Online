<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'

import { remixGame, type RemixResponse } from '@/api/design'
import { saveDraft } from '@/api/designer'
import { serializeDraftContent } from './draftContent'

const emit = defineEmits<{
  'send-to-workbench': [draft: RemixResponse]
  'draft-saved': []
}>()

const keywordsText = ref('')
const gameKey = ref('')
const busy = ref(false)
const saving = ref(false)
const result = ref<RemixResponse | null>(null)

function errMsg(e: unknown): string {
  const resp = (e as { response?: { data?: { error?: string } } })?.response
  return resp?.data?.error ?? (e as Error).message
}

async function doRemix() {
  const keywords = keywordsText.value.split(/[\s,，、]+/).map(s => s.trim()).filter(Boolean)
  if (keywords.length === 0) {
    ElMessage.warning('先输入几个关键词')
    return
  }
  busy.value = true
  try {
    result.value = await remixGame(keywords, gameKey.value.trim() || undefined)
  } catch (e) {
    ElMessage.error(errMsg(e))
  } finally {
    busy.value = false
  }
}

function copyDraft() {
  if (!result.value) return
  navigator.clipboard.writeText(result.value.text)
    .then(() => ElMessage.success('草案已复制'))
    .catch(() => ElMessage.error('复制失败'))
}

function sendToWorkbench() {
  if (!result.value) return
  emit('send-to-workbench', result.value)
  ElMessage.success('草案已送入模拟工作台')
}

/** 一键存云端草稿：草案正文进 gameText、同源 sim 配置进 configText 信封，免手动复制 */
async function saveAsDraft() {
  if (!result.value || saving.value) return
  const d = result.value
  const keywords = keywordsText.value.split(/[\s,，、]+/).map((s) => s.trim()).filter(Boolean)
  const name = gameKey.value.trim() || `重组草案 · ${keywords.slice(0, 3).join(' ') || '未命名'}`
  saving.value = true
  try {
    await saveDraft({
      name,
      gameText: d.text,
      configText: serializeDraftContent({
        board: [],
        workbench: {
          simConfig: d.configText,
          sourceLabel: `关键词重组：${d.templateLabel} · ${d.templateName}`,
        },
      }),
    })
    emit('draft-saved')
    ElMessage.success(`草案已存为草稿「${name}」`)
  } catch (e) {
    ElMessage.error((e as Error).message || '存草稿失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="remix-panel">
    <p class="hint">输入玩家想要的感觉，拼装器从机制库检索零件并选一套数值模板，产出草案骨架。</p>
    <div class="input-row">
      <el-input
        v-model="keywordsText"
        placeholder="例如：背叛 竞速 有限信息"
        clearable
        @keyup.enter="doRemix"
      />
      <el-input v-model="gameKey" placeholder="key（可选，camelCase）" class="key-input" clearable />
      <el-button type="primary" :loading="busy" @click="doRemix">生成草案</el-button>
    </div>

    <template v-if="result">
      <div class="result-head">
        <span>命中机制：</span>
        <el-tag v-for="m in result.matched" :key="m.key" size="small" class="tag">
          {{ m.name }}（{{ m.via.join('、') }}）
        </el-tag>
      </div>
      <div class="template-head">
        <el-tag type="success" size="small">数值模板：{{ result.templateLabel }} · {{ result.templateName }}</el-tag>
      </div>
      <el-alert
        v-for="(w, i) in result.warnings"
        :key="i"
        :title="w"
        type="warning"
        :closable="false"
        show-icon
        class="warn"
      />
      <div class="draft-head">
        <span>game.yaml 草案</span>
        <div>
          <el-button size="small" @click="copyDraft">复制</el-button>
          <el-button size="small" type="primary" :loading="saving" @click="saveAsDraft">存草稿</el-button>
          <el-button size="small" @click="sendToWorkbench">去模拟</el-button>
        </div>
      </div>
      <pre class="draft">{{ result.text }}</pre>
    </template>
  </div>
</template>

<style scoped>
.remix-panel { padding: 8px 0; }
.hint { color: var(--muted); font-size: 13px; margin: 0 0 14px; }
.input-row { display: flex; gap: 10px; margin-bottom: 16px; }
.key-input { max-width: 220px; }
.result-head, .template-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; font-size: 13px; }
.tag { margin-right: 4px; }
.warn { margin-bottom: 8px; }
.draft-head { display: flex; align-items: center; justify-content: space-between; margin: 14px 0 8px; font-weight: 600; font-size: 14px; }
.draft {
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 14px;
  font-size: 12px;
  line-height: 1.6;
  max-height: 480px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
