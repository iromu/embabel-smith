/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

/**
 * An operator's manual registration: the runtime URL, and the runtime id when the
 * operator knows it.
 *
 * @author Ivan Rodriguez
 */
public record ManualRegistration(String url, String runtimeId) {

}
