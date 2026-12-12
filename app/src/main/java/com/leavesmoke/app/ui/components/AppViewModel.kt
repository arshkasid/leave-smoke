package com.leavesmoke.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.LeaveSmokeApp

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as LeaveSmokeApp).container

/**
 * Creates a ViewModel with access to the [AppContainer].
 * Usage: `val vm = appViewModel { c -> DashboardViewModel(c) }`
 * Pass a [key] when the same ViewModel type needs different args on one screen (e.g. an entry id).
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val c = appContainer()
    return viewModel(key = key, factory = viewModelFactory { initializer { create(c) } })
}
