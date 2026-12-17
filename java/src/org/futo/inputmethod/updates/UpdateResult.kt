package org.futo.inputmethod.updates

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.futo.inputmethod.latin.BuildConfig

@Serializable
data class UpdatePatch(
    val fromVersionCode: Int,
    val patchUrl: String,
    val sizeBytes: Long = -1L
)

@Serializable
data class UpdateResult(
    val nextVersion: Int,
    val apkUrl: String,
    val nextVersionString: String,
    val apkSizeBytes: Long = -1L,
    val releaseNotes: String = "",
    val patches: List<UpdatePatch> = emptyList()
) {
    fun isNewer(currentVersionCode: Int): Boolean {
        return nextVersion > currentVersionCode
    }

    fun isNewer(): Boolean {
        return isNewer(currentVersion())
    }

    fun patchFor(currentVersionCode: Int): UpdatePatch? {
        return patches.firstOrNull { it.fromVersionCode == currentVersionCode && it.patchUrl.isNotBlank() }
    }

    companion object {
        fun currentVersion(): Int {
            return BuildConfig.VERSION_CODE
        }

        fun currentVersionString(): String {
            return BuildConfig.VERSION_NAME
        }

        fun fromString(value: String): UpdateResult? {
            if(value.isEmpty()) {
                return null
            }

            try {
                return Json.decodeFromString<UpdateResult>(value)
            } catch(e: SerializationException) {
                Log.e("UpdateResult", "Failed to deserialize UpdateResult value $value")
                e.printStackTrace()
                return null
            } catch(e: IllegalArgumentException) {
                Log.e("UpdateResult", "Failed to deserialize UpdateResult value $value")
                e.printStackTrace()
                return null
            }
        }
    }
}
