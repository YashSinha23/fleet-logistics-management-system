export function enableBookingDrag(pin, key, begin) {
  const icon = pin.getElement()
  icon.dataset.bookingPin = key
  icon.setAttribute('aria-label', key === 'pickup' ? 'Pickup' : 'Delivery')
  pin.dragging.enable()

  let start, finish, cancelled
  function interrupt(event) {
    if (event.type === 'touchcancel' || event.touches.length > 1) cancelled = true
  }
  function cleanup() {
    document.removeEventListener('touchstart', interrupt, true)
    document.removeEventListener('touchcancel', interrupt, true)
  }
  pin.on('dragstart', () => {
    start = pin.getLatLng()
    finish = begin(key)
    cancelled = false
    document.addEventListener('touchstart', interrupt, true)
    document.addEventListener('touchcancel', interrupt, true)
  })
  pin.on('dragend', async () => {
    cleanup()
    const original = start
    const point = pin.getLatLng()
    const drop = finish
    finish = null
    if (!drop) {
      pin.setLatLng(original)
      return
    }
    const accepted = await drop(cancelled || point.equals(original) ? null : point)
    if (!accepted && pin.getElement()) pin.setLatLng(original)
  })
  pin.on('remove', cleanup)
}
