package com.pfaPrjt.services.assistant.controller;

import java.net.URI;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.assistant.dto.AssistantDtos.AskRequest;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.ConversationDetail;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.ConversationSummary;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.CreateConversationRequest;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.ExchangeResponse;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.PageResponse;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.RenameConversationRequest;
import com.pfaPrjt.services.assistant.service.ConversationService;
import com.pfaPrjt.services.assistant.service.QuestionService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * The caller's own conversations with the assistant. Every endpoint needs {@code assistant:use};
 * the owner is always the token's {@code sub}, never a value from the request.
 */
@RestController
@RequestMapping("/api/v1/assistant/conversations")
@PreAuthorize("hasAuthority('assistant:use')")
public class ConversationController {

    private final ConversationService conversations;
    private final QuestionService questions;

    public ConversationController(ConversationService conversations, QuestionService questions) {
        this.conversations = conversations;
        this.questions = questions;
    }

    @PostMapping
    public ResponseEntity<ConversationSummary> create(@Valid @RequestBody(required = false) CreateConversationRequest body,
            @AuthenticationPrincipal Jwt jwt) {
        ConversationSummary created = conversations.create(userId(jwt), body == null ? null : body.title());
        return ResponseEntity.created(URI.create("/api/v1/assistant/conversations/" + created.id())).body(created);
    }

    /** Most recently active first. */
    @GetMapping
    public PageResponse<ConversationSummary> list(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, @AuthenticationPrincipal Jwt jwt) {
        return conversations.list(userId(jwt), PageRequest.of(page, size));
    }

    /** The conversation with all its messages and cited sources. */
    @GetMapping("/{id}")
    public ConversationDetail get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return conversations.get(userId(jwt), id);
    }

    @PatchMapping("/{id}")
    public ConversationSummary rename(@PathVariable UUID id, @Valid @RequestBody RenameConversationRequest body,
            @AuthenticationPrincipal Jwt jwt) {
        return conversations.rename(userId(jwt), id, body.title());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        conversations.delete(userId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    /** Asks a question; returns the stored question and answer with its sources. */
    @PostMapping("/{id}/messages")
    public ResponseEntity<ExchangeResponse> ask(@PathVariable UUID id, @Valid @RequestBody AskRequest body,
            @AuthenticationPrincipal Jwt jwt) {
        ExchangeResponse exchange = questions.ask(userId(jwt), jwt.getTokenValue(), id, body);
        return ResponseEntity.status(201).body(exchange);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
