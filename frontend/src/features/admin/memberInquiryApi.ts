import { apiClient } from '@/shared/api'
import type { InquiryCategory, InquiryStatus } from './inquiryApi'

export type InquiryInput = {
  category: InquiryCategory
  title: string
  content: string
  requestId?: string
}
export type InquirySummary = {
  id: number
  category: InquiryCategory
  title: string
  status: InquiryStatus
  createdAt: string
  answeredAt: string | null
}
export type MemberInquiry = InquirySummary & { content: string; answer: string | null }

export const memberInquiryApi = {
  async list(before?: number): Promise<{ items: InquirySummary[]; hasMore: boolean }> {
    const { data } = await apiClient.get('/inquiries/me', { params: { before, size: 20 } })
    return data
  },
  async detail(id: number): Promise<MemberInquiry> {
    const { data } = await apiClient.get(`/inquiries/${id}`)
    return data
  },
  async create(input: InquiryInput): Promise<MemberInquiry> {
    const { data } = await apiClient.post('/inquiries', input)
    return data
  },
}

export type MemberInquiryApi = typeof memberInquiryApi
