/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.embabel.agent.skills.script.DockerSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.PodmanSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.graalpy.GraalPySkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;
import org.iromu.embabel.smith.tools.coding.RunRoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class ScriptEngineConfigTest {

	/**
	 * The pattern a {@code embabel-smith.tools.*} key looks like wherever it is written.
	 * The bare {@code smith.tools.} spelling stays in the alternation on purpose: a key
	 * left in the old form must surface here as an unexpected key, not read as nothing.
	 */
	private static final Pattern TOOL_KEY = Pattern.compile("(?:embabel-)?smith\\.tools\\.[A-Za-z0-9._-]*[A-Za-z0-9]");

	@TempDir
	Path tmp;

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(ScriptEngineConfig.class);

	@Test
	void nothingSelectedInstallsTheEngineThatClaimsNothing() {
		this.runner.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, false))
			.run((context) -> {
				assertThat(context).hasSingleBean(SkillScriptExecutionEngine.class);
				assertThat(context.getBean(SkillScriptExecutionEngine.class)).isSameAs(NoOpExecutionEngine.INSTANCE);
				assertThat(context.getBean(SkillScriptExecutionEngine.class).supportedLanguages())
					.as("the quantity that decides whether a script becomes a tool")
					.isEmpty();
			});
	}

	@Test
	void processIsThePlatformsOwnProcessEngine() {
		choosing(ScriptEngineConfig.PROCESS)
			.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, false))
			.run((context) -> assertThat(
					ScriptEngineConfig.underlying(context.getBean(SkillScriptExecutionEngine.class)))
				.as("the boot records its calls, which is a wrapper and not an engine, so the claim is about what is"
						+ " underneath it")
				.isInstanceOf(ProcessSkillScriptExecutionEngine.class));
	}

	@Test
	void dockerIsThePlatformsOwnDockerEngineWhereTheHostCanRunContainers() {
		choosing(ScriptEngineConfig.DOCKER)
			.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(true, false))
			.run((context) -> assertThat(
					ScriptEngineConfig.underlying(context.getBean(SkillScriptExecutionEngine.class)))
				.isInstanceOf(DockerSkillScriptExecutionEngine.class));
	}

	@Test
	void podmanIsThePlatformsOwnPodmanEngineWhereTheHostCanRunContainers() {
		choosing(ScriptEngineConfig.PODMAN)
			.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, true))
			.run((context) -> assertThat(
					ScriptEngineConfig.underlying(context.getBean(SkillScriptExecutionEngine.class)))
				.isInstanceOf(PodmanSkillScriptExecutionEngine.class));
	}

	@Test
	void graaljsIsTheSharedModulesInJvmEngine() {
		choosing(ScriptEngineConfig.GRAALJS)
			.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, false))
			.run((context) -> {
				SkillScriptExecutionEngine installed = ScriptEngineConfig
					.underlying(context.getBean(SkillScriptExecutionEngine.class));
				assertThat(installed).isInstanceOf(GraalJsSkillScriptExecutionEngine.class);
				assertThat(installed.supportedLanguages())
					.as("the language the engine claims is what turns a spec's JavaScript into an offered tool")
					.containsExactly(ScriptLanguage.JAVASCRIPT);
			});
	}

	@Test
	void graalpyIsTheSharedModulesInJvmEngine() {
		choosing(ScriptEngineConfig.GRAALPY)
			.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, false))
			.run((context) -> {
				SkillScriptExecutionEngine installed = ScriptEngineConfig
					.underlying(context.getBean(SkillScriptExecutionEngine.class));
				assertThat(installed).isInstanceOf(GraalPySkillScriptExecutionEngine.class);
				assertThat(installed.supportedLanguages())
					.as("the language the engine claims is what turns a spec's Python into an offered tool")
					.containsExactly(ScriptLanguage.PYTHON);
			});
	}

	@Test
	void aContainerChoiceTheHostCannotRunRefusesAtStartUpRatherThanFallingBack() {
		AtomicReference<Throwable> startup = new AtomicReference<>();
		choosing(ScriptEngineConfig.DOCKER)
			.withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, false))
			.run((context) -> startup.set(context.getStartupFailure()));

		assertThat(startup.get()).as("the boot failed rather than installing something else").isNotNull();
		assertThat(messageOf(startup.get())).contains(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY, ScriptEngineConfig.DOCKER,
				"falling back");
	}

	@Test
	void aContainerChoiceRefusesBeforeAnyEngineIsConstructed() {
		ScriptEngineConfig.ContainerAvailability nowhere = containers(false, false);
		refuses(ScriptEngineConfig.DOCKER, nowhere);
		refuses(ScriptEngineConfig.PODMAN, nowhere);
		// The direction that says each container choice asks its own probe rather than
		// the other one's: a host with Docker and without Podman must not satisfy
		// `podman`, and one with Podman and without Docker must not satisfy `docker`. A
		// probe wired to the wrong daemon would otherwise pass as working wherever both
		// daemons exist.
		refuses(ScriptEngineConfig.PODMAN, containers(true, false));
		refuses(ScriptEngineConfig.DOCKER, containers(false, true));
		// The control: the same call against a host that can run containers does install
		// the engine, so the refusals above are the probe answering and not an
		// unconditional rejection of containers.
		assertThat(ScriptEngineConfig.choose(ScriptEngineConfig.DOCKER, this.tmp.toString(), containers(true, false),
				Set.of()))
			.isInstanceOf(DockerSkillScriptExecutionEngine.class);
	}

	@Test
	void anUnrecognisedValueRefusesRatherThanReadingAsNone() {
		AtomicReference<Throwable> startup = new AtomicReference<>();
		choosing("proccess").withBean(ScriptEngineConfig.ContainerAvailability.class, () -> containers(false, false))
			.run((context) -> startup.set(context.getStartupFailure()));

		assertThat(startup.get()).as("a typo is not the same as never having asked").isNotNull();
		String message = messageOf(startup.get());
		assertThat(message).contains(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY, "proccess");
		assertThat(ScriptEngineConfig.CHOICES).as("and it names what the choices actually are")
			.allMatch((choice) -> message.contains(choice));
	}

	@Test
	void theScriptRootIsTheValueTheFileToolsConfineto() {
		String configured = this.tmp.resolve("work").toString();
		Environment rootSet = environmentWith(ScriptEngineConfig.RUN_ROOT_PROPERTY, configured);
		Environment rootUnset = environmentWith(ScriptEngineConfig.RUN_ROOT_PROPERTY, "");
		assertThat(ScriptEngineConfig.scriptRoot(rootSet)).isEqualTo(RunRoot.of(configured).path().toString());
		assertThat(ScriptEngineConfig.scriptRoot(rootUnset)).as("a blank value takes the addon's own default")
			.isEqualTo(RunRoot.of(null).path().toString());
	}

	@Test
	void theFetchDomainsAreTheCommaSeparateListWithBlanksDropped() {
		Environment withDomains = environmentWith(ScriptEngineConfig.FETCH_DOMAINS_PROPERTY,
				" api.example.com ,, example.org ");
		assertThat(ScriptEngineConfig.fetchDomains(withDomains)).containsExactlyInAnyOrder("api.example.com",
				"example.org");
		assertThat(ScriptEngineConfig.fetchDomains(environmentWith(ScriptEngineConfig.FETCH_DOMAINS_PROPERTY, "")))
			.as("an unset list installs no fetch at all, so the script has no network")
			.isEmpty();
	}

	@Test
	void theToolKeysThisModuleReadsAreExactlyThePinnedOnes() throws IOException {
		Path sources = Path.of("src/main/java");
		assertThat(sources).as("the scan reads this module's own main sources").isDirectory();
		final Set<String> found;
		try (Stream<Path> files = Files.walk(sources)) {
			found = files.filter((file) -> file.toString().endsWith(".java"))
				.map(this::keysIn)
				.flatMap(Set::stream)
				.collect(Collectors.toUnmodifiableSet());
		}
		assertThat(found)
			.as("every key this module reads is one of these, and each of these binds (see the cases above)")
			.containsExactlyInAnyOrder(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY, ScriptEngineConfig.RUN_ROOT_PROPERTY,
					ScriptEngineConfig.OUTPUT_CAP_PROPERTY, ScriptEngineConfig.FETCH_DOMAINS_PROPERTY);
		assertThat(found)
			.as("nothing here is shaped like an addon group switch, whose boot report would otherwise own it")
			.noneMatch((key) -> key.endsWith(".enabled"));
	}

	/**
	 * A boot with the switch set.
	 * @param value the value the operator wrote
	 * @return the runner, still needing a container probe
	 */
	private ApplicationContextRunner choosing(String value) {
		return this.runner.withPropertyValues(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY + "=" + value);
	}

	private static ScriptEngineConfig.ContainerAvailability containers(boolean docker, boolean podman) {
		return new ScriptEngineConfig.ContainerAvailability() {

			@Override
			public boolean dockerAvailable() {
				return docker;
			}

			@Override
			public boolean podmanAvailable() {
				return podman;
			}
		};
	}

	private static String messageOf(Throwable failure) {
		Throwable deepest = failure;
		while (deepest.getCause() != null && deepest.getCause() != deepest) {
			deepest = deepest.getCause();
		}
		return String.valueOf(deepest.getMessage());
	}

	/**
	 * Selecting a container this host cannot run, straight at the selector.
	 * @param engine the value that asked for the container
	 * @param containers the probe that says it cannot
	 */
	private static void refuses(String engine, ScriptEngineConfig.ContainerAvailability containers) {
		try {
			ScriptEngineConfig.choose(engine, System.getProperty("user.dir"), containers, Set.of());
			fail("nothing refused " + engine + "; a choice the host cannot run installed an engine anyway");
		}
		catch (IllegalStateException ex) {
			assertThat(ex.getMessage()).contains(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY, engine);
		}
	}

	private static Environment environmentWith(String key, String value) {
		MockEnvironment environment = new MockEnvironment();
		environment.setProperty(key, value);
		return environment;
	}

	/**
	 * Every {@code embabel-smith.tools.*} key one source file mentions.
	 * @param file the file to read
	 * @return the keys
	 */
	private Set<String> keysIn(Path file) {
		try {
			Matcher matcher = TOOL_KEY.matcher(Files.readString(file));
			return matcher.results().map((result) -> result.group()).collect(Collectors.toUnmodifiableSet());
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
