/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.lang.reflect.Constructor;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.embabel.agent.skills.script.DockerSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.PodmanSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.agent.tools.file.FileTools;
import org.graalvm.nativeimage.ImageInfo;
import org.iromu.embabel.smith.skill.graalpy.GraalPySkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

// Read from the Environment, not @ConditionalOnProperty: a native image decides conditional beans at build time.
@Configuration(proxyBeanMethods = false)
public class ScriptEngineConfig {

	/** Installs nothing, which is the default and Embabel's own behaviour. */
	public static final String NONE = "none";

	/** Runs a script as a spawned interpreter on the host, confined to the run root. */
	public static final String PROCESS = "process";

	/** Runs a script in a Docker container. */
	public static final String DOCKER = "docker";

	/** Runs a script in a Podman container. */
	public static final String PODMAN = "podman";

	/**
	 * Runs a script in this JVM with the embedded GraalJS interpreter — no Node, no
	 * GraalVM.
	 */
	public static final String GRAALJS = "graaljs";

	/**
	 * Runs a script in this JVM with the embedded GraalPy interpreter — no Python, no
	 * GraalVM. GraalPy has no native-image support, so this choice is refused in a native
	 * binary.
	 */
	public static final String GRAALPY = "graalpy";

	/** A list, not a set, so the refusal names the choices in a readable order. */
	public static final List<String> CHOICES = List.of(NONE, PROCESS, DOCKER, PODMAN, GRAALJS, GRAALPY);

	/**
	 * The property the script root comes from, read as a key rather than as a class: the
	 * addon is provided rather than compile, so a host without it resolves a blank value
	 * to its working directory, the rule the addon itself applies.
	 */
	public static final String RUN_ROOT_PROPERTY = "embabel-smith.tools.coding.root";

	/**
	 * How much one script call may hand over. Unset means
	 * {@link RecordingScriptExecutionEngine#DEFAULT_OUTPUT_CAP}; zero or less leaves
	 * output uncapped, which is the platform's own behaviour.
	 */
	public static final String OUTPUT_CAP_PROPERTY = "embabel-smith.tools.scripts.output-cap";

	/**
	 * The domains a {@code graaljs} script's {@code fetch} may reach, as a
	 * comma-separated list. Each domain matches itself and its subdomains. Unset installs
	 * no {@code fetch}, so the script has no network at all.
	 */
	public static final String FETCH_DOMAINS_PROPERTY = "embabel-smith.tools.scripts.fetch-domains";

	/**
	 * The platform's default timeout in the form its constructor takes: nanoseconds
	 * shifted left by one, because {@code Duration} is a Kotlin value class.
	 * {@code ScriptEnvironmentTest} pins that it still equals the platform's default.
	 */
	static final long PLATFORM_DEFAULT_TIMEOUT = (30L * 1_000_000_000L) << 1;

	/** The probe nobody has to name: the platform's own two availability checks. */
	private static final ContainerAvailability PLATFORM_CONTAINERS = new ContainerAvailability() {

		@Override
		public boolean dockerAvailable() {
			return DockerSkillScriptExecutionEngine.Companion.isDockerAvailable();
		}

		@Override
		public boolean podmanAvailable() {
			return PodmanSkillScriptExecutionEngine.Companion.isPodmanAvailable();
		}

	};

	@Bean
	public SkillScriptExecutionEngine skillScriptExecutionEngine(Environment environment,
			ObjectProvider<ContainerAvailability> containers, ScriptCallLog scriptCalls) {
		return recorded(
				choose(choice(environment), scriptRoot(environment),
						containers.getIfAvailable(() -> PLATFORM_CONTAINERS), fetchDomains(environment)),
				scriptCalls, outputCap(environment));
	}

	@Bean
	public ScriptCallLog scriptCallLog() {
		return new ScriptCallLog();
	}

	static SkillScriptExecutionEngine recorded(SkillScriptExecutionEngine engine, ScriptCallLog calls) {
		return recorded(engine, calls, RecordingScriptExecutionEngine.DEFAULT_OUTPUT_CAP);
	}

	static SkillScriptExecutionEngine recorded(SkillScriptExecutionEngine engine, ScriptCallLog calls, int outputCap) {
		return (engine == NoOpExecutionEngine.INSTANCE) ? engine
				: new RecordingScriptExecutionEngine(engine, calls, outputCap);
	}

	/**
	 * How much one script call may hand over, as the boot wrote it.
	 * @param environment the boot's environment
	 * @return the configured ceiling, or the default when unset
	 */
	static int outputCap(Environment environment) {
		return environment
			.getProperty(OUTPUT_CAP_PROPERTY, Integer.class, RecordingScriptExecutionEngine.DEFAULT_OUTPUT_CAP)
			.intValue();
	}

	/**
	 * The domains a graaljs script's fetch may reach, as the boot wrote them.
	 * @param environment the boot's environment
	 * @return the domains, empty when unset so that no fetch is installed
	 */
	static Set<String> fetchDomains(Environment environment) {
		String configured = environment.getProperty(FETCH_DOMAINS_PROPERTY, "").trim();
		if (configured.isEmpty()) {
			return Set.of();
		}
		return Arrays.stream(configured.split(","))
			.map((d) -> d.trim())
			.filter((d) -> !d.isEmpty())
			.collect(Collectors.toUnmodifiableSet());
	}

	public static SkillScriptExecutionEngine underlying(SkillScriptExecutionEngine engine) {
		return (engine instanceof RecordingScriptExecutionEngine recording) ? recording.delegate() : engine;
	}

	static SkillScriptExecutionEngine choose(String choice, String root, ContainerAvailability containers,
			Set<String> fetchDomains) {
		return switch (choice) {
			case NONE -> NoOpExecutionEngine.INSTANCE;
			case PROCESS -> hostEngine(root);
			case DOCKER ->
				confinedIn(containers::dockerAvailable, DOCKER, root, DockerSkillScriptExecutionEngine::confinedTo);
			case PODMAN ->
				confinedIn(containers::podmanAvailable, PODMAN, root, PodmanSkillScriptExecutionEngine::confinedTo);
			case GRAALJS -> graaljsEngine(root, fetchDomains);
			case GRAALPY -> graalpyEngine(root);
			default -> throw new IllegalStateException(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY + "='" + choice
					+ "' names no script engine. The choices are " + CHOICES
					+ ". Nothing was installed, and an unrecognised value is refused rather than read as '" + NONE
					+ "', because a typo that fell through would look like a run that was never asked to execute anything.");
		};
	}

	// Reflection: no public constructor takes a confined root and inheritance-off
	// together.
	static SkillScriptExecutionEngine hostEngine(String root) {
		try {
			Constructor<?> declared = ProcessSkillScriptExecutionEngine.class.getDeclaredConstructor(long.class,
					Set.class, Map.class, Map.class, boolean.class, Set.class, FileTools.class);
			declared.setAccessible(true);
			return (SkillScriptExecutionEngine) declared.newInstance(PLATFORM_DEFAULT_TIMEOUT,
					EnumSet.allOf(ScriptLanguage.class),
					ProcessSkillScriptExecutionEngine.Companion.getDefaultInterpreters(), Map.of(), Boolean.FALSE,
					ProcessSkillScriptExecutionEngine.Companion.getSAFE_ENV_ALLOWLIST(), FileTools.readWrite(root));
		}
		catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
			throw new IllegalStateException(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY + "='" + PROCESS
					+ "' asks for scripts"
					+ " to run on the host with the host's environment withheld, and this platform version offers no"
					+ " constructor that takes a root and that switch together. Refusing rather than falling back to"
					+ " the platform's own factory: that one leaves inheritance on, and a script that ran with every"
					+ " variable this JVM holds after being promised the allowlist would report the promise as kept.",
					ex);
		}
	}

	static SkillScriptExecutionEngine graaljsEngine(String root, Set<String> fetchDomains) {
		return new GraalJsSkillScriptExecutionEngine(GraalJsSkillScriptExecutionEngine.DEFAULT_TIMEOUT_MILLIS,
				GraalJsSkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, Paths.get(root), fetchDomains);
	}

	static SkillScriptExecutionEngine graalpyEngine(String root) {
		if (ImageInfo.inImageCode()) {
			throw new IllegalStateException(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY + "='" + GRAALPY
					+ "' asks for scripts"
					+ " to run in the embedded GraalPy interpreter, and GraalPy has no native-image support: this is"
					+ " a native binary, so no Python language was ever compiled into it. Refusing rather than"
					+ " installing an engine whose first script would fail.");
		}
		return new GraalPySkillScriptExecutionEngine(GraalPySkillScriptExecutionEngine.DEFAULT_TIMEOUT_MILLIS,
				GraalPySkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
				GraalPySkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
				GraalPySkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, Paths.get(root));
	}

	/**
	 * The selection as written, or {@value #NONE} when the boot never mentioned it.
	 * @param environment the boot's environment
	 * @return the trimmed, lower-cased value
	 */
	private static String choice(Environment environment) {
		return environment.getProperty(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY, NONE).trim().toLowerCase(Locale.ROOT);
	}

	static String scriptRoot(Environment environment) {
		String configured = environment.getProperty(RUN_ROOT_PROPERTY, "").trim();
		var base = configured.isEmpty() ? Paths.get(System.getProperty("user.dir")) : Paths.get(configured);
		return base.toAbsolutePath().normalize().toString();
	}

	private static SkillScriptExecutionEngine confinedIn(BooleanSupplier available, String engine, String root,
			Function<String, SkillScriptExecutionEngine> factory) {
		if (!available.getAsBoolean()) {
			throw new IllegalStateException(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY + "='" + engine
					+ "' asks for skill scripts" + " to run in " + engine
					+ ", and this host cannot run containers. Refusing rather than falling back"
					+ " to the host: the isolation is the reason the choice was made, and a script that ran here after"
					+ " being promised a container would report the promise as kept.");
		}
		return factory.apply(root);
	}

	/**
	 * The platform exposes no observable "no daemon" state, so availability is probed
	 * before an engine is built.
	 */
	public interface ContainerAvailability {

		/**
		 * Whether this host can invoke Docker.
		 * @return {@code true} when a Docker container could be started
		 */
		boolean dockerAvailable();

		/**
		 * Whether this host can invoke Podman.
		 * @return {@code true} when a Podman container could be started
		 */
		boolean podmanAvailable();

	}

}
