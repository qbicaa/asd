package com.polaraicoach.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.polaraicoach.AppContainer

class VmFactory(private val c: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(HealthViewModel::class.java) -> HealthViewModel(c) as T
        modelClass.isAssignableFrom(CoachViewModel::class.java) -> CoachViewModel(c) as T
        else -> error("Unknown ViewModel $modelClass")
    }
}
