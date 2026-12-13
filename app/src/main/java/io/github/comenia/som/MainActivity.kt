package io.github.comenia.som

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.comenia.som.ui.AppViewModels
import io.github.comenia.som.ui.accounts.AccountEditScreen
import io.github.comenia.som.ui.accounts.AccountsScreen
import io.github.comenia.som.ui.accounts.AccountsViewModel
import io.github.comenia.som.ui.stores.StoresScreen
import io.github.comenia.som.ui.stores.StoresViewModel
import io.github.comenia.som.ui.theme.SomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SomTheme {
                SomNavHost()
            }
        }
    }
}

private object Routes {
    const val STORES = "stores"
    const val ACCOUNTS = "accounts"
    const val ACCOUNT_EDIT = "account_edit/{id}"
    const val NEW_ID = -1L
    fun accountEdit(id: Long = NEW_ID) = "account_edit/$id"
}

@Composable
private fun SomNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.STORES) {
        composable(Routes.STORES) {
            StoresScreen(
                viewModel = viewModel<StoresViewModel>(factory = AppViewModels.Factory),
                onOpenAccounts = { navController.navigate(Routes.ACCOUNTS) },
            )
        }
        composable(Routes.ACCOUNTS) {
            AccountsScreen(
                viewModel = viewModel<AccountsViewModel>(factory = AppViewModels.Factory),
                onBack = { navController.popBackStack() },
                onAdd = { navController.navigate(Routes.accountEdit()) },
                onEdit = { navController.navigate(Routes.accountEdit(it)) },
            )
        }
        composable(
            Routes.ACCOUNT_EDIT,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entry ->
            val id = entry.arguments?.getLong("id")?.takeIf { it != Routes.NEW_ID }
            AccountEditScreen(
                viewModel = viewModel<AccountsViewModel>(factory = AppViewModels.Factory),
                accountId = id,
                onDone = { navController.popBackStack() },
            )
        }
    }
}
