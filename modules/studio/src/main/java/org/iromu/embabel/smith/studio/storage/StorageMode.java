/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

/**
 * What the studio's storage is bound to right now, as the status API reports it.
 *
 * @author Ivan Rodriguez
 */
public enum StorageMode {

	/** No database is bound. */
	UNBOUND("unbound"),

	/** The configured external endpoint is bound. */
	EXTERNAL("external"),

	/**
	 * The configured endpoint was unreachable at startup, so a file-backed H2 in the
	 * studio's storage directory is bound instead; the data stays there until it is
	 * migrated to an external endpoint.
	 */
	FALLBACK_H2("fallback-h2");

	private final String wire;

	StorageMode(String wire) {
		this.wire = wire;
	}

	/** The mode as the status API reports it. */
	public String wire() {
		return this.wire;
	}

}
