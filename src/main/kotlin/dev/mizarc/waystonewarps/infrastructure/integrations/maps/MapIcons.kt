package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage

/** The built-in waystone icon for the maps that register an image (squaremap and Pl3xMap). */
object MapIcons {
    /** A small diamond with a dot in the middle, the same look as the BlueMap icon, [size] pixels square. */
    fun diamond(size: Int, fill: Int): BufferedImage {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            // Drawn on the same 24 by 24 grid as the BlueMap icon, scaled to the icon size.
            val scale = size / 24.0
            val diamond = Path2D.Double().apply {
                moveTo(12.0 * scale, 1.5 * scale)
                lineTo(22.5 * scale, 12.0 * scale)
                lineTo(12.0 * scale, 22.5 * scale)
                lineTo(1.5 * scale, 12.0 * scale)
                closePath()
            }
            val line = Color(MapMarkerText.outlineColour(fill))
            graphics.color = Color(fill)
            graphics.fill(diamond)
            graphics.color = line
            graphics.stroke = BasicStroke((2.0 * scale).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            graphics.draw(diamond)
            graphics.fill(Ellipse2D.Double(9.0 * scale, 9.0 * scale, 6.0 * scale, 6.0 * scale))
        } finally {
            graphics.dispose()
        }
        return image
    }
}