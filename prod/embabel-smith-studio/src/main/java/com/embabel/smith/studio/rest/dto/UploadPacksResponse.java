/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest.dto;

import java.util.List;

/**
 * The upload-a-folder-of-packs response (file toolbar, Import): the agents that were
 * imported, each with its pack name and its directory path relative to the uploaded
 * folder, plus every relative path that was rejected and why. {@code ok} is true only
 * when at least one agent was imported and nothing that was found was rejected — a folder
 * where some agents fail still reports the good ones in {@code imported} and the bad ones
 * in {@code failed}. {@code error} carries the folder-level failure (a folder holding no
 * agent at all); it is null otherwise, the per-path list being the detail.
 *
 * @param ok whether every agent found was imported and nothing was rejected.
 * @param imported the imported agents, in ascending path order.
 * @param failed the rejected relative paths and their reasons.
 * @param error the folder-level error, or null.
 * @author Ivan Rodriguez
 */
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
	 * One imported agent.
	 *
	 * @param name its pack name.
	 * @param path its directory path relative to the uploaded folder.
	 */
	public record Imported(String name, String path) {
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
