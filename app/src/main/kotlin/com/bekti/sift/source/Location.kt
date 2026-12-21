package com.bekti.sift.source

import com.bekti.sift.smb.SmbSource
import kotlinx.serialization.Serializable

/** A folder in a source. [source] names the source, such as "device:external_primary". The root has an empty [path]. */
@Serializable
data class Location(val source: String, val path: String = "") {
    /** Whether it's on a network share rather than on this device. */
    val isNetwork get() = source.startsWith(SmbSource.PREFIX)

    /** The folder that holds this one, or null at the root. */
    val parent: Location?
        get() = if (path.isEmpty()) {
            null
        } else {
            copy(
                path = path.trimEnd('/').substringBeforeLast('/', "").let {
                    if (it.isEmpty()) "" else "$it/"
                }
            )
        }
}
