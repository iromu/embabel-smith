/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

public record UploadAgentSpecsResponse(boolean ok, List<Imported> imported, List<Failed> failed, String error) {

	public static UploadAgentSpecsResponse of(List<Imported> imported, List<Failed> failed) {
		return new UploadAgentSpecsResponse(!imported.isEmpty() && failed.isEmpty(), imported, failed, null);
	}

	public static UploadAgentSpecsResponse failed(String message) {
		return new UploadAgentSpecsResponse(false, List.of(), List.of(), message);
	}

	public static UploadAgentSpecsResponse noAgentsFound(String message, List<Failed> failed) {
		return new UploadAgentSpecsResponse(false, List.of(), failed, message);
	}

	/**
	 * One imported spec — an agent, or a multi-agent specification when
	 * {@code multiAgentSpec} is true.
	 *
	 * @param name its stored spec name.
	 * @param path its directory path relative to the uploaded folder.
	 * @param multiAgentSpec whether the import is a multi-agent multi-agent-spec rather
	 * than a single agent.
	 */
	public record Imported(String name, String path, boolean multiAgentSpec) {
	}

	/**
	 * One rejected relative path.
	 *
	 * @param path the relative path that was refused.
	 * @param reason why it was refused.
	 */
	public record Failed(String path, String reason) {
	}
}
