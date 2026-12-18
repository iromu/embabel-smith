package org.iromu.embabel.smith.admin.client;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AdminClientAutoConfigurationTest {

	private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(AdminClientAutoConfiguration.class));

	@Nested
	class WithoutTheFlag {

		@Test
		void aHostThatDoesNotEnableTheClientExposesNothing() {
			runner.run(context -> assertThat(context).doesNotHaveBean(RunLedger.class)
				.doesNotHaveBean(RunListingService.class)
				.doesNotHaveBean(AdminRunsController.class)
				.doesNotHaveBean(AdminRunPusher.class)
				.doesNotHaveBean(AdminClientProperties.class));
		}

	}

	@Nested
	class WithTheFlag {

		@Test
		void anEnabledHostRegistersTheWholeClient() {
			runner.withPropertyValues("embabel-smith.admin-client.enabled=true")
				.run(context -> assertThat(context).hasSingleBean(RunLedger.class)
					.hasSingleBean(RunListingService.class)
					.hasSingleBean(AdminRunsController.class)
					.hasSingleBean(AdminRunPusher.class));
		}

		@Test
		void thePushBeanIsRegisteredWhateverTheServerUrlSays() {
			runner.withPropertyValues("embabel-smith.admin-client.enabled=true").run(context -> {
				assertThat(context).hasSingleBean(AdminRunPusher.class);
				// Pull-only: no URL configured, the pusher holds no scheduling switch.
				var pusher = context.getBean(AdminRunPusher.class);
				pusher.start();
				pusher.close();
			});
		}

		@Test
		void anUnsetRuntimeIdDefaultsToTheAppNameAndPort() {
			runner
				.withPropertyValues("embabel-smith.admin-client.enabled=true", "spring.application.name=runtime-a2a",
						"server.port=18090")
				.run(context -> assertThat(context.getBean(AdminClientProperties.class).getRuntimeId())
					.isEqualTo("runtime-a2a:18090"));
		}

		@Test
		void anExplicitRuntimeIdWinsOverTheDefault() {
			runner
				.withPropertyValues("embabel-smith.admin-client.enabled=true", "spring.application.name=runtime-a2a",
						"server.port=18090", "embabel-smith.admin-client.runtime-id=my-own")
				.run(context -> assertThat(context.getBean(AdminClientProperties.class).getRuntimeId())
					.isEqualTo("my-own"));
		}

		@Test
		void aHostWithNoAppNameStaysIdLess() {
			runner.withPropertyValues("embabel-smith.admin-client.enabled=true")
				.run(context -> assertThat(context.getBean(AdminClientProperties.class).getRuntimeId()).isEmpty());
		}

		@Test
		void theDefaultSelfUrlIsTheAppsOwnAddressOnItsPort() {
			var environment = new MockEnvironment().withProperty("server.port", "18090");

			assertThat(AdminClientAutoConfiguration.defaultSelfUrl(environment)).isEqualTo("http://localhost:18090");
		}

	}

}
