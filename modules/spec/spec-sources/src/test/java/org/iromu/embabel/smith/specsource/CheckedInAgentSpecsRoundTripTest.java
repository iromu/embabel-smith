package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class CheckedInAgentSpecsRoundTripTest {

	@Test
	void everyCheckedInDefinitionSurvivesAWriteReadRoundTrip(@TempDir Path tmp) throws Exception {
		for (Path pack : checkedInDefinitions()) {
			AgentSpec original = new AgentSpecReader().read(pack);
			AgentSpec readBack = new AgentSpecReader()
				.read(new AgentSpecWriter().write(original, tmp.resolve(specName(pack))));
			assertThat(readBack).as(specName(pack)).isEqualTo(original);
		}
	}

	@Test
	void theScanActuallyFindsTheKnownExamples() {
		// The guard against a vacuous pass above: if the locator found nothing, or found
		// only one directory, the loop would report success having checked nothing.
		List<String> names = checkedInDefinitions().stream().map(CheckedInAgentSpecsRoundTripTest::specName).toList();

		assertThat(names).contains("explainer", "reference-heavy", "arithmetic");
		assertThat(names).anyMatch((n) -> n.startsWith("coding-agent/"));
		assertThat(names).anyMatch((n) -> n.startsWith("skill-first-agent/"));
	}

	private static List<Path> checkedInDefinitions() {
		Path root = agentSpecsRoot();
		try (Stream<Path> walk = Files.walk(root, 3)) {
			return walk.filter(Files::isDirectory)
				.filter((d) -> Files.isRegularFile(d.resolve("manifest.yml")))
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not walk " + root, ex);
		}
	}

	/**
	 * Walks up from the module working directory; a fixed relative path would break under
	 * Maven.
	 */
	private static Path agentSpecsRoot() {
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			Path candidate = dir.resolve("agent-specs");
			if (Files.isDirectory(candidate.resolve("explainer"))) {
				return candidate;
			}
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs directory");
	}

	private static String specName(Path pack) {
		return agentSpecsRoot().relativize(pack).toString().replace('\\', '/');
	}

}
