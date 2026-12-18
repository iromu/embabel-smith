/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.util.List;

/**
 * What a runtime pushes to its admin server: its identity when it has one, the address it
 * serves on so the registry can pull and follow it, and its run list in the same entry
 * shape the listing serves. The first push of a boot is its registration.
 *
 * @author Ivan Rodriguez
 */
public record AdminPushPayload(String runtimeId, String selfUrl, List<RunEntry> runs) {

}
