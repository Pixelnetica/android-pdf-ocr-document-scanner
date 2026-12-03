package com.pixelnetica.easyscan.ui.cropscreen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.pixelnetica.design.crop.CropPicture
import com.pixelnetica.design.image.defaultCropImageParams
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.R
import com.pixelnetica.easyscan.ui.TestTags
import com.pixelnetica.easyscan.ui.theme.LocalAppChrome
import com.pixelnetica.easyscan.ui.theme.ThemeDiagnostics
import com.pixelnetica.easyscan.ui.theme.appBarIconButtonColors
import com.pixelnetica.easyscan.ui.theme.appTopBarColors
import com.pixelnetica.easyscan.ui.pagescreen.PageSliderViewModel
import com.pixelnetica.support.WaitingOverlay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(
    navController: NavController,
    viewModel: CropScreenViewModel = hiltViewModel()
    ) {

    // Enabled state
    val (isPictureReady, setPictureReady) = remember {
        mutableStateOf(false)
    }

    // Query the viewmodel
    val canExpand by viewModel.canExpandCutout.collectAsStateWithLifecycle()
    val canRevert by viewModel.canRevertCutout.collectAsStateWithLifecycle()

    val viewerEntry = remember { navController.previousBackStackEntry }
    val viewer: PageSliderViewModel? = viewerEntry?.let { hiltViewModel(it) }
    SideEffect { viewModel.onCropStarted = viewer?.let { it::beginCrop } }
    val leave = {
        viewModel.acceptChanges()
        navController.popBackStack()
        Unit
    }
    BackHandler(onBack = leave)

    val chrome = LocalAppChrome.current
    val actionColors = appBarIconButtonColors()
    Scaffold(
        topBar = {
            TopAppBar(
                colors = appTopBarColors(),
                title = {
                    Text(text = stringResource(id = R.string.title_activity_crop))
                },
                navigationIcon = {
                    IconButton(
                        onClick = leave,
                        modifier = Modifier.testTag(TestTags.NAV_BACK),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null
                        )
                    }
                },
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = chrome.bar, contentColor = chrome.onBar) {
                Spacer(modifier = Modifier.weight(0.5F, true))

                IconButton(
                    onClick = {
                        viewModel.rotatePage(false)
                    },
                    colors = actionColors,
                    enabled = isPictureReady,
                    modifier = Modifier.testTag(TestTags.CROP_ROTATE_CCW),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rotate_ccw),
                        contentDescription = null,
                    )
                }

                Spacer(modifier = Modifier.weight(1.0F, true))

                IconButton(
                    onClick = {
                        viewModel.rotatePage(true)
                    },
                    colors = actionColors,
                    enabled = isPictureReady,
                    modifier = Modifier.testTag(TestTags.CROP_ROTATE_CW),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rotate_cw),
                        contentDescription = null,
                    )
                }

                Spacer(modifier = Modifier.weight(1.0F, true))

                if (canExpand) {
                    IconButton(
                        onClick = {
                            viewModel.revertCutout(true)
                        },
                        colors = actionColors,
                        enabled = isPictureReady,
                        modifier = Modifier.testTag(TestTags.CROP_EXPAND),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_expand),
                            contentDescription = null
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            viewModel.revertCutout(false)
                        },
                        colors = actionColors,
                        enabled = isPictureReady && canRevert,
                        modifier = Modifier.testTag(TestTags.CROP_REVERT),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_collapse),
                            contentDescription = null
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(0.5F, true))
            }
        }
    )
    { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)) {

            val image by viewModel.imagePicture.collectAsStateWithLifecycle()
            val orientation by viewModel.imageOrientation.collectAsStateWithLifecycle()
            val cutout by viewModel.imageCutout.collectAsStateWithLifecycle()
            val cropParams = defaultCropImageParams().copy(invalidLineColor = chrome.invalidCrop)
            ThemeDiagnostics.onCropInvalidColor?.let { observer ->
                SideEffect { observer(cropParams.invalidLineColor) }
            }
            CropPicture(
                modifier = Modifier
                    .fillMaxSize(),
                picture = image,
                orientation = orientation,
                cutout = cutout,
                params = cropParams,
                onPictureReady = setPictureReady,
                onCutoutChanged = viewModel::changeCutout,
            )

            val imageUnavailable by viewModel.imageUnavailable.collectAsStateWithLifecycle()
            if (imageUnavailable) {
                Text(
                    text = stringResource(R.string.page_unavailable_message),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else if (!isPictureReady) {
                WaitingOverlay(stringResource(R.string.loading))
            }
        }
    }
}

@Suppress("unused")
private object CropScreenLogger : AppTagger("CropScreen")