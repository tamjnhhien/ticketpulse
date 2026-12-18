// Typed client for order-service (/api/v1/...) and ticket-worker (/api/v1/tickets/...),
// both reached through the same origin via the Nginx (or Vite dev) proxy.

export interface TicketEvent {
  id: string
  name: string
  venue: string
  eventDate: string
  totalTickets: number
  availableTickets: number
  priceCents: number
}

export type OrderStatus = 'PENDING' | 'PAID' | 'EXPIRED' | 'CANCELLED' | 'FAILED'

export interface Ticket {
  id: string
  ticketCode: string
  pdfObjectKey: string | null
  status: 'ISSUED' | 'REVOKED'
  createdAt: string
}

export interface Order {
  id: string
  eventId: string
  userEmail: string
  quantity: number
  totalCents: number
  status: OrderStatus
  reservedUntil: string
  createdAt: string
  updatedAt: string
  tickets: Ticket[]
}

export interface PaymentResult {
  orderId: string
  status: OrderStatus
  duplicate: boolean
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message)
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  let res: Response
  try {
    res = await fetch(path, {
      ...init,
      headers: { 'Content-Type': 'application/json', ...init.headers },
    })
  } catch {
    throw new ApiError(0, 'Network error, is the backend running?')
  }
  const text = await res.text()
  let body: unknown
  try {
    body = text ? JSON.parse(text) : undefined
  } catch {
    body = undefined // e.g. an HTML error page from the proxy
  }
  if (!res.ok) {
    const problem = body as { detail?: string; title?: string } | undefined
    throw new ApiError(res.status, problem?.detail ?? problem?.title ?? `Request failed (HTTP ${res.status})`)
  }
  return body as T
}

export const api = {
  listEvents: () => request<TicketEvent[]>('/api/v1/events'),

  createOrder: (input: { eventId: string; userEmail: string; quantity: number }, idempotencyKey: string) =>
    request<Order>('/api/v1/orders', {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify(input),
    }),

  getOrder: (id: string) => request<Order>(`/api/v1/orders/${encodeURIComponent(id)}`),

  simulatePayment: (orderId: string, paymentStatus: 'SUCCESS' | 'FAILED') =>
    request<PaymentResult>('/api/v1/webhooks/payment', {
      method: 'POST',
      body: JSON.stringify({ orderId, paymentStatus, providerTxId: `sim-${newId()}` }),
    }),
}

export const ticketPdfUrl = (ticketCode: string) => `/api/v1/tickets/${encodeURIComponent(ticketCode)}/pdf`

/** crypto.randomUUID exists only in secure contexts (https or localhost); fall back when opened over a LAN IP. */
export function newId(): string {
  if (typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  const b = crypto.getRandomValues(new Uint8Array(16))
  b[6] = (b[6] & 0x0f) | 0x40
  b[8] = (b[8] & 0x3f) | 0x80
  const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('')
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`
}
