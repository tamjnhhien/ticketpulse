import { useState, type FormEvent } from 'react'
import { api, ApiError, newId, type Order, type TicketEvent } from '../api'
import { formatPrice } from '../format'

interface Props {
  events: TicketEvent[]
  selectedId: string
  onSelect: (id: string) => void
  onReserved: (order: Order) => void
}

export function ReserveForm({ events, selectedId, onSelect, onReserved }: Props) {
  const [email, setEmail] = useState('')
  const [quantity, setQuantity] = useState(1)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const event = events.find((e) => e.id === selectedId)
  const maxQty = Math.min(10, event?.availableTickets ?? 10)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!event) return
    setSubmitting(true)
    setError(null)
    try {
      // A fresh key per click: retries of this same request would reuse it, a new click won't.
      const order = await api.createOrder({ eventId: event.id, userEmail: email.trim(), quantity }, newId())
      onReserved(order)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Reservation failed')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="panel" aria-labelledby="reserve-title">
      <header className="panel-head">
        <h2 id="reserve-title">Reserve</h2>
      </header>
      <form className="form" onSubmit={submit}>
        <label className="field">
          <span>Event</span>
          <select value={selectedId} onChange={(e) => onSelect(e.target.value)} required>
            <option value="" disabled>
              Choose an event
            </option>
            {events.map((e) => (
              <option key={e.id} value={e.id} disabled={e.availableTickets === 0}>
                {e.name} {e.availableTickets === 0 ? '(sold out)' : `(${e.availableTickets} left)`}
              </option>
            ))}
          </select>
        </label>

        <label className="field">
          <span>Email</span>
          <input
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="you@example.com"
            autoComplete="email"
            required
          />
        </label>

        <label className="field">
          <span>Quantity</span>
          <input
            type="number"
            min={1}
            max={10}
            value={quantity}
            onChange={(e) => setQuantity(Number(e.target.value))}
            required
          />
          <small className="muted">1–10 tickets per order</small>
        </label>

        {event && (
          <p className="total">
            Total <strong>{formatPrice(event.priceCents * quantity)}</strong>
            {quantity > maxQty && <span className="warn"> · only {event.availableTickets} left</span>}
          </p>
        )}
        {error && <p className="alert alert-error">{error}</p>}

        <button type="submit" className="btn btn-primary" disabled={!event || submitting}>
          {submitting ? 'Reserving…' : 'Reserve Tickets'}
        </button>
      </form>
    </section>
  )
}
