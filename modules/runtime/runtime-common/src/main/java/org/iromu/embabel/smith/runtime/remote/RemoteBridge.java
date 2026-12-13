/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.remote;

// Name and base URL come only from configuration: a request selects a bridge by name, never supplies an address.
public record RemoteBridge(String name, String baseUrl) {
}
