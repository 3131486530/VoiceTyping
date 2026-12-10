package com.voicetyping.app.feature.bookshelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class BookItem(val id: String, val title: String, val subtitle: String)

private val demoBooks = listOf(
    BookItem("1", "示例作品", "0 章 · 0 字"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(onOpenBook: (String) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("书架") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { }) {
                Icon(Icons.Filled.Add, contentDescription = "新建作品")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(demoBooks, key = { it.id }) { book ->
                Card(onClick = { onOpenBook(book.id) }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(book.title, style = MaterialTheme.typography.titleMedium)
                        Text(book.subtitle, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
