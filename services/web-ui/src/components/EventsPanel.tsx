import type { TicketEvent } from '../api'
import { formatDateTime, formatPrice } from '../format'

interface Props {
  events: TicketEvent[]
  loading: boolean
  error: string | null
  selectedId: string
  onSelect: (id: string) => void
  onRefresh: () => void
}

export function EventsPanel({ events, loading, error, selectedId, onSelect, onRefresh }: Props) {
  return (
    <section className="panel" aria-labelledby="events-title">
      <header className="panel-head">
        <h2 id="events-title">Events</h2>
        <button type="button" className="btn btn-ghost" onClick={onRefresh} disabled={loading}>
          {loading ? 'Refreshing…' : 'Refresh'}
        </button>
      </header>

      {error && <p className="alert alert-error">{error}</p>}
      {!error && events.length === 0 && !loading && <p className="muted">No events yet.</p>}

      <ul className="event-list">
        {events.map((e) => {
          const soldOut = e.availableTickets === 0
          const pct = e.totalTickets ? (e.availableTickets / e.totalTickets) * 100 : 0
          return (
            <li key={e.id}>
              <button
                type="button"
                className={`event-card${e.id === selectedId ? ' is-selected' : ''}`}
                onClick={() => onSelect(e.id)}
                disabled={soldOut}
                aria-pressed={e.id === selectedId}
              >
                <div className="event-main">
                  <span className="event-name">{e.name}</span>
                  <span className="event-meta">{e.venue}</span>
                  <span className="event-meta">{formatDateTime(e.eventDate)}</span>
                </div>
                <div className="event-side">
                  <span className="event-price">{formatPrice(e.priceCents)}</span>
                  <span className={`stock${soldOut ? ' stock-out' : pct <= 20 ? ' stock-low' : ''}`}>
                    {soldOut ? 'Sold out' : `${e.availableTickets} / ${e.totalTickets} left`}
                  </span>
                  <span className="meter" aria-hidden="true">
                    <span style={{ width: `${pct}%` }} />
                  </span>
                </div>
              </button>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
