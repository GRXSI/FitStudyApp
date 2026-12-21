package com.fitstudy.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.theme.FitStudyTheme

@Composable
fun App(stateHolder: FitStudyRootStateHolder? = null) {
    if (stateHolder != null) {
        FitStudyApp(stateHolder = stateHolder)
    } else {
        FitStudyTheme {
            Surface(modifier = Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) {
                    Text("FitStudyApp")
                }
            }
        }
    }
}
