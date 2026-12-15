import type { ChargePackage } from './shopApi'
import { shopApi } from './shopApi'

export const testWidgetKey = import.meta.env.VITE_TOSS_TEST_CLIENT_KEY?.trim() ?? ''
export const canOpenTestCheckout = testWidgetKey.startsWith('test_gck_')

export class ChargePackageChanged extends Error {}

export async function prepareTestCheckout(item: ChargePackage, signal: AbortSignal) {
  const order = await shopApi.createOrder(item.id, signal)
  signal.throwIfAborted()
  if (order.amount !== item.price || order.currencyAmount !== item.currencyAmount) {
    throw new ChargePackageChanged('충전 상품이 바뀌었어요. 다시 선택해 주세요.')
  }
  return order
}
