/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

public record UploadPacksResponse(boolean ok, List<Imported> imported, List<Failed> failed, String error) {

	public static UploadPacksResponse of(List<Imported> imported, List<Failed> failed) {
		return new UploadPacksResponse(!imported.isEmpty() && failed.isEmpty(), imported, failed, null);
	}

	public static UploadPacksResponse failed(String message) {
		return new UploadPacksResponse(false, List.of(), List.of(), message);
	}

	public static UploadPacksResponse noAgentsFound(String message, List<Failed> failed) {
		return new UploadPacksResponse(false, List.of(), failed, message);
	}

	/**
	 * One imported pack — an agent, or an agents-pack when {@code agentsPack} is true.
	 *
	 * @param name its stored pack name.
	 * @param path its directory path relative to the uploaded folder.
	 * @param agentsPack whether the import is a multi-agent agents-pack rather than a
	 * single agent.
	 */
	public record Imported(String name, String path, boolean agentsPack) {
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
