package org.iromu.embabel.smith.admin.client;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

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

	}

}
