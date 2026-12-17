/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

/**
 * The status a listed run carries: in flight, one of the platform's terminal states, or
 * refused before it became a process.
 *
 * @author Ivan Rodriguez
 */
public enum RunStatus {

	RUNNING, COMPLETED, FAILED, TERMINATED, REFUSED

}
