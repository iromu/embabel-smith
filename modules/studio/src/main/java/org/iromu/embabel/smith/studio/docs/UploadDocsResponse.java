/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.docs;

import java.util.List;

public record UploadDocsResponse(boolean ok, String path, List<Doc> docs, List<Rejected> rejected, String error) {

	public static UploadDocsResponse of(String path, List<Doc> docs, List<Rejected> rejected) {
		return new UploadDocsResponse(true, path, docs, rejected, null);
	}

	public static UploadDocsResponse failed(String message) {
		return new UploadDocsResponse(false, null, List.of(), List.of(), message);
	}

	/** One document the upload kept, keyed by its path inside the upload. */
	public record Doc(String name, int chars) {
	}

	/** One file the upload set aside, and the reason. */
	public record Rejected(String name, String reason) {
	}

}
