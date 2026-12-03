package com.pixelnetica.easyscan.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import com.pixelnetica.camera.CameraAutoShotContract
import com.pixelnetica.camera.CameraContract

internal class EasyScanCameraContract : ActivityResultContract<Int, List<Uri>>() {
    private val camera = CameraAutoShotContract()

    override fun createIntent(context: Context, input: Int): Intent =
        camera.createIntent(context, CameraAutoShotContract.Params(CameraContract.CameraParams(), input))

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> =
        camera.parseResult(resultCode, intent)
}
