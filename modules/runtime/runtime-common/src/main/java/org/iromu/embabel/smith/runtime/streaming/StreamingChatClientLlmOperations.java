/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.List;

import com.embabel.agent.api.common.Asyncer;
import com.embabel.agent.api.event.LlmRequestEvent;
import com.embabel.agent.api.event.observation.AgentInstrumentation;
import com.embabel.agent.spi.AutoLlmSelectionCriteriaResolver;
import com.embabel.agent.spi.LlmService;
import com.embabel.agent.spi.ToolDecorator;
import com.embabel.agent.spi.loop.LlmMessageSender;
import com.embabel.agent.spi.loop.RequestAwareLlmMessageSender;
import com.embabel.agent.spi.loop.ToolLoopFactory;
import com.embabel.agent.spi.support.LlmDataBindingProperties;
import com.embabel.agent.spi.support.LlmOperationsPromptsProperties;
import com.embabel.agent.spi.support.springai.ChatClientLlmOperations;
import com.embabel.agent.spi.support.springai.SpringAiLlmService;
import com.embabel.agent.spi.validation.ValidationPromptGenerator;
import com.embabel.common.ai.converters.SchemaGeneratorCustomizer;
import com.embabel.common.ai.model.LlmOptions;
import com.embabel.common.ai.model.ModelProvider;
import com.embabel.common.textio.template.TemplateRenderer;
import com.embabel.common.util.EmbabelObjectMapperHolder;
import io.micrometer.observation.ObservationRegistry;
import jakarta.validation.Validator;

import org.springframework.ai.chat.client.ChatClientBuilderCustomizer;
import org.springframework.context.ApplicationContext;

/**
 * The platform's {@link ChatClientLlmOperations} with one seam changed: a model call
 * belonging to a process whose surface registered a reply sink — or a calling thread with
 * an open scope, the seam a process-less caller like the studio's build hears through —
 * streams its tokens and still hands the run one aggregated reply, so the run's result,
 * trace and tool loop are untouched. The bean exists only when {@code
 * embabel-smith.stream-replies} is on, and wraps only the calls that ask.
 *
 * @author Ivan Rodriguez
 */
public class StreamingChatClientLlmOperations extends ChatClientLlmOperations {

	private final TokenDeltaRegistry registry;

	StreamingChatClientLlmOperations(ModelProvider modelProvider, ToolDecorator toolDecorator, Validator validator,
			ValidationPromptGenerator validationPromptGenerator, TemplateRenderer templateRenderer,
			LlmDataBindingProperties llmDataBindingProperties,
			LlmOperationsPromptsProperties llmOperationsPromptsProperties, ApplicationContext applicationContext,
			AutoLlmSelectionCriteriaResolver autoLlmSelectionCriteriaResolver,
			EmbabelObjectMapperHolder objectMapperHolder, ObservationRegistry observationRegistry,
			AgentInstrumentation agentInstrumentation, List<ChatClientBuilderCustomizer> chatClientBuilderCustomizers,
			List<SchemaGeneratorCustomizer> schemaGeneratorCustomizers, Asyncer asyncer,
			ToolLoopFactory toolLoopFactory, boolean useLegacyStreaming, TokenDeltaRegistry registry) {
		super(modelProvider, toolDecorator, validator, validationPromptGenerator, templateRenderer,
				llmDataBindingProperties, llmOperationsPromptsProperties, applicationContext,
				autoLlmSelectionCriteriaResolver, objectMapperHolder, observationRegistry, agentInstrumentation,
				chatClientBuilderCustomizers, schemaGeneratorCustomizers, asyncer, toolLoopFactory, useLegacyStreaming);
		this.registry = registry;
	}

	@Override
	protected LlmMessageSender createMessageSender(LlmService<?> llmService, LlmOptions llmOptions,
			LlmRequestEvent<?> event) {
		var sender = super.createMessageSender(llmService, llmOptions, event);
		// Only a sender that carries the whole request — the platform's own is — can
		// stand
		// in for the streaming path; anything else keeps it untouched.
		if (!(sender instanceof RequestAwareLlmMessageSender requestAware)) {
			return sender;
		}
		// The platform's ranker and decision-service paths call this with no request
		// event; with no process to key a sink to, the call keeps its sender.
		if (event == null) {
			return sender;
		}
		boolean hasSink = this.registry.hasSink(event.getProcessId());
		// A process-less caller — the studio's build — hears its calls through its
		// thread's open scope.
		var scopeSink = hasSink ? null : this.registry.threadScope();
		boolean streaming = llmService.supportsStreaming();
		if ((!hasSink && (scopeSink == null)) || !streaming) {
			return sender;
		}
		try {
			var nativeSupport = (llmService instanceof SpringAiLlmService springAi) ? springAi.getNativeSupport()
					: null;
			return new StreamingPublishingMessageSender(requestAware, llmService.createMessageStreamer(llmOptions),
					event.getProcessId(), this.registry, nativeSupport, scopeSink);
		}
		catch (RuntimeException ex) {
			// A service that claims streaming but cannot build a streamer keeps the
			// blocking sender rather than losing the call.
			return sender;
		}
	}

}
