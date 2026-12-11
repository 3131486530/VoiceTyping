package com.voicetyping.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.voicetyping.app.feature.bookshelf.BookshelfScreen
import com.voicetyping.app.feature.importer.ImportScreen
import com.voicetyping.app.feature.outline.OutlineScreen
import com.voicetyping.app.feature.reader.ReaderScreen
import com.voicetyping.app.feature.settings.SettingsScreen
import com.voicetyping.app.feature.stats.StatsScreen
import com.voicetyping.app.feature.trash.TrashScreen
import com.voicetyping.app.feature.writer.WriterScreen

private const val ROUTE_BOOKSHELF = "bookshelf"
private const val ROUTE_TRASH = "trash"
private const val ROUTE_STATS = "stats"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_IMPORT = "import"
private const val ARG_BOOK_ID = "bookId"
private const val ARG_CHAPTER_ID = "chapterId"
private const val ROUTE_WRITER = "writer/{$ARG_BOOK_ID}"
private const val ROUTE_OUTLINE = "outline/{$ARG_BOOK_ID}"
private const val ROUTE_READER = "reader/{$ARG_BOOK_ID}?$ARG_CHAPTER_ID={$ARG_CHAPTER_ID}"

private fun writerRoute(bookId: String): String = "writer/$bookId"

private fun outlineRoute(bookId: String): String = "outline/$bookId"

private fun readerRoute(bookId: String, chapterId: String?): String =
    if (chapterId.isNullOrBlank()) {
        "reader/$bookId"
    } else {
        "reader/$bookId?$ARG_CHAPTER_ID=$chapterId"
    }

@Composable
fun VoiceTypingApp() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ROUTE_BOOKSHELF) {
        composable(ROUTE_BOOKSHELF) {
            BookshelfScreen(
                onOpenBook = { bookId -> navController.navigate(writerRoute(bookId)) },
                onOpenTrash = { navController.navigate(ROUTE_TRASH) },
                onOpenStats = { navController.navigate(ROUTE_STATS) },
                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
            )
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenImport = { navController.navigate(ROUTE_IMPORT) },
                onOpenTrash = { navController.navigate(ROUTE_TRASH) },
            )
        }
        composable(ROUTE_IMPORT) {
            ImportScreen(
                onBack = { navController.popBackStack() },
                onImported = { bookId ->
                    navController.navigate(writerRoute(bookId)) {
                        popUpTo(ROUTE_IMPORT) { inclusive = true }
                    }
                },
            )
        }
        composable(ROUTE_STATS) {
            StatsScreen(onBack = { navController.popBackStack() })
        }
        composable(ROUTE_TRASH) {
            TrashScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = ROUTE_WRITER,
            arguments = listOf(navArgument(ARG_BOOK_ID) { type = NavType.StringType }),
        ) { entry ->
            val bookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty()
            WriterScreen(
                bookId = bookId,
                onBack = { navController.popBackStack() },
                onOpenOutline = { navController.navigate(outlineRoute(bookId)) },
                onOpenReader = { chapterId ->
                    navController.navigate(readerRoute(bookId, chapterId))
                },
            )
        }
        composable(
            route = ROUTE_READER,
            arguments = listOf(
                navArgument(ARG_BOOK_ID) { type = NavType.StringType },
                navArgument(ARG_CHAPTER_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            ReaderScreen(
                bookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty(),
                chapterId = entry.arguments?.getString(ARG_CHAPTER_ID),
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = ROUTE_OUTLINE,
            arguments = listOf(navArgument(ARG_BOOK_ID) { type = NavType.StringType }),
        ) { entry ->
            OutlineScreen(
                bookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }
    }
}
