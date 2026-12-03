package com.pixelnetica.easyscan.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.pixelnetica.scanning.RefineFeature
import com.pixelnetica.scanning.ScanText


@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Page::class,
            parentColumns = ["pageId"],
            childColumns = ["textId"],
            onDelete = ForeignKey.CASCADE
        ),
    ]
)
data class Text(
    @PrimaryKey
    @Embedded(prefix = "text")
    val id: Page.Id,

    /**
     * Recognition result
     */
    val original: ScanText,

    /**
     * Changed by user
     */
    val modified: ScanText,
    val recognitionProfile: RefineFeature.Profile.Type? = null,
    val recognitionId: String? = null,
    @ColumnInfo(defaultValue = "0")
    val acknowledgedProfiles: Int = 0,
    val recognitionShadows: Boolean? = null,
)

/** The saved result and the completed raster are independently versioned. */
data class TextProfile(
    val resultId: String?,
    val recognitionProfile: RefineFeature.Profile.Type?,
    val completedProfile: RefineFeature.Profile.Type?,
    val recognitionShadows: Boolean?,
    val completedShadows: Boolean?,
    val completedImage: Long?,
    val acknowledgedProfiles: Int,
    val recognitionStatus: Int,
    val status: Page.Status,
    val activeRecognitionGeneration: Long?,
) {
    val hasSavedText get() = recognitionStatus % 2 == 1
    val busy get() = recognitionStatus > 1
    val canRefresh get() = !busy && status.isAtLeast(Page.Status.Complete)
    private val shadowsMismatch get() = recognitionShadows != null && completedShadows != null &&
        recognitionShadows != completedShadows

    // The legacy bits are the bank for the recognition shadow setting. A changed shadow uses a separate bank.
    val acknowledgmentFlag get() = 1 shl ((completedProfile?.ordinal ?: 4) + if (shadowsMismatch) 8 else 0)

    val mismatch get() = hasSavedText && !busy &&
        (shadowsMismatch || (recognitionProfile != null && completedProfile != null && recognitionProfile != completedProfile)) &&
        acknowledgedProfiles and acknowledgmentFlag == 0
}
