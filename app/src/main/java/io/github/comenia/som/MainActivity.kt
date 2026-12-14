package io.github.comenia.som

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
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
import io.github.comenia.som.ui.connect.ConnectScreen
import io.github.comenia.som.ui.connect.ConnectViewModel
import io.github.comenia.som.ui.storedetail.StoreDetailScreen
import io.github.comenia.som.ui.storedetail.StoreDetailViewModel
import io.github.comenia.som.ui.stores.StoresScreen
import io.github.comenia.som.ui.stores.StoresViewModel
import io.github.comenia.som.ui.theme.SomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 앱은 항상 밝은 테마라 시스템 다크 모드와 상관없이 상태 표시줄 아이콘을 어둡게 둔다
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // 처리 진행/결과 알림을 보여 주려면 알림 권한이 필요하다 (거절해도 처리는 된다)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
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
    const val CONNECT = "connect/{id}"
    const val STORE = "store/{id}"
    const val NEW_ID = -1L
    fun accountEdit(id: Long = NEW_ID) = "account_edit/$id"
    fun connect(id: Long) = "connect/$id"
    fun store(id: Long) = "store/$id"
}

@Composable
private fun SomNavHost() {
    val navController = rememberNavController()
    val app = LocalContext.current.applicationContext as SomApplication
    // 앱 실행 후 1회: 연결된 모든 매장의 메뉴를 불러온다
    LaunchedEffect(Unit) { app.syncService.refreshAllOnLaunch() }
    NavHost(navController = navController, startDestination = Routes.STORES) {
        composable(Routes.STORES) {
            StoresScreen(
                viewModel = viewModel<StoresViewModel>(factory = AppViewModels.Factory),
                onOpenAccounts = { navController.navigate(Routes.ACCOUNTS) },
                onOpenStore = { navController.navigate(Routes.store(it)) },
            )
        }
        composable(Routes.ACCOUNTS) {
            AccountsScreen(
                viewModel = viewModel<AccountsViewModel>(factory = AppViewModels.Factory),
                onBack = { navController.popBackStack() },
                onAdd = { navController.navigate(Routes.accountEdit()) },
                onEdit = { navController.navigate(Routes.accountEdit(it)) },
                onConnect = { navController.navigate(Routes.connect(it)) },
            )
        }
        composable(Routes.CONNECT, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            ConnectScreen(
                viewModel = viewModel<ConnectViewModel>(factory = AppViewModels.connect(id)),
                onDone = { navController.popBackStack() },
            )
        }
        composable(Routes.STORE, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            StoreDetailScreen(
                viewModel = viewModel<StoreDetailViewModel>(factory = AppViewModels.storeDetail(id)),
                onBack = { navController.popBackStack() },
                onReconnect = { navController.navigate(Routes.connect(it)) },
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
