import { useEffect, useRef } from 'react'

// Una cinta de trazos finos que se adapta a la tarjeta y a la portada.
export default function Wave() {
  const canvas = useRef(null)
  useEffect(() => {
    const context = canvas.current.getContext('2d')
    const gradient = context.createLinearGradient(0, 0, 1000, 0)
    gradient.addColorStop(0, 'transparent')
    gradient.addColorStop(0.4, '#917aff')
    gradient.addColorStop(0.68, '#d6caff')
    gradient.addColorStop(1, '#76c9ff')
    context.strokeStyle = gradient
    for (let line = 0; line < 105; line++) {
      const t = line / 104
      context.beginPath()
      context.moveTo(0, 290 - t * 90)
      context.bezierCurveTo(360, 440 - t * 380, 490, 20 + t * 490, 710, 195 + t * 90)
      context.bezierCurveTo(860, 330 + t * 90, 940, 60 - t * 240, 1100, 30 + t * 180)
      context.globalAlpha = 0.13 + 0.6 * t ** 4
      context.stroke()
    }
  }, [])
  return <canvas className="wave" width="1000" height="450" ref={canvas} aria-hidden="true" />
}
