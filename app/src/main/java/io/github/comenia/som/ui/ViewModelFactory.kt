package io.github.comenia.som.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.comenia.som.SomApplication
import io.github.comenia.som.ui.accounts.AccountsViewModel
import io.github.comenia.som.ui.connect.ConnectViewModel
import io.github.comenia.som.ui.storedetail.StoreDetailViewModel
import io.github.comenia.som.ui.stores.StoresViewModel

private fun CreationExtras.app(): SomApplication = this[APPLICATION_KEY] as SomApplication

object AppViewModels {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer { StoresViewModel(app().storeRepository, app().backupManager, app().database) }
        initializer { AccountsViewModel(app().accountRepository, app().syncService) }
    }

    fun connect(accountId: Long): ViewModelProvider.Factory = viewModelFactory {
        initializer { ConnectViewModel(app().syncService, accountId) }
    }

    fun storeDetail(storeId: Long): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            StoreDetailViewModel(storeId, app().storeRepository, app().database, app().syncService, app().processService)
        }
    }
}
