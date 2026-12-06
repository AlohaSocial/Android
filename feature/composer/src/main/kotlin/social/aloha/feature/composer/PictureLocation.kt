// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import androidx.exifinterface.media.ExifInterface
import java.io.File

/** The position a picture's metadata gives, taken out of the file before it leaves the device. */
internal object PictureLocation {
    private val TAGS = listOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_BEARING_REF,
        ExifInterface.TAG_GPS_DEST_DISTANCE,
        ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
        ExifInterface.TAG_GPS_AREA_INFORMATION,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_MAP_DATUM,
        ExifInterface.TAG_GPS_SATELLITES,
        ExifInterface.TAG_GPS_STATUS,
        ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_DOP,
        ExifInterface.TAG_GPS_DIFFERENTIAL,
    )

    /**
     * Whether [file], of type [mimeType], holds no position now: true for one that held none and for one
     * whose position was removed in place, without drawing the picture again; false for one whose type
     * cannot be written to (HEIC, HEIF), one whose metadata could not be read, and one whose XMP names a
     * position, each of which has to be drawn again without it.
     */
    fun removed(file: File, mimeType: String): Boolean {
        if (!mimeType.startsWith("image/")) return true
        val exif = runCatching { ExifInterface(file) }.getOrNull() ?: return false
        if (exif.getAttribute(ExifInterface.TAG_XMP)?.contains("GPS", ignoreCase = true) == true) return false
        if (TAGS.none { exif.getAttribute(it) != null }) return true
        if (!writable(mimeType)) return false
        TAGS.forEach { exif.setAttribute(it, null) }
        return runCatching { exif.saveAttributes() }.isSuccess
    }

    private fun writable(mimeType: String): Boolean = mimeType in setOf("image/jpeg", "image/png", "image/webp")
}
