package com.example.aimigration.assistant;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A deterministic ChatModel: it records every prompt and answers from a script.
 * Since Spring AI 2.0 a ChatModel never runs tools itself, so a scripted tool call
 * proves that ChatClient's ToolCallingAdvisor drives the loop.
 */
final class ScriptedChatModel implements ChatModel {

    private final Deque<AssistantMessage> script = new ArrayDeque<>();
    private final List<Prompt> prompts = new ArrayList<>();

    ScriptedChatModel thenText(String text) {
        script.add(new AssistantMessage(text));
        return this;
    }

    ScriptedChatModel thenToolCall(String toolName, String argumentsJson) {
        var call = new AssistantMessage.ToolCall("call-" + (script.size() + 1), "function", toolName, argumentsJson);
        script.add(AssistantMessage.builder().toolCalls(List.of(call)).build());
        return this;
    }

    List<Prompt> prompts() {
        return prompts;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        AssistantMessage next = script.poll();
        if (next == null) {
            throw new IllegalStateException("The test did not script a reply for call " + prompts.size());
        }
        return new ChatResponse(List.of(new Generation(next)));
    }

    /**
     * ChatClient copies the model's options and attaches tools only when they are
     * ToolCallingChatOptions. The interface default returns plain ChatOptions, which
     * would make ChatClient drop the tools silently.
     */
    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().build();
    }
}
