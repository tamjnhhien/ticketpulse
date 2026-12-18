import { useEffect, useRef, useState } from 'react'
import { api, ApiError, ticketPdfUrl, type Order } from '../api'
import { formatCountdown, formatPrice, shortId } from '../format'

const POLL_INTERVAL_MS = 1000
const POLL_MAX_ATTEMPTS = 15
const EXPIRED_REFRESH_MS = 5000

interface Props {
  order: Order
  eventName: string
  now: number
  onChange: (order: Order) => void
  onStockChanged: () => void
  onDismiss: () => void
}

export function OrderCard({ order, eventName, now, onChange, onStockChanged, onDismiss }: Props) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [pollAttempt, setPollAttempt] = useState(0)
  const [pollGaveUp, setPollGaveUp] = useState(false)
  const latest = useRef(onChange)
  latest.current = onChange

  const remaining = Date.parse(order.reservedUntil) - now
  const holdLapsed = order.status === 'PENDING' && remaining <= 0
  const waitingForTickets = order.status === 'PAID' && order.tickets.length === 0

  // After SUCCESS: poll until ticket-worker has issued the tickets, at most 15 times.
  useEffect(() => {
    if (pollAttempt === 0) return
    let cancelled = false
    const timer = setTimeout(async () => {
      try {
        const fresh = await api.getOrder(order.id)
        if (cancelled) return
        latest.current(fresh)
        if (fresh.tickets.length > 0) {
          setPollAttempt(0)
        } else if (pollAttempt >= POLL_MAX_ATTEMPTS) {
          setPollAttempt(0)
          setPollGaveUp(true)
        } else {
          setPollAttempt(pollAttempt + 1)
        }
      } catch (err) {
        if (cancelled) return
        setPollAttempt(0)
        setError(err instanceof ApiError ? err.message : 'Could not refresh order')
      }
    }, POLL_INTERVAL_MS)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [pollAttempt, order.id])

  // A lapsed hold stays PENDING until the server's sweeper runs (≤30s); watch for the change.
  useEffect(() => {
    if (!holdLapsed) return
    const id = setInterval(async () => {
      try {
        const fresh = await api.getOrder(order.id)
        if (fresh.status !== 'PENDING') {
          latest.current(fresh)
          onStockChanged()
        }
      } catch {
        // transient; next tick retries
      }
    }, EXPIRED_REFRESH_MS)
    return () => clearInterval(id)
  }, [holdLapsed, order.id, onStockChanged])

  async function pay(result: 'SUCCESS' | 'FAILED') {
    setBusy(true)
    setError(null)
    try {
      await api.simulatePayment(order.id, result)
      onChange(await api.getOrder(order.id))
      if (result === 'SUCCESS') {
        setPollGaveUp(false)
        setPollAttempt(1)
      } else {
        onStockChanged()
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment call failed')
      // A 409 means the server moved the order on (e.g. expired); show its real state.
      api.getOrder(order.id).then(onChange, () => undefined)
      onStockChanged()
    } finally {
      setBusy(false)
    }
  }

  function checkAgain() {
    setPollGaveUp(false)
    setPollAttempt(1)
  }

  return (
    <li className="order-card">
      <div className="order-head">
        <div>
          <div className="order-title">{eventName}</div>
          <div className="order-meta">
            <code title={order.id}>#{shortId(order.id)}</code> · {order.quantity} ticket{order.quantity > 1 ? 's' : ''} ·{' '}
            {formatPrice(order.totalCents)} · {order.userEmail}
          </div>
        </div>
        <div className="order-status">
          <span className={`badge badge-${order.status.toLowerCase()}`}>{order.status}</span>
          {order.status !== 'PENDING' && (
            <button type="button" className="link-btn" onClick={onDismiss} aria-label="Remove from list">
              ×
            </button>
          )}
        </div>
      </div>

      {order.status === 'PENDING' && (
        <div className="order-body">
          <p className={`countdown${remaining < 60_000 ? ' countdown-urgent' : ''}`}>
            {holdLapsed ? (
              'Hold expired, releasing seats…'
            ) : (
              <>
                Seats held for <strong>{formatCountdown(remaining)}</strong>
              </>
            )}
          </p>
          <div className="actions">
            <button type="button" className="btn btn-success" onClick={() => pay('SUCCESS')} disabled={busy || holdLapsed}>
              Simulate Payment SUCCESS
            </button>
            <button type="button" className="btn btn-danger" onClick={() => pay('FAILED')} disabled={busy || holdLapsed}>
              Simulate Payment FAILED
            </button>
          </div>
        </div>
      )}

      {waitingForTickets && (
        <div className="order-body">
          {pollAttempt > 0 && (
            <p className="muted">
              <span className="spinner" aria-hidden="true" /> Issuing tickets… ({pollAttempt}/{POLL_MAX_ATTEMPTS})
            </p>
          )}
          {pollGaveUp && (
            <p className="muted">
              Tickets are taking longer than usual.{' '}
              <button type="button" className="link-btn" onClick={checkAgain}>
                Check again
              </button>
            </p>
          )}
          {pollAttempt === 0 && !pollGaveUp && (
            <button type="button" className="link-btn" onClick={checkAgain}>
              Check for tickets
            </button>
          )}
        </div>
      )}

      {order.tickets.length > 0 && (
        <ul className="ticket-list">
          {order.tickets.map((t) => (
            <li key={t.id}>
              <code className="ticket-code">{t.ticketCode}</code>
              <a className="btn btn-ghost btn-sm" href={ticketPdfUrl(t.ticketCode)} target="_blank" rel="noopener">
                View / Download PDF
              </a>
            </li>
          ))}
        </ul>
      )}

      {order.status === 'FAILED' && <p className="muted order-body">Payment failed, seats were released.</p>}
      {order.status === 'EXPIRED' && <p className="muted order-body">Reservation expired, seats were released.</p>}
      {error && <p className="alert alert-error">{error}</p>}
    </li>
  )
}
