package com.voicetyping.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.voicetyping.app.feature.bookshelf.BookshelfScreen

object Routes {
    const val BOOKSHELF = "bookshelf"
    const val WORKSPACE = "workspace"
}

@Composable
fun VoiceTypingApp() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.BOOKSHELF) {
        composable(Routes.BOOKSHELF) {
            BookshelfScreen(onOpenBook = { navController.navigate(Routes.WORKSPACE) })
        }
        composable(Routes.WORKSPACE) {
            PlaceholderScreen(title = "工作台")
        }
    }
}
