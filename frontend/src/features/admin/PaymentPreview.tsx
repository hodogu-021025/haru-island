import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { AdminPage } from './AdminPage'
import { AdminPayments } from './AdminPayments'
import type { AdminMemberDetail } from './api'
import type { AdminPayment, LedgerEntry, PaymentApi } from './paymentApi'

type Mode = 'sample' | 'empty' | 'error'

const createdAt = '2026-12-09T04:30:00Z'
const members: AdminMemberDetail[] = [
  {
    id: 102,
    nickname: '구름섬',
    role: 'USER',
    status: 'ACTIVE',
    suspendedUntil: null,
    createdAt,
    withdrawnAt: null,
    warningCount: null,
    islandCount: 1,
  },
  {
    id: 101,
    nickname: '바다섬',
    role: 'USER',
    status: 'ACTIVE',
    suspendedUntil: null,
    createdAt,
    withdrawnAt: null,
    warningCount: null,
    islandCount: 1,
  },
]

/** 미리보기 데이터는 개발 라우트에서만 쓰고, 서버에 결제나 재화 변경 요청을 보내지 않는다. */
function createPreviewApi(mode: Mode): PaymentApi {
  const payments: AdminPayment[] =
    mode === 'empty'
      ? []
      : [
          {
            id: 5,
            userId: 103,
            nickname: null,
            packageName: '재화 100개',
            amount: 1000,
            currencyAmount: 100,
            orderId: 'demo-order-005',
            status: 'CANCEL_REQUIRED',
            approvedAt: createdAt,
            canceledAt: null,
            createdAt,
          },
          {
            id: 4,
            userId: 102,
            nickname: '구름섬',
            packageName: '재화 100개',
            amount: 1000,
            currencyAmount: 100,
            orderId: 'demo-order-004',
            status: 'REFUNDING',
            approvedAt: createdAt,
            canceledAt: null,
            createdAt,
          },
          {
            id: 3,
            userId: 101,
            nickname: '바다섬',
            packageName: '재화 500개',
            amount: 5000,
            currencyAmount: 500,
            orderId: 'demo-order-003',
            status: 'DONE',
            approvedAt: createdAt,
            canceledAt: null,
            createdAt,
          },
          {
            id: 2,
            userId: 101,
            nickname: '바다섬',
            packageName: '재화 100개',
            amount: 1000,
            currencyAmount: 100,
            orderId: 'demo-order-002',
            status: 'FAILED',
            approvedAt: null,
            canceledAt: null,
            createdAt,
          },
          {
            id: 1,
            userId: 102,
            nickname: '구름섬',
            packageName: '재화 100개',
            amount: 1000,
            currencyAmount: 100,
            orderId: 'demo-order-001',
            status: 'READY',
            approvedAt: null,
            canceledAt: null,
            createdAt,
          },
        ]
  const balances = new Map([
    [101, 500],
    [102, 120],
  ])
  const entries = new Map<number, LedgerEntry[]>([
    [
      101,
      [
        {
          id: 1,
          amount: 500,
          reason: 'CHARGE',
          paymentId: 3,
          itemId: null,
          adminActionId: null,
          createdAt,
        },
      ],
    ],
    [102, []],
  ])
  let nextEntry = 2

  function addEntry(
    userId: number,
    amount: number,
    reason: LedgerEntry['reason'],
    paymentId: number | null,
    adminActionId: number | null,
  ) {
    const balance = (balances.get(userId) ?? 0) + amount
    balances.set(userId, balance)
    entries.set(userId, [
      { id: nextEntry++, amount, reason, paymentId, itemId: null, adminActionId, createdAt },
      ...(entries.get(userId) ?? []),
    ])
    return balance
  }

  return {
    async payments({ status, userId }, before) {
      if (mode === 'error') throw new Error('Preview: payment list unavailable')
      const matches = payments.filter(
        (payment) =>
          (status ? payment.status === status : payment.status !== 'READY') &&
          (userId === undefined || payment.userId === userId) &&
          (before === undefined || payment.id < before),
      )
      return {
        items: matches.slice(0, 2).map((payment) => ({ ...payment })),
        hasMore: matches.length > 2,
      }
    },
    async members({ query }) {
      if (mode === 'error') throw new Error('Preview: member list unavailable')
      const items =
        mode === 'empty'
          ? []
          : members.filter(
              (member) => !query || String(member.id) === query || member.nickname.includes(query),
            )
      return { items, hasMore: false }
    },
    async member(id) {
      const member = mode === 'sample' && members.find((item) => item.id === id)
      if (!member) throw new Error('Preview: no member')
      return member
    },
    async wallet(userId) {
      if (mode !== 'sample' || !balances.has(userId)) throw new Error('Preview: no wallet')
      return {
        userId,
        balance: balances.get(userId) ?? 0,
        entries: entries.get(userId) ?? [],
        hasMore: false,
      }
    },
    async refund(id) {
      const payment = payments.find((item) => item.id === id)
      if (!payment || (payment.status !== 'DONE' && payment.status !== 'REFUNDING')) {
        throw new Error('Preview: refund unavailable')
      }
      if (payment.status === 'DONE') {
        if ((balances.get(payment.userId) ?? 0) < payment.currencyAmount) {
          throw new Error('Preview: insufficient balance')
        }
        addEntry(payment.userId, -payment.currencyAmount, 'REFUND', id, null)
      }
      payment.status = 'CANCELED'
      payment.canceledAt = createdAt
      return { paymentId: id, status: payment.status }
    },
    async adjust(userId, { kind, amount }) {
      const current = balances.get(userId)
      if (current === undefined || (kind === 'revoke' && amount > current)) {
        throw new Error('Preview: adjustment unavailable')
      }
      const balance =
        kind === 'grant'
          ? addEntry(userId, amount, 'ADMIN_GRANT', null, nextEntry)
          : addEntry(userId, -amount, 'ADMIN_REVOKE', null, nextEntry)
      return { userId, balance }
    },
  }
}

export function PaymentPreview({ mode }: { mode: Mode }) {
  const [params] = useSearchParams()
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: { queries: { retry: false } },
      }),
  )
  const [api] = useState(() => createPreviewApi(mode))

  function previewTarget(value: Mode | 'live') {
    const next = new URLSearchParams(params)
    next.set('preview', value)
    next.delete('paymentMember')
    return `?${next}`
  }

  return (
    <QueryClientProvider client={client}>
      <aside style={{ padding: '0.6rem 1rem', background: '#fff8e1', color: '#2a3444' }}>
        결제·재화 미리보기 (샘플 데이터) ·{' '}
        <Link to={previewTarget('sample')} aria-current={mode === 'sample' ? 'page' : undefined}>
          기본
        </Link>
        {' · '}
        <Link to={previewTarget('empty')} aria-current={mode === 'empty' ? 'page' : undefined}>
          빈 목록
        </Link>
        {' · '}
        <Link to={previewTarget('error')} aria-current={mode === 'error' ? 'page' : undefined}>
          불러오기 오류
        </Link>
        {' · '}
        <Link to={previewTarget('live')}>실제 API 연결</Link>
      </aside>
      <AdminPage skipAuthCheck paymentsPreview={<AdminPayments api={api} />} />
    </QueryClientProvider>
  )
}
