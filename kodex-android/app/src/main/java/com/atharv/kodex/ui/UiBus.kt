package com.atharv.kodex.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Small shared state between the Activity (file pickers) and the Compose UI. */
object UiBus {
    var packageMessage by mutableStateOf("")
    var packagesVersion by mutableIntStateOf(0)
}
