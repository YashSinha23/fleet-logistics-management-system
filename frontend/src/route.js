// Same short-segment distance formula as RoadPath. Progress 0 → 1 → 2 is start → pickup → delivery.
function leg(points) {
  const sums = [0]
  for (let i = 1; i < points.length; i++) {
    const [lat, lon] = points[i], [prevLat, prevLon] = points[i - 1]
    const x = (lon - prevLon) * Math.cos((lat + prevLat) * Math.PI / 360)
    sums.push(sums[i - 1] + Math.hypot(x, lat - prevLat))
  }
  return fraction => {
    if (fraction <= 0 || !sums.at(-1)) return points[0]
    if (fraction >= 1) return points.at(-1)
    const target = fraction * sums.at(-1)
    const i = sums.findIndex(value => value >= target)
    const t = (target - sums[i - 1]) / (sums[i] - sums[i - 1])
    return points[i].map((end, j) => points[i - 1][j] + (end - points[i - 1][j]) * t)
  }
}

export function route(pickup, delivery) {
  const a = leg(pickup), b = leg(delivery)
  return progress => progress <= 1 ? a(progress) : b(progress - 1)
}
