package com.github.forgetaboutitapp.forgetaboutit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.github.forgetaboutitapp.forgetaboutit.ui.theme.ForgetAboutItTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
class QuestionListActivity : ComponentActivity() {
    private val database by lazy { QuestionDatabase.getInstance(applicationContext) }
    private var questions by mutableStateOf<List<QuestionRecord>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ForgetAboutItTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Questions") },
                            actions = {
                                IconButton(onClick = {
                                    startActivity(Intent(this@QuestionListActivity, AddQuestionActivity::class.java))
                                }) {
                                    Icon(Icons.Default.Add, contentDescription = "Add question")
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    QuestionListScreen(
                        questions = questions,
                        onEdit = ::editQuestion,
                        onDelete = ::deleteQuestion,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshQuestions()
    }

    private fun refreshQuestions() {
        lifecycleScope.launch {
            questions = withContext(Dispatchers.IO) { database.getQuestions() }
        }
    }

    private fun deleteQuestion(questionId: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { database.deleteQuestion(questionId) }
            refreshQuestions()
        }
    }

    private fun editQuestion(questionId: Long) {
        startActivity(
            Intent(this, AddQuestionActivity::class.java)
                .putExtra(AddQuestionActivity.QUESTION_ID_EXTRA, questionId)
        )
    }
}

@Composable
private fun QuestionListScreen(
    questions: List<QuestionRecord>,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (questions.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("No questions yet", style = MaterialTheme.typography.headlineSmall)
            Text("Tap + to add your first question.", modifier = Modifier.padding(top = 8.dp))
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
    ) {
        item {
            QuestionTableRow(
                question = null,
                onDelete = {}
            )
            HorizontalDivider()
        }
        items(questions, key = { it.questionId }) { question ->
            QuestionTableRow(question = question, onEdit = onEdit, onDelete = onDelete)
            HorizontalDivider()
        }
    }
}

@Composable
private fun QuestionTableRow(
    question: QuestionRecord?,
    onEdit: (Long) -> Unit = {},
    onDelete: (Long) -> Unit
) {
    val textStyle = if (question == null) {
        MaterialTheme.typography.labelLarge
    } else {
        MaterialTheme.typography.bodyMedium
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .then(
                if (question != null) {
                    Modifier.clickable { onEdit(question.questionId) }
                } else {
                    Modifier
                }
            )
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TableCell(
            text = question?.question ?: "Question",
            width = 280.dp,
            style = textStyle
        )
        TableCell(
            text = question?.tags?.sorted()?.joinToString(" ") ?: "Tags",
            width = 220.dp,
            style = textStyle
        )
        if (question != null) {
            IconButton(onClick = { onDelete(question.questionId) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete question")
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    style: androidx.compose.ui.text.TextStyle
) {
    Text(
        text = text,
        modifier = Modifier.width(width),
        style = style.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
}
