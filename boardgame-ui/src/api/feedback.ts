/**
 * 用户意见反馈数据层：数据源是后端 boardgame_online.dicego_feedback。
 *
 * 提交人身份与「我的意见」由后端取登录态；管理员列表/处理接口限超管。
 * 此前意见只存 localStorage，管理员与其他设备完全隔离，现已落库。
 */
import { request } from '@/utils/request'

export interface FeedbackVo {
  id: number
  userId: number
  userName: string
  nickName: string | null
  content: string
  /** 0 待查看 1 已查看 */
  status: 0 | 1
  createTime: string | null
  /** 管理员查看时间，未查看为 null */
  updateTime: string | null
}

/** 提交意见（需登录，提交人由后端取登录态） */
export function submitFeedback(content: string): Promise<void> {
  return request.post('/api/dicego/feedback', { content })
}

/** 我提交过的意见（含处理状态） */
export function listMyFeedback(): Promise<FeedbackVo[]> {
  return request.get('/api/dicego/feedback/mine')
}

/** 全部用户意见（仅超管），status 可传 0/1 过滤 */
export function listAllFeedback(status?: 0 | 1): Promise<FeedbackVo[]> {
  return request.get('/api/dicego/feedback/admin/list', {
    params: status === undefined ? {} : { status },
  })
}

/** 标记单条意见为已查看（仅超管） */
export function handleFeedback(id: number): Promise<void> {
  return request.put(`/api/dicego/feedback/admin/${id}/handle`)
}

/** 一键处理全部待查看意见（仅超管） */
export function handleAllFeedback(): Promise<void> {
  return request.put('/api/dicego/feedback/admin/handle-all')
}
