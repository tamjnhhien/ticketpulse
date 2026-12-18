const money = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' })
const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })

export const formatPrice = (cents: number) => money.format(cents / 100)
export const formatDateTime = (iso: string) => dateTime.format(new Date(iso))

/** mm:ss for a positive duration, 00:00 once it has elapsed. */
export function formatCountdown(ms: number): string {
  const total = Math.max(0, Math.ceil(ms / 1000))
  const m = Math.floor(total / 60)
  const s = total % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

export const shortId = (id: string) => id.slice(0, 8)
