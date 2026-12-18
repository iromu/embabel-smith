package org.iromu.embabel.smith.admin.client;

import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminRunsControllerTest {

	@Nested
	class TheEntryShape {

		@Test
		void theListingEndpointServesTheRunsInEntryShape() throws Exception {
			var entry = new RunEntry("run-1", "the-goal", RunStatus.RUNNING, Instant.parse("2026-12-13T10:00:00Z"),
					null);
			var service = mock(RunListingService.class);
			when(service.listing()).thenReturn(List.of(entry));

			MockMvc mockMvc = mockMvcServing(service);

			mockMvc.perform(get("/api/admin/runs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].runId").value("run-1"))
				.andExpect(jsonPath("$[0].goal").value("the-goal"))
				.andExpect(jsonPath("$[0].status").value("RUNNING"))
				.andExpect(jsonPath("$[0].startedAt").value("2026-12-13T10:00:00Z"));
		}

	}

	@Nested
	class TheRefusalReason {

		@Test
		void aRefusedEntryCarriesItsReasonOnTheWire() throws Exception {
			var entry = new RunEntry("run-1", "cliDone", RunStatus.REFUSED, Instant.parse("2026-12-13T10:00:00Z"),
					"Run blocked by trust tier");
			var service = mock(RunListingService.class);
			when(service.listing()).thenReturn(List.of(entry));

			MockMvc mockMvc = mockMvcServing(service);

			mockMvc.perform(get("/api/admin/runs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].status").value("REFUSED"))
				.andExpect(jsonPath("$[0].refusalReason").value("Run blocked by trust tier"));
		}

	}

	@Nested
	class TheRecordedSteps {

		@Test
		void theStepsEndpointServesTheStepsOneRunRecorded() throws Exception {
			var service = mock(RunListingService.class);
			when(service.stepsFor("run-1"))
				.thenReturn(List.of(new TraceRecord.StepRecord("compute", "completed", 10L, null)));

			MockMvc mockMvc = mockMvcServing(service);

			mockMvc.perform(get("/api/admin/runs/run-1/steps"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("compute"))
				.andExpect(jsonPath("$[0].status").value("completed"));
		}

	}

	private static MockMvc mockMvcServing(RunListingService service) {
		return MockMvcBuilders.standaloneSetup(new AdminRunsController(service))
			.setMessageConverters(new JacksonJsonHttpMessageConverter())
			.build();
	}

}
