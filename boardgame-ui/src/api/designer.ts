/**
 * 桌游设计工作台数据层：草稿、作品投稿、管理后台作品审核。
 *
 * 所有登录用户均可设计（无身份门槛）。后端统一前缀 /api/dicego/designer，
 * 返回 R<T> 信封由 request 拦截器自动解包，这里直接拿到 data。
 * user_id 一律由后端取登录态；仅作品审核接口限超管。
 */
import { request } from '@/utils/request'

/** 投稿/审核状态 */
export type WorkStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

/** 草稿列表项（列表不含全文） */
export interface DesignerDraftVo {
  id: number
  name: string
  updateTime: string | null
}

/** 草稿详情（含全文） */
export interface DesignerDraftDetail {
  id: number
  userId: number
  name: string
  gameText: string | null
  configText: string | null
  createTime: string | null
  updateTime: string | null
}

/** 作品投稿列表项 */
export interface DesignerSubmissionVo {
  id: number
  userId: number
  workName: string
  description: string | null
  /** 作品附件原始文件名（pdf/md/doc/docx/txt） */
  fileName: string | null
  /** 作品附件下载地址 */
  fileUrl: string | null
  /** 作品海报 sys_oss.id */
  posterOssId: number | null
  /** 作品海报原始文件名 */
  posterName: string | null
  /** 作品海报直显地址（无需 token，供 img 加载） */
  posterUrl: string | null
  status: WorkStatus
  reviewNote: string | null
  createTime: string | null
  reviewTime: string | null
}

/** 审核日志项 */
export interface DesignerAuditVo {
  id: number
  /** IDENTITY 身份申请 / WORK 作品投稿 */
  bizType: 'IDENTITY' | 'WORK' | string
  bizId: number
  targetName: string
  userId: number
  /** APPROVE/REJECT */
  action: 'APPROVE' | 'REJECT' | string
  note: string | null
  createTime: string | null
}

/** 草稿新建/更新入参（id 为空即新建） */
export interface DesignerDraftBody {
  id?: number | null
  name: string
  gameText?: string | null
  configText?: string | null
}

/** 作品投稿入参 */
export interface DesignerSubmissionBody {
  workName: string
  description?: string | null
  gameText?: string | null
  /** 附件 sys_oss.id（先调 uploadWorkFile 得到） */
  fileOssId?: number | null
  fileName?: string | null
  /** 海报 sys_oss.id（先调 uploadPoster 得到） */
  posterOssId?: number | null
  posterName?: string | null
}

/** 附件上传返回体 */
export interface WorkFileVo {
  ossId: number
  url: string
  fileName: string
}

/** 审核入参 */
export interface DesignerReviewBody {
  approve: boolean
  note?: string | null
}

/* ============ 作品投稿（所有登录用户） ============ */

/** 上传作品附件，返回 ossId（投稿时写入 fileOssId） */
export function uploadWorkFile(file: File): Promise<WorkFileVo> {
  const formData = new FormData()
  formData.append('file', file)
  return request.post('/api/designer-file/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 30000,
  })
}

/** 上传作品海报（图片），返回 ossId（投稿时写入 posterOssId） */
export function uploadPoster(file: File): Promise<WorkFileVo> {
  const formData = new FormData()
  formData.append('file', file)
  return request.post('/api/designer-file/poster/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 30000,
  })
}

/** 投稿作品 */
export function submitWork(body: DesignerSubmissionBody): Promise<void> {
  return request.post('/api/dicego/designer/work', body)
}

/** 我的投稿列表 */
export function listMyWorks(): Promise<DesignerSubmissionVo[]> {
  return request.get('/api/dicego/designer/works')
}

/* ============ 草稿（所有登录用户） ============ */

/** 我的草稿列表 */
export function listDrafts(): Promise<DesignerDraftVo[]> {
  return request.get('/api/dicego/designer/drafts')
}

/** 草稿详情（含全文） */
export function getDraft(id: number): Promise<DesignerDraftDetail> {
  return request.get(`/api/dicego/designer/draft/${id}`)
}

/** 新建 / 更新草稿，返回草稿 id */
export function saveDraft(body: DesignerDraftBody): Promise<number> {
  return request.post('/api/dicego/designer/draft', body)
}

/** 删除草稿 */
export function deleteDraft(id: number): Promise<void> {
  return request.delete(`/api/dicego/designer/draft/${id}`)
}

/* ============ 管理后台：作品审核（超管） ============ */

/** 全部作品投稿，可按 status 过滤 */
export function listAllWorks(status?: string): Promise<DesignerSubmissionVo[]> {
  return request.get('/api/dicego/designer/admin/works', { params: status ? { status } : {} })
}

/** 审核作品投稿 */
export function reviewDesignerWork(id: number, body: DesignerReviewBody): Promise<void> {
  return request.put(`/api/dicego/designer/admin/work/${id}/review`, body)
}

/** 审核日志，可按 bizType 过滤 */
export function listAudits(bizType?: string): Promise<DesignerAuditVo[]> {
  return request.get('/api/dicego/designer/admin/audits', { params: bizType ? { bizType } : {} })
}
