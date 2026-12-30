/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.docs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.iromu.embabel.smith.builder.blueprint.BusinessProcessDiscovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the document upload: a picked folder's documents materialize under
 * the returned path and read back through the discovery loader, every non-document is set
 * aside with a reason instead of aborting the upload, and untrusted relative paths
 * (traversal, absolute) are refused without anything being written outside the upload
 * directory.
 */
class DocsUploadControllerTest {

	private final DocsUploadController controller = new DocsUploadController();

	// Every test that uploads leaves its directory behind unless it is released here; the
	// production
	// path releases them at shutdown, and the test path must not litter the temp root
	// either.
	@AfterEach
	void releaseUploads() {
		controller.deleteUploads();
	}

	private static MockMultipartFile raw(String filename, String content) {
		return new MockMultipartFile("files", filename, "text/markdown", content.getBytes());
	}

	private static UploadDocsResponse upload(DocsUploadController controller, MockMultipartFile... parts) {
		return controller.upload(parts);
	}

	@Nested
	class UploadingDocuments {

		@Test
		void aPickedFolderLandsWholeAndReadsBackThroughDiscovery() throws IOException {
			UploadDocsResponse response = upload(controller, raw("process/overview.md", "The overview."),
					raw("process/steps/intake.txt", "The intake steps."), raw("process/notes.markdown", "Notes."));

			assertThat(response.ok()).isTrue();
			assertThat(response.error()).isNull();
			// The upload's own list keeps the order the parts arrived in.
			assertThat(response.docs()).extracting(UploadDocsResponse.Doc::name)
				.containsExactly("process/overview.md", "process/steps/intake.txt", "process/notes.markdown");
			assertThat(response.docs().get(0).chars()).isEqualTo("The overview.".length());
			assertThat(response.rejected()).isEmpty();

			// The contract the rest of the flow rests on: the returned path is a
			// directory the discovery
			// loader reads the same documents back from.
			BusinessProcessDiscovery.DiscoverResult result = new BusinessProcessDiscovery().load(response.path(), null);
			assertThat(result.docs().keySet()).containsExactlyInAnyOrder("process/notes.markdown",
					"process/overview.md", "process/steps/intake.txt");
			assertThat(result.docs().get("process/steps/intake.txt")).isEqualTo("The intake steps.");
		}

		@Test
		void aNonDocumentIsSetAsideWithItsReasonAndTheUploadStillArrives() {
			UploadDocsResponse response = upload(controller, raw("overview.md", "The overview."),
					raw("steps.py", "print('not a document')"), raw("plan.yml", "steps: []"));

			assertThat(response.ok()).isTrue();
			assertThat(response.docs()).extracting(UploadDocsResponse.Doc::name).containsExactly("overview.md");
			assertThat(response.rejected()).extracting(UploadDocsResponse.Rejected::name)
				.containsExactly("steps.py", "plan.yml");
			assertThat(response.rejected().get(0).reason()).contains("Not a document");
		}

		@Test
		void anUploadOfNothingButNonDocumentsFailsNamingWhatWasSetAside() {
			UploadDocsResponse response = upload(controller, raw("steps.py", "print('x')"), raw("data.json", "{}"));

			assertThat(response.ok()).isFalse();
			assertThat(response.path()).isNull();
			assertThat(response.error()).contains("No document files").contains("steps.py").contains("data.json");
		}

		@Test
		void anEmptyUploadIsRefused() {
			UploadDocsResponse response = upload(controller);

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).isEqualTo("No files received.");
		}

		@Test
		void aPartWithoutAFilenameIsSetAside() {
			MockMultipartFile nameless = new MockMultipartFile("files", "", null, "orphan".getBytes());

			UploadDocsResponse response = upload(controller, nameless, raw("overview.md", "The overview."));

			assertThat(response.ok()).isTrue();
			assertThat(response.rejected()).hasSize(1);
			assertThat(response.rejected().get(0).reason()).contains("no usable filename");
		}

		@Test
		void anOversizedFolderIsRefusedByTheGuardWithACountedReason() {
			List<MockMultipartFile> parts = new ArrayList<>();
			for (int i = 0; i < 401; i++) {
				parts.add(raw("doc-" + i + ".md", "Body."));
			}

			UploadDocsResponse response = upload(controller, parts.toArray(MockMultipartFile[]::new));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("401").contains("cap of 400");
		}

	}

	@Nested
	class GuardingTheUploadDirectory {

		@Test
		void aTraversalPathIsRefusedAndNothingIsWrittenOutsideTheRoot() throws IOException {
			UploadDocsResponse escaped = upload(controller, raw("../escape.md", "escaped."),
					raw("inside.md", "inside."));

			assertThat(escaped.ok()).isTrue();
			assertThat(escaped.docs()).extracting(UploadDocsResponse.Doc::name).containsExactly("inside.md");
			assertThat(escaped.rejected()).hasSize(1);
			assertThat(escaped.rejected().get(0).reason()).contains("escapes the upload directory");

			Path root = Path.of(escaped.path());
			assertThat(root.resolve("../escape.md").normalize()).doesNotExist();
		}

		@Test
		void anAbsolutePathIsRefused() {
			UploadDocsResponse response = upload(controller, raw("/tmp/embabel-smith-evil.md", "escaped."));

			assertThat(response.ok()).isFalse();
			assertThat(response.rejected()).isEmpty();
			assertThat(response.error()).contains("escapes the upload directory").contains("No document files");
		}

	}

	@Nested
	class ReleasingTheUploads {

		@Test
		void shutdownRemovesEveryUploadDirectory() throws IOException {
			UploadDocsResponse first = upload(controller, raw("a.md", "A."));
			UploadDocsResponse second = upload(controller, raw("folder/b.txt", "B."));
			Path firstRoot = Path.of(first.path());
			Path secondRoot = Path.of(second.path());
			assertThat(firstRoot).exists();
			assertThat(secondRoot).exists();

			controller.deleteUploads();

			assertThat(firstRoot).doesNotExist();
			assertThat(secondRoot).doesNotExist();
		}

		@Test
		void concurrentUploadsAreAllTrackedAndReleased() throws Exception {
			List<UploadDocsResponse> responses = Collections.synchronizedList(new ArrayList<>());
			try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
				List<Future<?>> futures = new ArrayList<>();
				for (int t = 0; t < 8; t++) {
					futures.add(pool.submit(() -> {
						for (int i = 0; i < 5; i++) {
							responses.add(upload(controller, raw("doc-" + i + ".md", "Body.")));
						}
					}));
				}
				for (Future<?> future : futures) {
					future.get();
				}
			}
			// Every concurrent upload is tracked — a lost entry is a temp directory the
			// shutdown never deletes.
			assertThat(responses).hasSize(40).allMatch(UploadDocsResponse::ok);
			List<Path> roots = responses.stream().map((r) -> Path.of(r.path())).toList();
			assertThat(roots).allMatch((p) -> Files.exists(p));

			controller.deleteUploads();

			assertThat(roots).noneMatch((p) -> Files.exists(p));
		}

	}

}
