package com.github.forgetaboutitapp.forgetaboutit

private val whitespace = Regex("\\s+")

internal fun parseQuestionInput(
    question: String,
    answer: String,
    mnemonic: String,
    tagsText: String
): NewQuestion {
    val normalizedQuestion = question.normalizeWhitespace()
    require(normalizedQuestion.isNotEmpty()) { "Question must be present." }

    val normalizedAnswer = answer.trim()
    require(normalizedAnswer.isNotEmpty()) { "Answer must be present." }

    val tags = tagsText
        .trim()
        .split(whitespace)
        .filter(String::isNotEmpty)
        .toSet()
    require(tags.isNotEmpty()) { "At least one tag must be present." }

    return NewQuestion(
        question = normalizedQuestion,
        answer = normalizedAnswer,
        mnemonic = mnemonic.trim(),
        tags = tags
    )
}

internal fun String.normalizeWhitespace(): String = trim().replace(whitespace, " ")
