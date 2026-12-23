package com.vick.photoprint.render

import com.vick.photoprint.model.Box
import com.vick.photoprint.model.Crop

object CropMath {
    const val MAX_ZOOM = 6f

    /** The part of a [w] x [h] photo that shows in a frame. Always lies fully inside the photo. */
    fun source(w: Float, h: Float, frameAspect: Float, crop: Crop): Box {
        val zoom = crop.zoom.coerceIn(1f, MAX_ZOOM)
        val wide = w / h > frameAspect
        val sw = (if (wide) h * frameAspect else w) / zoom
        val sh = (if (wide) h else w / frameAspect) / zoom
        val left = (crop.cx * w - sw / 2).coerceIn(0f, maxOf(0f, w - sw))
        val top = (crop.cy * h - sh / 2).coerceIn(0f, maxOf(0f, h - sh))
        return Box(left, top, sw, sh)
    }

    /**
     * Applies one pinch/drag step. Pan and focus are fractions of the frame; the photo point
     * under the fingers stays under the fingers.
     */
    fun transform(
        crop: Crop, w: Float, h: Float, frameAspect: Float,
        panX: Float, panY: Float, zoomBy: Float, focusX: Float = 0.5f, focusY: Float = 0.5f,
    ): Crop {
        val old = source(w, h, frameAspect, crop)
        val oldZoom = crop.zoom.coerceIn(1f, MAX_ZOOM)
        val zoom = (oldZoom * zoomBy).coerceIn(1f, MAX_ZOOM)
        val nw = old.width * oldZoom / zoom
        val nh = old.height * oldZoom / zoom
        val left = old.left + (focusX - panX) * old.width - focusX * nw
        val top = old.top + (focusY - panY) * old.height - focusY * nh
        val moved = Crop(zoom, (left + nw / 2) / w, (top + nh / 2) / h)
        // Store the clamped centre so dragging back responds at once.
        val s = source(w, h, frameAspect, moved)
        return Crop(zoom, (s.left + s.width / 2) / w, (s.top + s.height / 2) / h)
    }
}
