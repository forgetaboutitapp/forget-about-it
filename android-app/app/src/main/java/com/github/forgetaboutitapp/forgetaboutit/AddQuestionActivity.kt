package com.github.forgetaboutitapp.forgetaboutit

import android.database.sqlite.SQLiteConstraintException
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.github.forgetaboutitapp.forgetaboutit.ui.theme.ForgetAboutItTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
class AddQuestionActivity : ComponentActivity() {
    private val database by lazy { QuestionDatabase.getInstance(applicationContext) }
    private var editingQuestionId: Long? = null
    private var questionToEdit by mutableStateOf<QuestionRecord?>(null)
    private var isSaving by mutableStateOf(false)
    private var saveError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editingQuestionId = intent.getLongExtra(QUESTION_ID_EXTRA, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE }
        editingQuestionId?.let { questionId ->
            lifecycleScope.launch {
                questionToEdit = withContext(Dispatchers.IO) {
                    database.getQuestions().firstOrNull { it.questionId == questionId }
                }
            }
        }
        setContent {
            ForgetAboutItTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(if (editingQuestionId == null) "Add question" else "Edit question") }
                        )
                    }
                ) { innerPadding ->
                    AddQuestionScreen(
                        initialQuestion = questionToEdit,
                        isEditing = editingQuestionId != null,
                        isSaving = isSaving,
                        saveError = saveError,
                        onSave = ::saveQuestion,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun saveQuestion(question: NewQuestion) {
        isSaving = true
        saveError = null
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    editingQuestionId?.let { questionId ->
                        if (!database.updateQuestion(questionId, question)) {
                            error("Question no longer exists.")
                        }
                    } ?: database.insertQuestion(question)
                }
                finish()
            } catch (_: SQLiteConstraintException) {
                saveError = "A question with this text already exists."
                isSaving = false
            } catch (_: Exception) {
                saveError = "The question could not be saved."
                isSaving = false
            }
        }
    }

    companion object {
        const val QUESTION_ID_EXTRA = "question_id"
    }
}

@Composable
private fun AddQuestionScreen(
    initialQuestion: QuestionRecord?,
    isEditing: Boolean,
    isSaving: Boolean,
    saveError: String?,
    onSave: (NewQuestion) -> Unit,
    modifier: Modifier = Modifier
) {
    var question by rememberSaveable { mutableStateOf("") }
    var answer by rememberSaveable { mutableStateOf("") }
    var mnemonic by rememberSaveable { mutableStateOf("") }
    var tagsText by rememberSaveable { mutableStateOf("") }
    val canSave = question.isNotBlank() && answer.isNotBlank() && tagsText.isNotBlank() && !isSaving

    LaunchedEffect(initialQuestion?.questionId) {
        initialQuestion?.let {
            question = it.question
            answer = it.answer
            mnemonic = it.mnemonic
            tagsText = it.tags.sorted().joinToString(" ")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Question") },
            minLines = 3
        )
        OutlinedTextField(
            value = answer,
            onValueChange = { answer = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Answer") },
            minLines = 3
        )
        OutlinedTextField(
            value = mnemonic,
            onValueChange = { mnemonic = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Mnemonic") },
            minLines = 2
        )
        OutlinedTextField(
            value = tagsText,
            onValueChange = { tagsText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Tags") },
            supportingText = { Text("Separate multiple tags with spaces.") },
            singleLine = true
        )
        saveError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                onSave(
                    parseQuestionInput(
                        question = question,
                        answer = answer,
                        mnemonic = mnemonic,
                        tagsText = tagsText
                    )
                )
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isSaving) {
                CircularProgressIndicator()
            } else {
                Text(if (isEditing) "Save changes" else "Save question")
            }
        }
    }
}
