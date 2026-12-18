package org.iromu.embabel.smith.runtime;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.api.common.ranking.Ranking;
import com.embabel.agent.api.common.ranking.Rankings;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.Goal;
import org.iromu.embabel.smith.runtime.core.IngestedSource;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// The goal chooseGoal returns is the goal the run receives: run hands it to the platform
// and records it in the trace. The Ranker double is a Mockito mock because Java cannot
// express the interface's Kotlin intersection bound (T : Named & Described) in a
// hand-written implementation.
class AgentSpecRunServiceGoalChoiceTest {

	private static final Goal FIX_BUG = Goal.createInstance("files a bug report", String.class, "fixBug");

	private static final Goal EXPLAIN = Goal.createInstance("explains a topic", String.class, "explainDone");

	// The source's goals as the run sees them: the two packs, and the deployed agent
	// whose goals the ranker ranks.
	private static IngestedSource twoGoals() {
		var agent = mock(Agent.class);
		when(agent.getGoals()).thenReturn(Set.of(FIX_BUG, EXPLAIN));
		return new IngestedSource(null,
				List.of(pack("fixBug", "files a bug report"), pack("explainDone", "explains a topic")), List.of(),
				agent, null);
	}

	private static AgentSpec pack(String goalName, String description) {
		return new AgentSpec(null, GoalStepSpec.exportedGoal(goalName, description, "String"), List.of(), List.of());
	}

	// A stub that honors the rankables it is handed and answers in a fixed order.
	private static Ranker rankerOrderingBy(String... order) {
		var ranker = mock(Ranker.class);
		when(ranker.<Goal>rank(any(), any(), any())).thenAnswer(invocation -> {
			Collection<Goal> rankables = invocation.getArgument(2);
			var ranked = List.of(order)
				.stream()
				.map((name) -> rankables.stream().filter((g) -> name.equals(g.getName())).findFirst().orElseThrow())
				.map((g) -> new Ranking<>(g, 0.9))
				.toList();
			return new Rankings<>(ranked);
		});
		return ranker;
	}

	@Nested
	class WhenTheRunNamesNoGoal {

		@Test
		void runsTheTopRankedGoal() {
			var service = new AgentSpecRunService(null, rankerOrderingBy("explainDone", "fixBug"));

			assertThat(service.chooseGoal(twoGoals(), null, "explain this topic")).isEqualTo("explainDone");
		}

	}

	@Nested
	class WhenTheRunNamesAGoal {

		@Test
		void theNamedGoalIsNeverRankedOver() {
			var ranker = rankerOrderingBy("fixBug", "explainDone");
			var service = new AgentSpecRunService(null, ranker);

			assertThat(service.chooseGoal(twoGoals(), "explainDone", "any message")).isEqualTo("explainDone");
			verifyNoInteractions(ranker);
		}

	}

	@Nested
	class WithoutARanker {

		@Test
		void theMultiGoalRefusalStillFires() {
			var service = new AgentSpecRunService(null);

			assertThatThrownBy(() -> service.chooseGoal(twoGoals(), null, "explain this topic"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("The source exports multiple goals: [fixBug, explainDone]. Name one explicitly to run it.");
		}

	}

}
