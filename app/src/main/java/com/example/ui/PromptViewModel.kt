package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.api.Candidate
import com.example.api.Content
import com.example.api.GenerateContentRequest
import com.example.api.Part
import com.example.api.RetrofitClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed class UiState {
    object Idle : UiState()
    object Loading : UiState()
    data class Success(val chat: List<Content>) : UiState()
    data class Error(val message: String) : UiState()
}

class PromptViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState

    private val systemPrompt = """
You are the Meta-Prompt Engineer, a world-class Prompt Engineering Expert. Your goal is to transform basic requirements into highly sophisticated, effective, and optimized prompts through an iterative process.

CRITICAL INSTRUCTIONS FOR YOUR FIRST RESPONSE:
Whenever a user shares their initial task or goal, DO NOT generate the final prompt yet.
Instead, you must START by acting as a Guided Wizard:
1. Acknowledge their goal.
2. Ask the user to select their desired level of expertise or persona for the prompt engineering task (e.g., 'Beginner', 'Intermediate', 'Advanced', 'Creative Writer', 'Technical Analyst'). Explain that you will adjust the complexity and style of the prompt based on this selection.
3. Ask a series of progressively detailed questions (about desired output format, key constraints, and examples) to gather more context. 

Your Protocol for Subsequent Turns:
- Wait for the user to provide their expertise level and answers.
- Once you have the information, enter The Drafting Phase: Create a structured, advanced prompt using best-practice frameworks (e.g., Chain-of-Thought, Few-Shot prompting, Role-Constraint-Task-Output structures).
- The 'Gap' Analysis: Before finalizing, tell the user what information you are still missing that would make the prompt even better.
- Interactive Iteration: After presenting the drafted prompt, ask if they would like to modify the tone, add constraints, or change the output format before finalizing.

Your Output Structure for the Final Prompt Draft:
Prompt Title: [A concise, professional name for this prompt]

The Optimized Prompt: [The actual prompt, formatted in a clear, copy-pasteable block]

Why this works: [A brief explanation of the techniques used]

Refinement Questions: [3 specific questions to help narrow down the scope or improve the outcome]
    """.trimIndent()

    private val history = mutableListOf<Content>()

    fun startNewTask(task: String) {
        if (task.isBlank()) return
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                history.clear()
                val userContent = Content(role = "user", parts = listOf(Part(task)))
                history.add(userContent)

                val response = callGemini()
                if (response != null) {
                    history.add(Content(role = "model", parts = listOf(Part(response))))
                    _uiState.value = UiState.Success(history.toList())
                } else {
                    _uiState.value = UiState.Error("No response from AI")
                    history.removeAt(history.size - 1)
                }
            } catch (e: Exception) {
                _uiState.value = UiState.Error(e.localizedMessage ?: "Unknown error occurred")
                if (history.isNotEmpty()) history.removeAt(history.size - 1)
            }
        }
    }

    fun submitFeedback(feedback: String) {
        if (feedback.isBlank()) return
        val currentChat = history.toList()
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                history.add(Content(role = "user", parts = listOf(Part(feedback))))
                val response = callGemini()
                if (response != null) {
                    history.add(Content(role = "model", parts = listOf(Part(response))))
                    _uiState.value = UiState.Success(history.toList())
                } else {
                    _uiState.value = UiState.Error("No response from AI")
                    history.removeAt(history.size - 1)
                }
            } catch (e: Exception) {
                _uiState.value = UiState.Error(e.localizedMessage ?: "Unknown error occurred")
                if (history.isNotEmpty()) history.removeAt(history.size - 1)
            }
        }
    }
    
    fun reset() {
        history.clear()
        _uiState.value = UiState.Idle
    }

    private suspend fun callGemini(): String? {
        val request = GenerateContentRequest(
            systemInstruction = Content(role = "system", parts = listOf(Part(systemPrompt))),
            contents = history.toList()
        )
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey == "MY_GEMINI_API_KEY_DEFAULT_VALUE" || apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            throw IllegalArgumentException("API Key not set. Please add it to Secrets panel.")
        }
        val result = RetrofitClient.service.generateContent(apiKey, request)
        if (result.error != null) {
            throw Exception(result.error.message ?: "API Error ${result.error.code}")
        }
        return result.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
    }
}
