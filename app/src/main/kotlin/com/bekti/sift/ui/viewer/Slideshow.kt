package com.bekti.sift.ui.viewer

import com.bekti.sift.source.Media
import kotlin.random.Random

/**
 * The page a slideshow shows after [current]: the next photo, from the start again after the last,
 * or with [shuffle] any other photo. Videos are skipped. Null when there is no other photo.
 */
fun nextSlide(media: List<Media>, current: Int, shuffle: Boolean, random: Random = Random): Int? {
    val photos = media.indices.filter { it != current && !media[it].video }
    if (photos.isEmpty()) return null
    if (shuffle) return photos.random(random)
    return photos.firstOrNull { it > current } ?: photos.first()
}
