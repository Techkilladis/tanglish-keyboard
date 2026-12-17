package org.futo.inputmethod.latin.uix.settings.pages.themes

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.settings.navigateToError
import org.futo.inputmethod.latin.uix.theme.ZipThemes
import org.futo.inputmethod.latin.uix.urlDecode

@Composable
fun CustomThemeScreen(imgUri: String, navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    var bitmap by remember(imgUri) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(imgUri) { mutableStateOf(false) }

    val errorTitle = stringResource(R.string.theme_customizer_load_error_title)
    val errorBody = stringResource(R.string.theme_customizer_load_error_body)

    LaunchedEffect(imgUri) {
        val decoded = withContext(Dispatchers.IO) {
            try {
                val uri = imgUri.urlDecode().toUri()
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } catch (_: Exception) {
                null
            }
        }
        if (decoded != null) {
            bitmap = decoded
        } else {
            loadFailed = true
            navController.navigateUp()
            navController.navigateToError(errorTitle, errorBody)
        }
    }

    val nextAvailableName = remember {
        var i = 0
        val themes = ZipThemes.listCustom(context).map { it.name }
        while(themes.contains("$i")) i++
        "$i"
    }

    val loadedBitmap = bitmap
    if (loadedBitmap != null) {
        ThemeEditor(navController, name = nextAvailableName, startingBitmap = loadedBitmap)
    } else if (!loadFailed) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}

