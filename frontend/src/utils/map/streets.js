import L from 'leaflet'
import { VectorTile } from '@mapbox/vector-tile'
import { PbfReader } from 'pbf'

// Draw only the local routing graph. OSRM includes directional duplicates and many short segments.
function draw(canvas, data, overview) {
  const layer = new VectorTile(new PbfReader(data)).layers.speeds
  if (!layer) return
  const ctx = canvas.getContext('2d')
  ctx.scale(2, 2)
  const scale = 256 / layer.extent
  const streets = new Path2D(), labels = new Map()
  for (let i = 0; i < layer.length; i++) {
    const feature = layer.feature(i)
    const name = feature.properties.name
    for (const path of feature.loadGeometry()) {
      const a = path[0], b = path.at(-1)
      streets.moveTo(a.x * scale, a.y * scale)
      for (const p of path) streets.lineTo(p.x * scale, p.y * scale)
      const x = (a.x + b.x) * scale / 2, y = (a.y + b.y) * scale / 2
      const length = Math.hypot(b.x - a.x, b.y - a.y) * scale
      if (name && x > 48 && x < 208 && y > 48 && y < 208 && length > (labels.get(name)?.length || 0)) {
        labels.set(name, { x, y, length, angle: Math.atan((b.y - a.y) / (b.x - a.x)) })
      }
    }
  }
  ctx.lineJoin = ctx.lineCap = 'round'
  ctx.strokeStyle = '#929588'
  ctx.lineWidth = overview ? 2.5 : 7
  ctx.stroke(streets)
  ctx.strokeStyle = '#E4E3D9'
  ctx.lineWidth = overview ? 1.6 : 5
  ctx.stroke(streets)
  if (overview) return
  const placed = []
  for (const [name, p] of [...labels].sort((a,b) => b[1].length - a[1].length)) {
    if (name.length > 21 || placed.some(q => Math.hypot(p.x - q.x, p.y - q.y) < 82)) continue
    placed.push(p)
    ctx.save()
    ctx.translate(p.x, p.y)
    ctx.rotate(p.angle)
    ctx.font = '500 11px "DM Sans Variable", system-ui'
    ctx.textAlign = 'center'
    ctx.textBaseline = 'middle'
    ctx.lineWidth = 3
    ctx.strokeText(name, 0, 0, 92)
    ctx.fillStyle = '#34352F'
    ctx.fillText(name, 0, 0, 92)
    ctx.restore()
  }
}

export function streets(booking = false) {
  const layer = L.gridLayer({
    minNativeZoom: 12, maxNativeZoom: 18, noWrap: true,
    attribution: 'Roads © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a> · OSRM'
  })
  layer.createTile = ({ x, y, z }, done) => {
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = 512
    fetch(`/tile/v1/driving/tile(${x},${y},${z}).mvt`)
      .then(response => {
        if (!response.ok) throw Error('Street tiles unavailable')
        return response.arrayBuffer()
      })
      .then(data => { draw(canvas, new Uint8Array(data), booking && z <= 13); done(null, canvas) })
      .catch(error => done(error, canvas))
    return canvas
  }
  return layer
}
