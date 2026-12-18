import { useCallback, useEffect, useState } from 'react'
import { api, ApiError, type Order, type TicketEvent } from './api'
import { EventsPanel } from './components/EventsPanel'
import { OrdersPanel } from './components/OrdersPanel'
import { ReserveForm } from './components/ReserveForm'

const STORAGE_KEY = 'ticketpulse.orderIds'

function loadOrderIds(): string[] {
  try {
    const ids = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '[]')
    return Array.isArray(ids) ? ids.filter((x) => typeof x === 'string') : []
  } catch {
    return []
  }
}

function saveOrderIds(ids: string[]) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(ids))
  } catch {
    // storage unavailable (private mode); tracking just won't survive a reload
  }
}

export default function App() {
  const [events, setEvents] = useState<TicketEvent[]>([])
  const [eventsLoading, setEventsLoading] = useState(false)
  const [eventsError, setEventsError] = useState<string | null>(null)
  const [selectedId, setSelectedId] = useState('')
  const [orders, setOrders] = useState<Order[]>([])

  const refreshEvents = useCallback(async () => {
    setEventsLoading(true)
    try {
      const list = await api.listEvents()
      setEvents(list)
      setEventsError(null)
      setSelectedId((current) => current || list.find((e) => e.availableTickets > 0)?.id || '')
    } catch (err) {
      setEventsError(err instanceof ApiError ? err.message : 'Could not load events')
    } finally {
      setEventsLoading(false)
    }
  }, [])

  useEffect(() => {
    void refreshEvents()
    // Restore orders tracked before a reload; drop ones the server no longer knows.
    Promise.all(loadOrderIds().map((id) => api.getOrder(id).catch(() => null))).then((found) =>
      setOrders(found.filter((o): o is Order => o !== null)),
    )
  }, [refreshEvents])

  useEffect(() => saveOrderIds(orders.map((o) => o.id)), [orders])

  const upsertOrder = useCallback((order: Order) => {
    setOrders((list) => (list.some((o) => o.id === order.id) ? list.map((o) => (o.id === order.id ? order : o)) : [order, ...list]))
  }, [])

  // Stable identity: OrderCard effects depend on it and re-render every second for the countdown.
  const handleStockChanged = useCallback(() => void refreshEvents(), [refreshEvents])

  function handleReserved(order: Order) {
    upsertOrder(order)
    handleStockChanged()
  }

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <img src="/favicon.svg" alt="" width={28} height={28} />
          <span>TicketPulse</span>
        </div>
        <span className="tagline">Flash-sale ticketing demo</span>
      </header>

      <main className="layout">
        <EventsPanel
          events={events}
          loading={eventsLoading}
          error={eventsError}
          selectedId={selectedId}
          onSelect={setSelectedId}
          onRefresh={() => void refreshEvents()}
        />
        <ReserveForm events={events} selectedId={selectedId} onSelect={setSelectedId} onReserved={handleReserved} />
        <OrdersPanel
          orders={orders}
          events={events}
          onChange={upsertOrder}
          onDismiss={(id) => setOrders((list) => list.filter((o) => o.id !== id))}
          onStockChanged={handleStockChanged}
        />
      </main>
    </div>
  )
}
