import type { Order, TicketEvent } from '../api'
import { useNow } from '../useNow'
import { OrderCard } from './OrderCard'

interface Props {
  orders: Order[]
  events: TicketEvent[]
  onChange: (order: Order) => void
  onDismiss: (id: string) => void
  onStockChanged: () => void
}

export function OrdersPanel({ orders, events, onChange, onDismiss, onStockChanged }: Props) {
  const now = useNow()
  const eventName = (id: string) => events.find((e) => e.id === id)?.name ?? 'Event'

  return (
    <section className="panel" aria-labelledby="orders-title">
      <header className="panel-head">
        <h2 id="orders-title">Your orders</h2>
        <span className="muted">{orders.length ? `${orders.length} tracked` : ''}</span>
      </header>
      {orders.length === 0 ? (
        <p className="muted empty">Reserve tickets to see your order here, then simulate a payment.</p>
      ) : (
        <ul className="order-list">
          {orders.map((o) => (
            <OrderCard
              key={o.id}
              order={o}
              eventName={eventName(o.eventId)}
              now={now}
              onChange={onChange}
              onStockChanged={onStockChanged}
              onDismiss={() => onDismiss(o.id)}
            />
          ))}
        </ul>
      )}
    </section>
  )
}
