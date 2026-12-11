package com.voicetyping.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.voicetyping.app.feature.board.BoardListScreen
import com.voicetyping.app.feature.board.BoardScreen
import com.voicetyping.app.feature.bookshelf.BookshelfScreen
import com.voicetyping.app.feature.help.HelpScreen
import com.voicetyping.app.feature.importer.ImportScreen
import com.voicetyping.app.feature.outline.OutlineScreen
import com.voicetyping.app.feature.reader.ReaderScreen
import com.voicetyping.app.feature.settings.SettingsScreen
import com.voicetyping.app.feature.sync.SyncScreen
import com.voicetyping.app.feature.stats.StatsScreen
import com.voicetyping.app.feature.tools.ToolsScreen
import com.voicetyping.app.feature.trash.TrashScreen
import com.voicetyping.app.feature.update.AboutScreen
import com.voicetyping.app.feature.writer.WriterScreen

private const val ROUTE_BOOKSHELF = "bookshelf"
private const val ROUTE_TRASH = "trash"
private const val ROUTE_STATS = "stats"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_IMPORT = "import"
private const val ROUTE_SYNC = "sync"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_TOOLS = "tools"
private const val ROUTE_HELP = "help"
private const val ARG_BOOK_ID = "bookId"
private const val ARG_CHAPTER_ID = "chapterId"
private const val ARG_DOC_ID = "docId"
private const val ARG_PARA = "para"
private const val ROUTE_WRITER = "writer/{$ARG_BOOK_ID}?$ARG_CHAPTER_ID={$ARG_CHAPTER_ID}&$ARG_PARA={$ARG_PARA}"
private const val ROUTE_OUTLINE = "outline/{$ARG_BOOK_ID}"
private const val ROUTE_READER = "reader/{$ARG_BOOK_ID}?$ARG_CHAPTER_ID={$ARG_CHAPTER_ID}"
private const val ROUTE_BOARDS = "boards/{$ARG_BOOK_ID}"
private const val ROUTE_BOARD = "board/{$ARG_BOOK_ID}/{$ARG_DOC_ID}"

private fun writerRoute(
    bookId: String,
    chapterId: String? = null,
    paragraphOffset: Int? = null,
): String {
    val query = buildList {
        if (!chapterId.isNullOrBlank()) add("$ARG_CHAPTER_ID=$chapterId")
        if (paragraphOffset != null) add("$ARG_PARA=$paragraphOffset")
    }
    return if (query.isEmpty()) "writer/$bookId" else "writer/$bookId?" + query.joinToString("&")
}

private fun outlineRoute(bookId: String): String = "outline/$bookId"

private fun boardsRoute(bookId: String): String = "boards/$bookId"

private fun boardRoute(bookId: String, docId: String): String = "board/$bookId/$docId"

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
                onOpenTools = { navController.navigate(ROUTE_TOOLS) },
                onOpenAbout = { navController.navigate(ROUTE_ABOUT) },
            )
        }
        composable(ROUTE_TOOLS) {
            ToolsScreen(
                onBack = { navController.popBackStack() },
                onOpenSync = { navController.navigate(ROUTE_SYNC) },
                onOpenTrash = { navController.navigate(ROUTE_TRASH) },
                onOpenStats = { navController.navigate(ROUTE_STATS) },
                onOpenHelp = { navController.navigate(ROUTE_HELP) },
                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                onOpenAbout = { navController.navigate(ROUTE_ABOUT) },
            )
        }
        composable(ROUTE_HELP) {
            HelpScreen(onBack = { navController.popBackStack() })
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenImport = { navController.navigate(ROUTE_IMPORT) },
                onOpenTrash = { navController.navigate(ROUTE_TRASH) },
                onOpenSync = { navController.navigate(ROUTE_SYNC) },
                onOpenAbout = { navController.navigate(ROUTE_ABOUT) },
            )
        }
        composable(ROUTE_SYNC) {
            SyncScreen(onBack = { navController.popBackStack() })
        }
        composable(ROUTE_ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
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
            arguments = listOf(
                navArgument(ARG_BOOK_ID) { type = NavType.StringType },
                navArgument(ARG_CHAPTER_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(ARG_PARA) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val bookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty()
            WriterScreen(
                bookId = bookId,
                onBack = { navController.popBackStack() },
                onOpenOutline = { navController.navigate(outlineRoute(bookId)) },
                onOpenBoards = { navController.navigate(boardsRoute(bookId)) },
                onOpenReader = { chapterId ->
                    navController.navigate(readerRoute(bookId, chapterId))
                },
                onOpenHelp = { navController.navigate(ROUTE_HELP) },
                initialChapterId = entry.arguments?.getString(ARG_CHAPTER_ID),
                initialCaret = entry.arguments?.getString(ARG_PARA)?.toIntOrNull(),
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
            val readerBookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty()
            ReaderScreen(
                bookId = readerBookId,
                chapterId = entry.arguments?.getString(ARG_CHAPTER_ID),
                onBack = { navController.popBackStack() },
                onEditParagraph = { targetChapterId, offset ->
                    navController.navigate(
                        writerRoute(
                            bookId = readerBookId,
                            chapterId = targetChapterId,
                            paragraphOffset = offset,
                        ),
                    )
                },
            )
        }
        composable(
            route = ROUTE_OUTLINE,
            arguments = listOf(navArgument(ARG_BOOK_ID) { type = NavType.StringType }),
        ) { entry ->
            val outlineBookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty()
            OutlineScreen(
                bookId = outlineBookId,
                onBack = { navController.popBackStack() },
                onOpenBoards = { navController.navigate(boardsRoute(outlineBookId)) },
            )
        }
        composable(
            route = ROUTE_BOARDS,
            arguments = listOf(navArgument(ARG_BOOK_ID) { type = NavType.StringType }),
        ) { entry ->
            val bookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty()
            BoardListScreen(
                bookId = bookId,
                onBack = { navController.popBackStack() },
                onOpenBoard = { docId -> navController.navigate(boardRoute(bookId, docId)) },
            )
        }
        composable(
            route = ROUTE_BOARD,
            arguments = listOf(
                navArgument(ARG_BOOK_ID) { type = NavType.StringType },
                navArgument(ARG_DOC_ID) { type = NavType.StringType },
            ),
        ) { entry ->
            BoardScreen(
                bookId = entry.arguments?.getString(ARG_BOOK_ID).orEmpty(),
                docId = entry.arguments?.getString(ARG_DOC_ID).orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }
    }
}
