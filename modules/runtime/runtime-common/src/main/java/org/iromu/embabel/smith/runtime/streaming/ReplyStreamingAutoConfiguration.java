/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.List;

import com.embabel.agent.api.common.Asyncer;
import com.embabel.agent.api.event.observation.AgentInstrumentation;
import com.embabel.agent.spi.AutoLlmSelectionCriteriaResolver;
import com.embabel.agent.spi.ToolDecorator;
import com.embabel.agent.spi.loop.ToolLoopFactory;
import com.embabel.agent.spi.support.LlmDataBindingProperties;
import com.embabel.agent.spi.support.LlmOperationsPromptsProperties;
import com.embabel.agent.spi.support.springai.ChatClientLlmOperations;
import com.embabel.agent.spi.validation.ValidationPromptGenerator;
import com.embabel.common.ai.converters.SchemaGeneratorCustomizer;
import com.embabel.common.ai.model.ModelProvider;
import com.embabel.common.textio.template.TemplateRenderer;
import com.embabel.common.util.EmbabelObjectMapperHolder;
import io.micrometer.observation.ObservationRegistry;
import jakarta.validation.Validator;

import org.springframework.ai.chat.client.ChatClientBuilderCustomizer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

// The product's reply-streaming switch: with embabel-smith.stream-replies=true the boot gets
// a reply-delta registry and a @Primary LlmOperations that streams the tokens of processes
// whose surface listens; without the property none of this exists and every run keeps the
// platform's blocking call.
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "embabel-smith", name = "stream-replies", havingValue = "true")
public class ReplyStreamingAutoConfiguration {

	/**
	 * The reply-delta sinks running surfaces register for their runs.
	 * @return the registry the streaming LlmOperations publishes to
	 */
	@Bean
	public TokenDeltaRegistry tokenDeltaRegistry() {
		return new TokenDeltaRegistry();
	}

	// The platform's own ChatClientLlmOperations is an unconditional @Service, so this is
	// a
	// second bean of the same type: @Primary makes every LlmOperations injection — the
	// platform services, the ranker, the decision services — resolve to the streaming
	// one.
	@Bean
	@Primary
	public ChatClientLlmOperations streamingChatClientLlmOperations(ModelProvider modelProvider,
			ToolDecorator toolDecorator, Validator validator, ValidationPromptGenerator validationPromptGenerator,
			TemplateRenderer templateRenderer, LlmDataBindingProperties llmDataBindingProperties,
			LlmOperationsPromptsProperties llmOperationsPromptsProperties, ApplicationContext applicationContext,
			AutoLlmSelectionCriteriaResolver autoLlmSelectionCriteriaResolver,
			EmbabelObjectMapperHolder objectMapperHolder, ObjectProvider<ObservationRegistry> observationRegistries,
			AgentInstrumentation agentInstrumentation, List<ChatClientBuilderCustomizer> chatClientBuilderCustomizers,
			List<SchemaGeneratorCustomizer> schemaGeneratorCustomizers, Asyncer asyncer,
			ToolLoopFactory toolLoopFactory,
			@Value("${embabel.agent.platform.streaming.use-legacy-streaming:false}") boolean useLegacyStreaming,
			TokenDeltaRegistry tokenDeltaRegistry) {
		// The platform's own bean takes its registry from a Kotlin default when no
		// observation bean exists; this method must state the same fallback itself.
		// The asyncer is wrapped so a process-less caller's thread scope reaches the
		// pool thread the platform runs its LLM call on (see ScopePropagatingAsyncer).
		return new StreamingChatClientLlmOperations(modelProvider, toolDecorator, validator, validationPromptGenerator,
				templateRenderer, llmDataBindingProperties, llmOperationsPromptsProperties, applicationContext,
				autoLlmSelectionCriteriaResolver, objectMapperHolder,
				observationRegistries.getIfAvailable(() -> ObservationRegistry.NOOP), agentInstrumentation,
				chatClientBuilderCustomizers, schemaGeneratorCustomizers,
				new ScopePropagatingAsyncer(asyncer, tokenDeltaRegistry), toolLoopFactory, useLegacyStreaming,
				tokenDeltaRegistry);
	}

}
