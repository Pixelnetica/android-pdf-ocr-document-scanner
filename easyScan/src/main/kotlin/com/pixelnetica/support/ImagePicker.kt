package com.pixelnetica.support

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import com.pixelnetica.easyscan.AppTagger

sealed class ImagePicker: ActivityResultContract<Unit, List<Uri>>() {
    companion object {
        // Using standard content picker.
        // Permissions weren't checked
        fun create(context: Context): ImagePicker = ImageContentPicker()
    }
}

private class ImageContentPicker: ImagePicker() {
    private val contract = ActivityResultContracts.GetMultipleContents()
    override fun createIntent(context: Context, input: Unit): Intent =
        contract.createIntent(context, "image/*")

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> =
        contract.parseResult(resultCode, intent)
}

private object Logger: Tag by AppTagger("ImagePicker")
